-- ============================================================================
-- Treequill Migration 0004: Org Analytics, Leaderboard, Badges, Invites & Admin RPCs
-- ============================================================================

-- Organization analytics (strictly member-scoped)
CREATE OR REPLACE FUNCTION public.get_org_analytics(p_org_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_result jsonb;
BEGIN
  IF NOT public.is_org_member(p_org_id) THEN
    RAISE EXCEPTION 'FORBIDDEN: Organization membership required';
  END IF;

  WITH org_plantings AS (
    SELECT p.*, COALESCE(s.common_name, p.custom_species_name, 'Other') AS species_label,
           COALESCE(s.avg_co2_kg_low, 5.0) AS co2_low,
           COALESCE(s.avg_co2_kg_high, 15.0) AS co2_high
    FROM public.plantings p
    LEFT JOIN public.species s ON s.id = p.species_id
    WHERE p.organization_id = p_org_id
      AND p.deleted_at IS NULL
  )
  SELECT jsonb_build_object(
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM org_plantings), 0),
    'totalRecords', COALESCE((SELECT COUNT(*) FROM org_plantings), 0),
    'uniqueSpecies', COALESCE((SELECT COUNT(DISTINCT species_label) FROM org_plantings), 0),
    'memberCount', COALESCE((SELECT COUNT(*) FROM public.org_members WHERE organization_id = p_org_id), 0),
    'estimatedAnnualCo2KgLow', COALESCE((SELECT ROUND(SUM(trees_count * co2_low), 1) FROM org_plantings), 0),
    'estimatedAnnualCo2KgHigh', COALESCE((SELECT ROUND(SUM(trees_count * co2_high), 1) FROM org_plantings), 0),
    'bySpecies', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', species_label, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT species_label, SUM(trees_count) AS cnt FROM org_plantings GROUP BY species_label) t
    ), '[]'::jsonb)
  ) INTO v_result;

  RETURN v_result;
END;
$$;

-- Opt-in public leaderboard (only exposes opted-in public profiles & public plantings)
CREATE OR REPLACE FUNCTION public.get_public_leaderboard(p_limit integer DEFAULT 25, p_offset integer DEFAULT 0)
RETURNS TABLE (
  username text,
  display_name text,
  location text,
  total_trees bigint,
  unique_species bigint,
  streak_weeks integer
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT
    pr.username,
    COALESCE(pr.display_name, pr.username) AS display_name,
    pr.location,
    COALESCE(SUM(pl.trees_count), 0)::bigint AS total_trees,
    COUNT(DISTINCT COALESCE(pl.species_id::text, pl.custom_species_name))::bigint AS unique_species,
    pr.streak_weeks
  FROM public.profiles pr
  JOIN public.plantings pl
    ON pl.user_id = pr.id
   AND pl.deleted_at IS NULL
   AND pl.is_public = true
  WHERE pr.is_profile_public = true
    AND pr.is_banned = false
  GROUP BY pr.id, pr.username, pr.display_name, pr.location, pr.streak_weeks
  HAVING COALESCE(SUM(pl.trees_count), 0) > 0
  ORDER BY total_trees DESC, pr.streak_weeks DESC
  LIMIT LEAST(GREATEST(p_limit, 1), 100)
  OFFSET GREATEST(p_offset, 0);
$$;

-- Accept an organization invite safely inside Postgres
CREATE OR REPLACE FUNCTION public.accept_org_invite(p_raw_token text)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_email text;
  v_hash text;
  v_invite public.org_invites;
  v_limit integer;
  v_members integer;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'UNAUTHORIZED';
  END IF;

  SELECT lower(email) INTO v_email FROM auth.users WHERE id = v_uid;
  v_hash := encode(digest(trim(p_raw_token), 'sha256'), 'hex');

  SELECT * INTO v_invite
  FROM public.org_invites
  WHERE token_hash = v_hash
    AND accepted_at IS NULL
    AND expires_at > now()
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'INVALID_INVITE: Invitation is invalid or expired';
  END IF;

  IF lower(v_invite.email) <> v_email THEN
    RAISE EXCEPTION 'FORBIDDEN: This invitation belongs to a different email address';
  END IF;

  SELECT seat_limit INTO v_limit FROM public.organizations WHERE id = v_invite.organization_id;
  SELECT COUNT(*) INTO v_members FROM public.org_members WHERE organization_id = v_invite.organization_id;
  IF (v_members + 1) > COALESCE(v_limit, 5) THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Organization seat limit reached';
  END IF;

  INSERT INTO public.org_members (organization_id, user_id, role)
  VALUES (v_invite.organization_id, v_uid, v_invite.role)
  ON CONFLICT (organization_id, user_id) DO NOTHING;

  UPDATE public.org_invites SET accepted_at = now() WHERE id = v_invite.id;
  RETURN v_invite.organization_id;
END;
$$;

-- Automatic badge awarding & weekly streak tracking when plantings are logged
CREATE OR REPLACE FUNCTION public.award_badges_and_streak()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_total_trees bigint;
  v_unique_species bigint;
  v_prev_planted timestamptz;
  v_new_streak integer;
BEGIN
  IF NEW.deleted_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  SELECT
    COALESCE(SUM(trees_count), 0),
    COUNT(DISTINCT COALESCE(species_id::text, custom_species_name))
  INTO v_total_trees, v_unique_species
  FROM public.plantings
  WHERE user_id = NEW.user_id AND deleted_at IS NULL;

  INSERT INTO public.user_badges (user_id, badge_id)
  SELECT NEW.user_id, b.id
  FROM public.badges b
  WHERE (
    (b.code = 'first_root' AND v_total_trees >= 1)
    OR (b.code = 'ten_strong' AND v_total_trees >= 10)
    OR (b.code = 'twenty_five_grove' AND v_total_trees >= 25)
    OR (b.code = 'hundred_canopy' AND v_total_trees >= 100)
    OR (b.code = 'species_steward' AND v_unique_species >= 5)
  )
  ON CONFLICT (user_id, badge_id) DO NOTHING;

  SELECT last_planted_at, streak_weeks INTO v_prev_planted, v_new_streak
  FROM public.profiles WHERE id = NEW.user_id;

  IF v_prev_planted IS NULL THEN
    v_new_streak := 1;
  ELSIF date_trunc('week', now()) > date_trunc('week', v_prev_planted) THEN
    IF date_trunc('week', now()) - date_trunc('week', v_prev_planted) <= interval '7 days' THEN
      v_new_streak := COALESCE(v_new_streak, 0) + 1;
    ELSE
      v_new_streak := 1;
    END IF;
  END IF;

  UPDATE public.profiles
  SET streak_weeks = COALESCE(v_new_streak, 1),
      last_planted_at = now()
  WHERE id = NEW.user_id;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_award_badges_after_planting ON public.plantings;
CREATE TRIGGER trg_award_badges_after_planting
  AFTER INSERT OR UPDATE ON public.plantings
  FOR EACH ROW EXECUTE FUNCTION public.award_badges_and_streak();

-- Admin-only overview & moderation RPCs
CREATE OR REPLACE FUNCTION public.admin_platform_overview()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NOT public.is_admin() THEN
    RAISE EXCEPTION 'FORBIDDEN: Admin access required';
  END IF;

  RETURN jsonb_build_object(
    'totalUsers', (SELECT COUNT(*) FROM public.profiles),
    'proSubscriptions', (SELECT COUNT(*) FROM public.subscriptions WHERE plan = 'pro' AND status IN ('active','trialing')),
    'teamSubscriptions', (SELECT COUNT(*) FROM public.subscriptions WHERE plan = 'team' AND status IN ('active','trialing')),
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM public.plantings WHERE deleted_at IS NULL), 0),
    'openReports', (SELECT COUNT(*) FROM public.content_reports WHERE status = 'open'),
    'pendingPartners', (SELECT COUNT(*) FROM public.partner_organizations WHERE status = 'pending')
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_resolve_report(p_report_id uuid, p_status public.report_status)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NOT public.is_admin() THEN
    RAISE EXCEPTION 'FORBIDDEN: Admin access required';
  END IF;

  UPDATE public.content_reports
  SET status = p_status, resolved_by = auth.uid()
  WHERE id = p_report_id;

  INSERT INTO public.audit_logs (actor_id, action, target, metadata)
  VALUES (auth.uid(), 'resolve_report', p_report_id::text, jsonb_build_object('status', p_status));
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_update_partner_status(p_partner_id uuid, p_status public.partner_status)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NOT public.is_admin() THEN
    RAISE EXCEPTION 'FORBIDDEN: Admin access required';
  END IF;

  UPDATE public.partner_organizations
  SET status = p_status,
      verified_at = CASE WHEN p_status = 'approved' THEN now() ELSE verified_at END
  WHERE id = p_partner_id;

  INSERT INTO public.audit_logs (actor_id, action, target, metadata)
  VALUES (auth.uid(), 'update_partner_status', p_partner_id::text, jsonb_build_object('status', p_status));
END;
$$;
