-- ============================================================================
-- Treequill Complete Upgrade & Repair Script for Supabase SQL Editor
-- Safe & idempotent: paste this entire file into Supabase SQL Editor -> Run.
-- Covers: storage buckets & policies, user profile/subscription backfill,
-- migrations 0004 through 0009, 30 species + badges seed, & schema cache reload.
-- ============================================================================

-- Ensure planting-photos bucket and read/delete storage policies exist
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES
  ('planting-photos', 'planting-photos', false, 5242880, ARRAY['image/jpeg', 'image/png', 'image/webp'])
ON CONFLICT (id) DO UPDATE SET
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS storage_planting_photos_select ON storage.objects;
CREATE POLICY storage_planting_photos_select ON storage.objects
  FOR SELECT USING (
    bucket_id = 'planting-photos'
    AND (
      (storage.foldername(name))[1] = auth.uid()::text
      OR EXISTS (
        SELECT 1
        FROM public.planting_photos pp
        JOIN public.plantings p ON p.id = pp.planting_id
        WHERE pp.storage_path = name
          AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id))
      )
    )
  );

DROP POLICY IF EXISTS storage_planting_photos_delete ON storage.objects;
CREATE POLICY storage_planting_photos_delete ON storage.objects
  FOR DELETE USING (
    bucket_id = 'planting-photos'
    AND (storage.foldername(name))[1] = auth.uid()::text
  );

-- Backfill missing profiles or free subscriptions for any auth.users signed up early
INSERT INTO public.profiles (id, username, display_name)
SELECT
  u.id,
  (CASE
    WHEN char_length(regexp_replace(split_part(COALESCE(u.email, 'grower'), '@', 1), '[^a-zA-Z0-9_-]', '', 'g')) < 3 THEN 'grower'
    ELSE left(lower(regexp_replace(split_part(COALESCE(u.email, 'grower'), '@', 1), '[^a-zA-Z0-9_-]', '', 'g')), 20)
  END) || '-' || substr(replace(u.id::text, '-', ''), 1, 6),
  COALESCE(u.raw_user_meta_data->>'full_name', u.raw_user_meta_data->>'name', split_part(COALESCE(u.email, 'Grower'), '@', 1))
FROM auth.users u
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.subscriptions (user_id, plan, status)
SELECT u.id, 'free', 'active'
FROM auth.users u
ON CONFLICT (user_id) DO NOTHING;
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


-- Allow organization members to read display names/usernames of teammates in the same org
DROP POLICY IF EXISTS profiles_select_org_teammates ON public.profiles;
CREATE POLICY profiles_select_org_teammates ON public.profiles
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.org_members m_me
      JOIN public.org_members m_peer ON m_peer.organization_id = m_me.organization_id
      WHERE m_me.user_id = auth.uid()
        AND m_peer.user_id = public.profiles.id
    )
  );


-- ============================================================================
-- Treequill Migration 0006: Tree Protection Guards, Loss Causes & Replanting
-- Safe & idempotent: can be run on existing or fresh Supabase databases.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Enums for Protection Type, Site Status & Loss Cause
-- ----------------------------------------------------------------------------
DO $$
BEGIN
  CREATE TYPE public.protection_type AS ENUM (
    'none',
    'wire_cage',
    'bamboo_guard',
    'wooden_stake',
    'tree_shelter',
    'fenced_plot',
    'thorny_brush',
    'other'
  );
EXCEPTION
  WHEN duplicate_object THEN NULL;
END $$;

DO $$
BEGIN
  CREATE TYPE public.site_status AS ENUM ('active', 'lost_archived', 'replanted');
EXCEPTION
  WHEN duplicate_object THEN NULL;
END $$;

DO $$
BEGIN
  CREATE TYPE public.loss_cause AS ENUM (
    'animal_grazing',
    'mowed_cleared',
    'vandalism',
    'construction',
    'drought_heat',
    'flood_storm',
    'pest_disease',
    'uprooted_stolen',
    'other'
  );
EXCEPTION
  WHEN duplicate_object THEN NULL;
END $$;

-- ----------------------------------------------------------------------------
-- 2. Extend plantings & growth_checkins tables
-- ----------------------------------------------------------------------------
ALTER TABLE public.plantings
  ADD COLUMN IF NOT EXISTS protection_type public.protection_type NOT NULL DEFAULT 'none',
  ADD COLUMN IF NOT EXISTS site_status public.site_status NOT NULL DEFAULT 'active',
  ADD COLUMN IF NOT EXISTS replanted_from_id uuid REFERENCES public.plantings(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_plantings_user_site_status
  ON public.plantings (user_id, site_status)
  WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_plantings_replanted_from
  ON public.plantings (replanted_from_id)
  WHERE replanted_from_id IS NOT NULL;

ALTER TABLE public.growth_checkins
  ADD COLUMN IF NOT EXISTS loss_cause public.loss_cause;

CREATE INDEX IF NOT EXISTS idx_checkins_loss_cause
  ON public.growth_checkins (planting_id, loss_cause)
  WHERE loss_cause IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 3. Update Free-plan active limit & replanted_from ownership validation
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.enforce_planting_plan_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_plan public.plan_tier;
  v_existing_trees bigint;
  v_archived_records bigint;
  v_new_total bigint;
  v_parent record;
BEGIN
  IF TG_OP = 'UPDATE' AND auth.role() <> 'service_role' THEN
    IF NEW.user_id IS DISTINCT FROM OLD.user_id THEN
      RAISE EXCEPTION 'OWNERSHIP_IMMUTABLE: user_id cannot be reassigned';
    END IF;
  END IF;

  -- Prevent inserting pre-archived rows to bypass active caps
  IF TG_OP = 'INSERT' AND auth.role() <> 'service_role' THEN
    NEW.site_status := 'active';
  END IF;

  -- Verify replanted_from_id belongs to caller or caller's organization
  IF NEW.replanted_from_id IS NOT NULL AND auth.role() <> 'service_role' THEN
    IF TG_OP = 'INSERT' OR NEW.replanted_from_id IS DISTINCT FROM OLD.replanted_from_id THEN
      IF NEW.replanted_from_id = NEW.id THEN
        RAISE EXCEPTION 'INVALID_REPLANT_PARENT: A planting cannot replant itself';
      END IF;
      SELECT id, user_id, organization_id, deleted_at
        INTO v_parent
        FROM public.plantings
        WHERE id = NEW.replanted_from_id;

      IF NOT FOUND OR v_parent.deleted_at IS NOT NULL THEN
        RAISE EXCEPTION 'INVALID_REPLANT_PARENT: Previous planting record not found';
      END IF;

      IF NOT (
        v_parent.user_id = NEW.user_id
        OR (NEW.organization_id IS NOT NULL AND v_parent.organization_id = NEW.organization_id AND public.is_org_member(NEW.organization_id))
      ) THEN
        RAISE EXCEPTION 'FORBIDDEN: Cannot link replant to another account record';
      END IF;
    END IF;
  END IF;

  IF NEW.organization_id IS NOT NULL THEN
    IF public.org_effective_plan(NEW.organization_id) <> 'team' THEN
      RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Active Team plan required for organization plantings';
    END IF;
    RETURN NEW;
  END IF;

  v_plan := public.user_effective_plan(NEW.user_id);
  IF v_plan = 'free' AND NEW.deleted_at IS NULL THEN
    IF NEW.site_status = 'active' THEN
      SELECT COALESCE(SUM(trees_count), 0)
        INTO v_existing_trees
        FROM public.plantings
        WHERE user_id = NEW.user_id
          AND organization_id IS NULL
          AND deleted_at IS NULL
          AND site_status = 'active'
          AND (TG_OP = 'INSERT' OR id <> NEW.id);

      v_new_total := v_existing_trees + NEW.trees_count;
      IF v_new_total > 25 THEN
        RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Free plan supports up to 25 active trees (requested total: %). Archive lost spots or upgrade to Pro for unlimited tracking.', v_new_total;
      END IF;
    ELSE
      SELECT COUNT(*)
        INTO v_archived_records
        FROM public.plantings
        WHERE user_id = NEW.user_id
          AND organization_id IS NULL
          AND deleted_at IS NULL
          AND site_status IN ('lost_archived', 'replanted')
          AND (TG_OP = 'INSERT' OR id <> NEW.id);

      IF v_archived_records >= 100 THEN
        RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Free plan historical loss archive limit (100 records) reached. Upgrade to Pro for unlimited archives.';
      END IF;
    END IF;
  END IF;

  RETURN NEW;
END;
$$;

-- ----------------------------------------------------------------------------
-- 4. Allow basic survival & damage/loss check-ins on Free plan (photos stay Pro/Team)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS checkins_insert_pro_team ON public.growth_checkins;
DROP POLICY IF EXISTS checkins_insert_scoped ON public.growth_checkins;

CREATE POLICY checkins_insert_scoped ON public.growth_checkins
  FOR INSERT WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
      SELECT 1 FROM public.plantings p
      WHERE p.id = planting_id AND p.deleted_at IS NULL
        AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id))
    )
  );

CREATE OR REPLACE FUNCTION public.enforce_checkin_plan_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_plan public.plan_tier;
  v_count integer;
BEGIN
  v_plan := public.effective_plan_for_planting(NEW.planting_id);
  IF v_plan = 'free' THEN
    SELECT COUNT(*) INTO v_count FROM public.growth_checkins WHERE planting_id = NEW.planting_id;
    IF v_count >= 15 THEN
      RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Free plan supports up to 15 survival/incident check-ins per planting. Upgrade to Pro for unlimited timelines and photos.';
    END IF;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enforce_checkin_plan_limit ON public.growth_checkins;
CREATE TRIGGER trg_enforce_checkin_plan_limit
  BEFORE INSERT ON public.growth_checkins
  FOR EACH ROW EXECUTE FUNCTION public.enforce_checkin_plan_limit();

-- ----------------------------------------------------------------------------
-- 5. Keep badges, stats & certificates aligned with active vs archived spots
-- ----------------------------------------------------------------------------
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
  IF NEW.deleted_at IS NOT NULL OR NEW.site_status <> 'active' THEN
    RETURN NEW;
  END IF;

  SELECT
    COALESCE(SUM(trees_count), 0),
    COUNT(DISTINCT COALESCE(species_id::text, custom_species_name))
  INTO v_total_trees, v_unique_species
  FROM public.plantings
  WHERE user_id = NEW.user_id
    AND deleted_at IS NULL
    AND site_status = 'active';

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

CREATE OR REPLACE FUNCTION public.public_platform_stats()
RETURNS TABLE (
  total_trees bigint,
  total_users bigint,
  total_species bigint,
  total_plantings bigint
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT
    COALESCE((SELECT SUM(trees_count) FROM public.plantings WHERE deleted_at IS NULL AND site_status = 'active'), 0)::bigint AS total_trees,
    COALESCE((SELECT COUNT(*) FROM public.profiles WHERE is_banned = false), 0)::bigint AS total_users,
    COALESCE((SELECT COUNT(*) FROM public.species WHERE is_custom = false), 0)::bigint AS total_species,
    COALESCE((SELECT COUNT(*) FROM public.plantings WHERE deleted_at IS NULL AND site_status = 'active'), 0)::bigint AS total_plantings;
$$;

CREATE OR REPLACE FUNCTION public.get_public_profile(p_username text)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'username', pr.username,
    'displayName', pr.display_name,
    'bio', pr.bio,
    'location', pr.location,
    'streakWeeks', pr.streak_weeks,
    'joinedAt', pr.created_at,
    'totalTrees', COALESCE((
      SELECT SUM(trees_count) FROM public.plantings pl
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.site_status = 'active' AND pl.is_public = true
    ), 0),
    'uniqueSpecies', COALESCE((
      SELECT COUNT(DISTINCT COALESCE(s.common_name, pl.custom_species_name))
      FROM public.plantings pl
      LEFT JOIN public.species s ON s.id = pl.species_id
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.site_status = 'active' AND pl.is_public = true
    ), 0)
  )
  FROM public.profiles pr
  WHERE pr.username = lower(p_username)
    AND pr.is_profile_public = true
    AND pr.is_banned = false
  LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.issue_certificate(
  p_recipient_name text,
  p_organization_id uuid DEFAULT NULL
)
RETURNS public.certificates
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_plan public.plan_tier;
  v_trees integer;
  v_species integer;
  v_code text;
  v_cert public.certificates;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'UNAUTHORIZED';
  END IF;

  IF p_organization_id IS NOT NULL THEN
    IF NOT public.has_org_role(p_organization_id, ARRAY['owner','admin']::public.org_role[]) THEN
      RAISE EXCEPTION 'FORBIDDEN: Only org owners or admins can issue organization certificates';
    END IF;
    v_plan := public.org_effective_plan(p_organization_id);
  ELSE
    v_plan := public.user_effective_plan(v_uid);
  END IF;

  IF v_plan = 'free' THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Certificates require a Pro or Team plan';
  END IF;

  SELECT
    COALESCE(SUM(trees_count), 0)::integer,
    COALESCE(COUNT(DISTINCT COALESCE(species_id::text, custom_species_name)), 0)::integer
  INTO v_trees, v_species
  FROM public.plantings
  WHERE deleted_at IS NULL
    AND site_status = 'active'
    AND (
      (p_organization_id IS NOT NULL AND organization_id = p_organization_id)
      OR (p_organization_id IS NULL AND user_id = v_uid AND organization_id IS NULL)
    );

  IF v_trees < 1 THEN
    RAISE EXCEPTION 'NO_PLANTINGS: Log at least one active tree before issuing a certificate';
  END IF;

  v_code := 'TQ-' || to_char(now(), 'YYYY') || '-' || upper(substr(encode(gen_random_bytes(4), 'hex'), 1, 6));

  INSERT INTO public.certificates (code, user_id, organization_id, recipient_name, tree_count_snapshot, species_count_snapshot)
  VALUES (v_code, v_uid, p_organization_id, trim(p_recipient_name), v_trees, v_species)
  RETURNING * INTO v_cert;

  RETURN v_cert;
END;
$$;

-- ----------------------------------------------------------------------------
-- 6. Extend user analytics with Protection Survival & Loss Cause breakdowns
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_user_analytics()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = public
AS $$
  WITH all_user_plantings AS (
    SELECT p.*, COALESCE(s.common_name, p.custom_species_name, 'Other') AS species_label,
           COALESCE(s.avg_co2_kg_low, 5.0) AS co2_low,
           COALESCE(s.avg_co2_kg_high, 15.0) AS co2_high
    FROM public.plantings p
    LEFT JOIN public.species s ON s.id = p.species_id
    WHERE p.user_id = auth.uid()
      AND p.organization_id IS NULL
      AND p.deleted_at IS NULL
  ),
  active_plantings AS (
    SELECT * FROM all_user_plantings WHERE site_status = 'active'
  ),
  latest_checkins AS (
    SELECT DISTINCT ON (gc.planting_id)
           gc.planting_id,
           gc.survived_count,
           gc.status,
           gc.loss_cause
    FROM public.growth_checkins gc
    JOIN all_user_plantings ap ON ap.id = gc.planting_id
    ORDER BY gc.planting_id, gc.checked_at DESC, gc.created_at DESC
  )
  SELECT jsonb_build_object(
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM active_plantings), 0),
    'totalRecords', COALESCE((SELECT COUNT(*) FROM active_plantings), 0),
    'totalLostTrees', COALESCE((SELECT SUM(trees_count) FROM all_user_plantings WHERE site_status IN ('lost_archived', 'replanted')), 0),
    'replantedSpots', COALESCE((SELECT COUNT(*) FROM all_user_plantings WHERE replanted_from_id IS NOT NULL), 0),
    'uniqueSpecies', COALESCE((SELECT COUNT(DISTINCT species_label) FROM active_plantings), 0),
    'estimatedAnnualCo2KgLow', COALESCE((SELECT ROUND(SUM(trees_count * co2_low), 1) FROM active_plantings), 0),
    'estimatedAnnualCo2KgHigh', COALESCE((SELECT ROUND(SUM(trees_count * co2_high), 1) FROM active_plantings), 0),
    'checkedSurvivalRate', (
      SELECT CASE WHEN SUM(ap.trees_count) > 0
        THEN ROUND((SUM(lc.survived_count)::numeric / SUM(ap.trees_count)::numeric) * 100, 1)
        ELSE NULL END
      FROM latest_checkins lc
      JOIN all_user_plantings ap ON ap.id = lc.planting_id
    ),
    'bySpecies', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', species_label, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT species_label, SUM(trees_count) AS cnt FROM active_plantings GROUP BY species_label) t
    ), '[]'::jsonb),
    'byPurpose', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', purpose::text, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT purpose, SUM(trees_count) AS cnt FROM active_plantings GROUP BY purpose) t
    ), '[]'::jsonb),
    'byCondition', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', condition::text, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT condition, SUM(trees_count) AS cnt FROM active_plantings GROUP BY condition) t
    ), '[]'::jsonb),
    'byProtection', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'protection', protection,
          'trees', total_trees,
          'checkedTrees', checked_trees,
          'survivedTrees', survived_trees,
          'survivalRate', CASE WHEN checked_trees > 0 THEN ROUND((survived_trees::numeric / checked_trees::numeric) * 100, 1) ELSE NULL END
        )
        ORDER BY total_trees DESC
      )
      FROM (
        SELECT
          ap.protection_type::text AS protection,
          COALESCE(SUM(ap.trees_count), 0) AS total_trees,
          COALESCE(SUM(CASE WHEN lc.planting_id IS NOT NULL THEN ap.trees_count ELSE 0 END), 0) AS checked_trees,
          COALESCE(SUM(CASE WHEN lc.planting_id IS NOT NULL THEN lc.survived_count ELSE 0 END), 0) AS survived_trees
        FROM all_user_plantings ap
        LEFT JOIN latest_checkins lc ON lc.planting_id = ap.id
        GROUP BY ap.protection_type
      ) t
    ), '[]'::jsonb),
    'byLossCause', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object('cause', cause, 'incidents', incident_count, 'treesAffected', trees_affected)
        ORDER BY incident_count DESC, trees_affected DESC
      )
      FROM (
        SELECT
          gc.loss_cause::text AS cause,
          COUNT(*) AS incident_count,
          COALESCE(SUM(GREATEST(ap.trees_count - gc.survived_count, 1)), 0) AS trees_affected
        FROM public.growth_checkins gc
        JOIN all_user_plantings ap ON ap.id = gc.planting_id
        WHERE gc.loss_cause IS NOT NULL
        GROUP BY gc.loss_cause
      ) t
    ), '[]'::jsonb),
    'monthlyTimeline', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('month', m, 'trees', cnt) ORDER BY m ASC)
      FROM (SELECT to_char(planting_date, 'YYYY-MM') AS m, SUM(trees_count) AS cnt FROM active_plantings GROUP BY 1) t
    ), '[]'::jsonb)
  );
$$;

-- ----------------------------------------------------------------------------
-- 7. Atomic "Replant at Spot" RPC (safe even at 25/25 Free tree cap)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.replant_planting(
  p_previous_planting_id uuid,
  p_archive_previous boolean DEFAULT true,
  p_species_id uuid DEFAULT NULL,
  p_custom_species_name text DEFAULT NULL,
  p_condition public.plant_condition DEFAULT 'sapling',
  p_purpose public.plant_use DEFAULT 'shade_cooling',
  p_protection_type public.protection_type DEFAULT 'wire_cage',
  p_trees_count integer DEFAULT 1,
  p_planting_date date DEFAULT CURRENT_DATE,
  p_latitude double precision DEFAULT NULL,
  p_longitude double precision DEFAULT NULL,
  p_location_name text DEFAULT NULL,
  p_notes text DEFAULT NULL,
  p_is_public boolean DEFAULT false,
  p_client_mutation_id uuid DEFAULT NULL
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_prev public.plantings;
  v_new_id uuid;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'UNAUTHORIZED';
  END IF;

  SELECT * INTO v_prev
  FROM public.plantings
  WHERE id = p_previous_planting_id
    AND deleted_at IS NULL
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'NOT_FOUND: Previous planting record not found';
  END IF;

  IF NOT (
    v_prev.user_id = v_uid
    OR (v_prev.organization_id IS NOT NULL AND public.is_org_member(v_prev.organization_id))
  ) THEN
    RAISE EXCEPTION 'FORBIDDEN: You do not own this planting spot';
  END IF;

  IF p_archive_previous AND v_prev.site_status = 'active' THEN
    UPDATE public.plantings
    SET site_status = 'replanted'
    WHERE id = v_prev.id;
  END IF;

  INSERT INTO public.plantings (
    organization_id,
    species_id,
    custom_species_name,
    condition,
    purpose,
    protection_type,
    trees_count,
    planting_date,
    latitude,
    longitude,
    location_name,
    notes,
    is_public,
    replanted_from_id,
    client_mutation_id
  )
  VALUES (
    v_prev.organization_id,
    p_species_id,
    p_custom_species_name,
    p_condition,
    p_purpose,
    COALESCE(p_protection_type, 'none'::public.protection_type),
    p_trees_count,
    p_planting_date,
    COALESCE(p_latitude, v_prev.latitude),
    COALESCE(p_longitude, v_prev.longitude),
    COALESCE(p_location_name, v_prev.location_name),
    p_notes,
    p_is_public,
    v_prev.id,
    p_client_mutation_id
  )
  RETURNING id INTO v_new_id;

  RETURN v_new_id;
END;
$$;

GRANT EXECUTE ON FUNCTION public.replant_planting(
  uuid, boolean, uuid, text, public.plant_condition, public.plant_use,
  public.protection_type, integer, date, double precision, double precision,
  text, text, boolean, uuid
) TO authenticated;

-- ----------------------------------------------------------------------------
-- 8. Safe Public QR Tree Stake Verification Lookup (never exposes PII/notes/GPS)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_public_planting(p_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'id', p.id,
    'speciesName', COALESCE(s.common_name, p.custom_species_name, 'Tree'),
    'scientificName', s.scientific_name,
    'treesCount', p.trees_count,
    'condition', p.condition::text,
    'protectionType', p.protection_type::text,
    'siteStatus', p.site_status::text,
    'plantingDate', p.planting_date,
    'replantedFromId', p.replanted_from_id,
    'isPublic', p.is_public,
    'latestStatus', (
      SELECT gc.status::text
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'latestCheckedAt', (
      SELECT gc.checked_at
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'locationName', CASE WHEN p.is_public THEN p.location_name ELSE NULL END,
    'planterName', CASE
      WHEN p.is_public AND pr.is_profile_public THEN COALESCE(pr.display_name, pr.username)
      ELSE NULL
    END,
    'planterHandle', CASE
      WHEN p.is_public AND pr.is_profile_public THEN pr.username
      ELSE NULL
    END
  )
  FROM public.plantings p
  JOIN public.profiles pr ON pr.id = p.user_id
  LEFT JOIN public.species s ON s.id = p.species_id
  WHERE p.id = p_id
    AND p.deleted_at IS NULL
    AND pr.is_banned = false
  LIMIT 1;
$$;

GRANT EXECUTE ON FUNCTION public.get_public_planting(uuid) TO anon, authenticated;


-- ============================================================================
-- Treequill Migration 0007: Stage-by-Stage Growth Tracking & Public Feed
-- Safe & idempotent: assumes 0006 columns (protection_type, site_status,
-- loss_cause, replanted_from_id) are already present.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Track growth_stage on each check-in & auto-advance planting condition
-- ----------------------------------------------------------------------------
ALTER TABLE public.growth_checkins
  ADD COLUMN IF NOT EXISTS growth_stage public.plant_condition;

CREATE INDEX IF NOT EXISTS idx_checkins_stage_timeline
  ON public.growth_checkins (planting_id, checked_at ASC, created_at ASC);

CREATE OR REPLACE FUNCTION public.sync_planting_stage_from_checkin()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NEW.growth_stage IS NOT NULL THEN
    UPDATE public.plantings
    SET condition = NEW.growth_stage
    WHERE id = NEW.planting_id
      AND deleted_at IS NULL
      AND condition IS DISTINCT FROM NEW.growth_stage;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_planting_stage_after_checkin ON public.growth_checkins;
CREATE TRIGGER trg_sync_planting_stage_after_checkin
  AFTER INSERT ON public.growth_checkins
  FOR EACH ROW EXECUTE FUNCTION public.sync_planting_stage_from_checkin();

-- ----------------------------------------------------------------------------
-- 2. Include full chronological growth timeline on public tree QR lookups
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_public_planting(p_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'id', p.id,
    'speciesName', COALESCE(s.common_name, p.custom_species_name, 'Tree'),
    'scientificName', s.scientific_name,
    'treesCount', p.trees_count,
    'condition', p.condition::text,
    'protectionType', p.protection_type::text,
    'siteStatus', p.site_status::text,
    'plantingDate', p.planting_date,
    'replantedFromId', p.replanted_from_id,
    'isPublic', p.is_public,
    'latestStatus', (
      SELECT gc.status::text
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'latestCheckedAt', (
      SELECT gc.checked_at
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'locationName', CASE WHEN p.is_public THEN p.location_name ELSE NULL END,
    'planterName', CASE
      WHEN p.is_public AND pr.is_profile_public THEN COALESCE(pr.display_name, pr.username)
      ELSE NULL
    END,
    'planterHandle', CASE
      WHEN p.is_public AND pr.is_profile_public THEN pr.username
      ELSE NULL
    END,
    'timeline', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'id', gc.id,
          'checkedAt', gc.checked_at,
          'status', gc.status::text,
          'growthStage', gc.growth_stage::text,
          'survivedCount', gc.survived_count,
          'heightCm', gc.height_cm,
          'lossCause', CASE WHEN p.is_public THEN gc.loss_cause::text ELSE NULL END,
          'notes', CASE WHEN p.is_public THEN gc.notes ELSE NULL END
        )
        ORDER BY gc.checked_at ASC, gc.created_at ASC
      )
      FROM (
        SELECT *
        FROM public.growth_checkins
        WHERE planting_id = p.id
        ORDER BY checked_at ASC, created_at ASC
        LIMIT 50
      ) gc
    ), '[]'::jsonb)
  )
  FROM public.plantings p
  JOIN public.profiles pr ON pr.id = p.user_id
  LEFT JOIN public.species s ON s.id = p.species_id
  WHERE p.id = p_id
    AND p.deleted_at IS NULL
    AND pr.is_banned = false
  LIMIT 1;
$$;

GRANT EXECUTE ON FUNCTION public.get_public_planting(uuid) TO anon, authenticated;

-- ----------------------------------------------------------------------------
-- 3. Include opt-in public trees & stage timelines on public grower profiles
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_public_profile(p_username text)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'username', pr.username,
    'displayName', pr.display_name,
    'bio', pr.bio,
    'location', pr.location,
    'streakWeeks', pr.streak_weeks,
    'joinedAt', pr.created_at,
    'totalTrees', COALESCE((
      SELECT SUM(trees_count) FROM public.plantings pl
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.site_status = 'active' AND pl.is_public = true
    ), 0),
    'uniqueSpecies', COALESCE((
      SELECT COUNT(DISTINCT COALESCE(s.common_name, pl.custom_species_name))
      FROM public.plantings pl
      LEFT JOIN public.species s ON s.id = pl.species_id
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.site_status = 'active' AND pl.is_public = true
    ), 0),
    'publicPlantings', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'id', pl.id,
          'speciesName', COALESCE(s.common_name, pl.custom_species_name, 'Tree'),
          'scientificName', s.scientific_name,
          'treesCount', pl.trees_count,
          'condition', pl.condition::text,
          'protectionType', pl.protection_type::text,
          'siteStatus', pl.site_status::text,
          'plantingDate', pl.planting_date,
          'locationName', pl.location_name,
          'replantedFromId', pl.replanted_from_id,
          'timeline', COALESCE((
            SELECT jsonb_agg(
              jsonb_build_object(
                'id', gc.id,
                'checkedAt', gc.checked_at,
                'status', gc.status::text,
                'growthStage', gc.growth_stage::text,
                'survivedCount', gc.survived_count,
                'heightCm', gc.height_cm,
                'lossCause', gc.loss_cause::text,
                'notes', gc.notes
              )
              ORDER BY gc.checked_at ASC, gc.created_at ASC
            )
            FROM (
              SELECT *
              FROM public.growth_checkins
              WHERE planting_id = pl.id
              ORDER BY checked_at DESC, created_at DESC
              LIMIT 10
            ) gc
          ), '[]'::jsonb)
        )
        ORDER BY pl.planting_date DESC, pl.created_at DESC
      )
      FROM (
        SELECT *
        FROM public.plantings
        WHERE user_id = pr.id
          AND deleted_at IS NULL
          AND is_public = true
        ORDER BY planting_date DESC, created_at DESC
        LIMIT 20
      ) pl
      LEFT JOIN public.species s ON s.id = pl.species_id
    ), '[]'::jsonb)
  )
  FROM public.profiles pr
  WHERE pr.username = lower(p_username)
    AND pr.is_profile_public = true
    AND pr.is_banned = false
  LIMIT 1;
$$;

-- ----------------------------------------------------------------------------
-- 4. Public Community Growth Feed (strictly opt-in profiles + public trees,
--    no raw GPS coordinates or private emails exposed)
-- ----------------------------------------------------------------------------
DROP FUNCTION IF EXISTS public.get_community_growth_feed(integer, integer);
CREATE OR REPLACE FUNCTION public.get_community_growth_feed(
  p_limit integer DEFAULT 20,
  p_offset integer DEFAULT 0
)
RETURNS TABLE (
  event_id uuid,
  event_type text,
  planting_id uuid,
  username text,
  display_name text,
  species_name text,
  trees_count integer,
  planting_date date,
  current_stage text,
  stage_at_event text,
  status text,
  survived_count integer,
  height_cm numeric,
  loss_cause text,
  protection_type text,
  site_status text,
  location_name text,
  notes text,
  event_date date,
  created_at timestamptz
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT *
  FROM (
    SELECT
      gc.id AS event_id,
      'stage_update'::text AS event_type,
      pl.id AS planting_id,
      pr.username,
      COALESCE(pr.display_name, pr.username) AS display_name,
      COALESCE(s.common_name, pl.custom_species_name, 'Tree') AS species_name,
      pl.trees_count,
      pl.planting_date,
      pl.condition::text AS current_stage,
      COALESCE(gc.growth_stage, pl.condition)::text AS stage_at_event,
      gc.status::text AS status,
      gc.survived_count::integer AS survived_count,
      gc.height_cm::numeric AS height_cm,
      gc.loss_cause::text AS loss_cause,
      pl.protection_type::text AS protection_type,
      pl.site_status::text AS site_status,
      pl.location_name AS location_name,
      gc.notes AS notes,
      gc.checked_at::date AS event_date,
      gc.created_at::timestamptz AS created_at
    FROM public.growth_checkins gc
    JOIN public.plantings pl ON pl.id = gc.planting_id
    JOIN public.profiles pr ON pr.id = pl.user_id
    LEFT JOIN public.species s ON s.id = pl.species_id
    WHERE pl.deleted_at IS NULL
      AND pl.is_public = true
      AND pr.is_profile_public = true
      AND pr.is_banned = false

    UNION ALL

    SELECT
      pl.id AS event_id,
      'planted'::text AS event_type,
      pl.id AS planting_id,
      pr.username,
      COALESCE(pr.display_name, pr.username) AS display_name,
      COALESCE(s.common_name, pl.custom_species_name, 'Tree') AS species_name,
      pl.trees_count,
      pl.planting_date,
      pl.condition::text AS current_stage,
      pl.condition::text AS stage_at_event,
      NULL::text AS status,
      pl.trees_count::integer AS survived_count,
      NULL::numeric AS height_cm,
      NULL::text AS loss_cause,
      pl.protection_type::text AS protection_type,
      pl.site_status::text AS site_status,
      pl.location_name AS location_name,
      pl.notes AS notes,
      pl.planting_date::date AS event_date,
      pl.created_at::timestamptz AS created_at
    FROM public.plantings pl
    JOIN public.profiles pr ON pr.id = pl.user_id
    LEFT JOIN public.species s ON s.id = pl.species_id
    WHERE pl.deleted_at IS NULL
      AND pl.is_public = true
      AND pr.is_profile_public = true
      AND pr.is_banned = false
  ) feed
  ORDER BY event_date DESC, created_at DESC
  LIMIT LEAST(GREATEST(p_limit, 1), 50)
  OFFSET GREATEST(p_offset, 0);
$$;

GRANT EXECUTE ON FUNCTION public.get_community_growth_feed(integer, integer) TO anon, authenticated;


-- ============================================================================
-- Treequill Migration 0008: 1-Year Free Pro Launch Pass (No Card Required)
-- Grants existing free personal accounts and new signups during the 1-year
-- launch window (through 2027-12-07 UTC) a 1-year free Pro pass that unlocks
-- unlimited trees, field photo uploads, custom species, email reminders, and
-- PDF certificates, then cleanly reverts to Free unless upgraded.
-- ============================================================================

-- 1. Upgrade existing non-paid Free personal accounts to a 1-year Pro pass
UPDATE public.subscriptions
SET plan = 'pro',
    status = 'trialing',
    trial_ends_at = now() + interval '1 year',
    current_period_end = now() + interval '1 year',
    cancel_at_period_end = true,
    updated_at = now()
WHERE user_id IS NOT NULL
  AND organization_id IS NULL
  AND plan = 'free'
  AND external_sub_id IS NULL;

-- 2. Provision new signups with a 1-year Free Pro pass during the launch year
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  base_username text;
  candidate text;
  v_in_launch_promo boolean := now() < '2027-12-07T00:00:00Z'::timestamptz;
BEGIN
  base_username := lower(regexp_replace(split_part(COALESCE(NEW.email, 'grower'), '@', 1), '[^a-z0-9_-]', '', 'g'));
  IF char_length(base_username) < 3 THEN
    base_username := 'grower';
  END IF;
  base_username := left(base_username, 20);
  candidate := base_username || '-' || substr(replace(NEW.id::text, '-', ''), 1, 6);

  INSERT INTO public.profiles (id, username, display_name)
  VALUES (
    NEW.id,
    candidate,
    COALESCE(NEW.raw_user_meta_data->>'full_name', NEW.raw_user_meta_data->>'name', split_part(COALESCE(NEW.email, 'Grower'), '@', 1))
  )
  ON CONFLICT (id) DO NOTHING;

  IF v_in_launch_promo THEN
    INSERT INTO public.subscriptions (
      user_id,
      plan,
      status,
      trial_ends_at,
      current_period_end,
      cancel_at_period_end
    )
    VALUES (
      NEW.id,
      'pro',
      'trialing',
      now() + interval '1 year',
      now() + interval '1 year',
      true
    )
    ON CONFLICT (user_id) DO NOTHING;
  ELSE
    INSERT INTO public.subscriptions (user_id, plan, status)
    VALUES (NEW.id, 'free', 'active')
    ON CONFLICT (user_id) DO NOTHING;
  END IF;

  RETURN NEW;
END;
$$;


-- ============================================================================
-- Treequill Migration 0009: Photo-Proof Verification ("No Photo = 0 Planted")
-- Only plantings with at least one proof photo in public.planting_photos are
-- counted as accepted/planted across user analytics, leaderboards, public
-- profiles, community feed, certificates, organization analytics, and homepage stats.
-- Also unlocks 1 proof photo per planting on Free (5 on Pro, 10 on Team).
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Allow every planter to upload proof photos (1 Free, 5 Pro, 10 Team)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.enforce_photo_plan_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_plan public.plan_tier;
  v_max_photos integer;
  v_current_count integer;
BEGIN
  v_plan := public.effective_plan_for_planting(NEW.planting_id);
  v_max_photos := CASE
    WHEN v_plan = 'team' THEN 10
    WHEN v_plan = 'pro' THEN 5
    ELSE 1
  END;

  SELECT COUNT(*) INTO v_current_count FROM public.planting_photos WHERE planting_id = NEW.planting_id;

  IF v_current_count >= v_max_photos THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Maximum % proof photo(s) allowed per planting record on your current plan', v_max_photos;
  END IF;

  RETURN NEW;
END;
$$;

DROP POLICY IF EXISTS storage_planting_photos_insert ON storage.objects;
CREATE POLICY storage_planting_photos_insert ON storage.objects
  FOR INSERT WITH CHECK (
    bucket_id = 'planting-photos'
    AND (storage.foldername(name))[1] = auth.uid()::text
  );

-- ----------------------------------------------------------------------------
-- 2. Homepage live platform stats (photo-verified active plantings only)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.public_platform_stats()
RETURNS TABLE (
  total_trees bigint,
  total_users bigint,
  total_species bigint,
  total_plantings bigint
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT
    COALESCE((
      SELECT SUM(p.trees_count)
      FROM public.plantings p
      WHERE p.deleted_at IS NULL
        AND p.site_status = 'active'
        AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id)
    ), 0)::bigint AS total_trees,
    COALESCE((SELECT COUNT(*) FROM public.profiles WHERE is_banned = false), 0)::bigint AS total_users,
    COALESCE((SELECT COUNT(*) FROM public.species WHERE is_custom = false), 0)::bigint AS total_species,
    COALESCE((
      SELECT COUNT(*)
      FROM public.plantings p
      WHERE p.deleted_at IS NULL
        AND p.site_status = 'active'
        AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id)
    ), 0)::bigint AS total_plantings;
$$;

-- ----------------------------------------------------------------------------
-- 3. Planter dashboard analytics (counts 0 for unverified plantings)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_user_analytics()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = public
AS $$
  WITH all_user_plantings AS (
    SELECT p.*,
           EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id) AS has_photo_proof,
           COALESCE(s.common_name, p.custom_species_name, 'Other') AS species_label,
           COALESCE(s.avg_co2_kg_low, 5.0) AS co2_low,
           COALESCE(s.avg_co2_kg_high, 15.0) AS co2_high
    FROM public.plantings p
    LEFT JOIN public.species s ON s.id = p.species_id
    WHERE p.user_id = auth.uid()
      AND p.organization_id IS NULL
      AND p.deleted_at IS NULL
  ),
  active_plantings AS (
    SELECT * FROM all_user_plantings WHERE site_status = 'active'
  ),
  verified_plantings AS (
    SELECT * FROM active_plantings WHERE has_photo_proof = true
  ),
  unverified_plantings AS (
    SELECT * FROM active_plantings WHERE has_photo_proof = false
  ),
  latest_checkins AS (
    SELECT DISTINCT ON (gc.planting_id)
           gc.planting_id,
           gc.survived_count,
           gc.status,
           gc.loss_cause
    FROM public.growth_checkins gc
    JOIN all_user_plantings ap ON ap.id = gc.planting_id
    ORDER BY gc.planting_id, gc.checked_at DESC, gc.created_at DESC
  )
  SELECT jsonb_build_object(
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM verified_plantings), 0),
    'totalRecords', COALESCE((SELECT COUNT(*) FROM verified_plantings), 0),
    'unverifiedTrees', COALESCE((SELECT SUM(trees_count) FROM unverified_plantings), 0),
    'unverifiedRecords', COALESCE((SELECT COUNT(*) FROM unverified_plantings), 0),
    'totalLostTrees', COALESCE((SELECT SUM(trees_count) FROM all_user_plantings WHERE site_status IN ('lost_archived', 'replanted')), 0),
    'replantedSpots', COALESCE((SELECT COUNT(*) FROM all_user_plantings WHERE replanted_from_id IS NOT NULL), 0),
    'uniqueSpecies', COALESCE((SELECT COUNT(DISTINCT species_label) FROM verified_plantings), 0),
    'estimatedAnnualCo2KgLow', COALESCE((SELECT ROUND(SUM(trees_count * co2_low), 1) FROM verified_plantings), 0),
    'estimatedAnnualCo2KgHigh', COALESCE((SELECT ROUND(SUM(trees_count * co2_high), 1) FROM verified_plantings), 0),
    'checkedSurvivalRate', (
      SELECT CASE WHEN SUM(ap.trees_count) > 0
        THEN ROUND((SUM(lc.survived_count)::numeric / SUM(ap.trees_count)::numeric) * 100, 1)
        ELSE NULL END
      FROM latest_checkins lc
      JOIN all_user_plantings ap ON ap.id = lc.planting_id
      WHERE ap.has_photo_proof = true
    ),
    'bySpecies', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', species_label, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT species_label, SUM(trees_count) AS cnt FROM verified_plantings GROUP BY species_label) t
    ), '[]'::jsonb),
    'byPurpose', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', purpose::text, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT purpose, SUM(trees_count) AS cnt FROM verified_plantings GROUP BY purpose) t
    ), '[]'::jsonb),
    'byCondition', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', condition::text, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT condition, SUM(trees_count) AS cnt FROM verified_plantings GROUP BY condition) t
    ), '[]'::jsonb),
    'byProtection', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'protection', protection,
          'trees', total_trees,
          'checkedTrees', checked_trees,
          'survivedTrees', survived_trees,
          'survivalRate', CASE WHEN checked_trees > 0 THEN ROUND((survived_trees::numeric / checked_trees::numeric) * 100, 1) ELSE NULL END
        )
        ORDER BY total_trees DESC
      )
      FROM (
        SELECT
          ap.protection_type::text AS protection,
          COALESCE(SUM(CASE WHEN ap.has_photo_proof THEN ap.trees_count ELSE 0 END), 0) AS total_trees,
          COALESCE(SUM(CASE WHEN ap.has_photo_proof AND lc.planting_id IS NOT NULL THEN ap.trees_count ELSE 0 END), 0) AS checked_trees,
          COALESCE(SUM(CASE WHEN ap.has_photo_proof AND lc.planting_id IS NOT NULL THEN lc.survived_count ELSE 0 END), 0) AS survived_trees
        FROM all_user_plantings ap
        LEFT JOIN latest_checkins lc ON lc.planting_id = ap.id
        GROUP BY ap.protection_type
      ) t
    ), '[]'::jsonb),
    'byLossCause', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object('cause', cause, 'incidents', incident_count, 'treesAffected', trees_affected)
        ORDER BY incident_count DESC, trees_affected DESC
      )
      FROM (
        SELECT
          gc.loss_cause::text AS cause,
          COUNT(*) AS incident_count,
          COALESCE(SUM(GREATEST(ap.trees_count - gc.survived_count, 1)), 0) AS trees_affected
        FROM public.growth_checkins gc
        JOIN all_user_plantings ap ON ap.id = gc.planting_id
        WHERE gc.loss_cause IS NOT NULL
        GROUP BY gc.loss_cause
      ) t
    ), '[]'::jsonb),
    'monthlyTimeline', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('month', m, 'trees', cnt) ORDER BY m ASC)
      FROM (SELECT to_char(planting_date, 'YYYY-MM') AS m, SUM(trees_count) AS cnt FROM verified_plantings GROUP BY 1) t
    ), '[]'::jsonb)
  );
$$;

-- ----------------------------------------------------------------------------
-- 4. Organization analytics (photo-verified active plantings only)
-- ----------------------------------------------------------------------------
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
    SELECT p.*,
           EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id) AS has_photo_proof,
           COALESCE(s.common_name, p.custom_species_name, 'Other') AS species_label,
           COALESCE(s.avg_co2_kg_low, 5.0) AS co2_low,
           COALESCE(s.avg_co2_kg_high, 15.0) AS co2_high
    FROM public.plantings p
    LEFT JOIN public.species s ON s.id = p.species_id
    WHERE p.organization_id = p_org_id
      AND p.deleted_at IS NULL
      AND p.site_status = 'active'
  ),
  verified_org AS (
    SELECT * FROM org_plantings WHERE has_photo_proof = true
  )
  SELECT jsonb_build_object(
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM verified_org), 0),
    'totalRecords', COALESCE((SELECT COUNT(*) FROM verified_org), 0),
    'unverifiedTrees', COALESCE((SELECT SUM(trees_count) FROM org_plantings WHERE has_photo_proof = false), 0),
    'unverifiedRecords', COALESCE((SELECT COUNT(*) FROM org_plantings WHERE has_photo_proof = false), 0),
    'uniqueSpecies', COALESCE((SELECT COUNT(DISTINCT species_label) FROM verified_org), 0),
    'memberCount', COALESCE((SELECT COUNT(*) FROM public.org_members WHERE organization_id = p_org_id), 0),
    'estimatedAnnualCo2KgLow', COALESCE((SELECT ROUND(SUM(trees_count * co2_low), 1) FROM verified_org), 0),
    'estimatedAnnualCo2KgHigh', COALESCE((SELECT ROUND(SUM(trees_count * co2_high), 1) FROM verified_org), 0),
    'bySpecies', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('name', species_label, 'trees', cnt) ORDER BY cnt DESC)
      FROM (SELECT species_label, SUM(trees_count) AS cnt FROM verified_org GROUP BY species_label) t
    ), '[]'::jsonb)
  ) INTO v_result;

  RETURN v_result;
END;
$$;

-- ----------------------------------------------------------------------------
-- 5. Public leaderboard ("no photo proof -> show 0 planted")
-- ----------------------------------------------------------------------------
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
    COALESCE(
      SUM(
        CASE
          WHEN pl.id IS NOT NULL AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id)
          THEN pl.trees_count
          ELSE 0
        END
      ),
      0
    )::bigint AS total_trees,
    COUNT(
      DISTINCT CASE
        WHEN pl.id IS NOT NULL AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id)
        THEN COALESCE(pl.species_id::text, pl.custom_species_name)
        ELSE NULL
      END
    )::bigint AS unique_species,
    pr.streak_weeks
  FROM public.profiles pr
  LEFT JOIN public.plantings pl
    ON pl.user_id = pr.id
   AND pl.deleted_at IS NULL
   AND pl.site_status = 'active'
   AND pl.is_public = true
  WHERE pr.is_profile_public = true
    AND pr.is_banned = false
  GROUP BY pr.id, pr.username, pr.display_name, pr.location, pr.streak_weeks
  ORDER BY total_trees DESC, pr.streak_weeks DESC, pr.created_at ASC
  LIMIT LEAST(GREATEST(p_limit, 1), 100)
  OFFSET GREATEST(p_offset, 0);
$$;

-- ----------------------------------------------------------------------------
-- 6. Public profile (/u) with per-planting photo proof status
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_public_profile(p_username text)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'username', pr.username,
    'displayName', pr.display_name,
    'bio', pr.bio,
    'location', pr.location,
    'streakWeeks', pr.streak_weeks,
    'joinedAt', pr.created_at,
    'totalTrees', COALESCE((
      SELECT SUM(pl.trees_count)
      FROM public.plantings pl
      WHERE pl.user_id = pr.id
        AND pl.deleted_at IS NULL
        AND pl.site_status = 'active'
        AND pl.is_public = true
        AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id)
    ), 0),
    'unverifiedTrees', COALESCE((
      SELECT SUM(pl.trees_count)
      FROM public.plantings pl
      WHERE pl.user_id = pr.id
        AND pl.deleted_at IS NULL
        AND pl.site_status = 'active'
        AND pl.is_public = true
        AND NOT EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id)
    ), 0),
    'uniqueSpecies', COALESCE((
      SELECT COUNT(DISTINCT COALESCE(s.common_name, pl.custom_species_name))
      FROM public.plantings pl
      LEFT JOIN public.species s ON s.id = pl.species_id
      WHERE pl.user_id = pr.id
        AND pl.deleted_at IS NULL
        AND pl.site_status = 'active'
        AND pl.is_public = true
        AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id)
    ), 0),
    'publicPlantings', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'id', pl.id,
          'speciesName', COALESCE(s.common_name, pl.custom_species_name, 'Tree'),
          'scientificName', s.scientific_name,
          'treesCount', pl.trees_count,
          'acceptedTrees', CASE
            WHEN EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id) THEN pl.trees_count
            ELSE 0
          END,
          'hasPhotoProof', EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id),
          'photoCount', (SELECT COUNT(*) FROM public.planting_photos pp WHERE pp.planting_id = pl.id),
          'condition', pl.condition::text,
          'protectionType', pl.protection_type::text,
          'siteStatus', pl.site_status::text,
          'plantingDate', pl.planting_date,
          'locationName', pl.location_name,
          'replantedFromId', pl.replanted_from_id,
          'timeline', COALESCE((
            SELECT jsonb_agg(
              jsonb_build_object(
                'id', gc.id,
                'checkedAt', gc.checked_at,
                'status', gc.status::text,
                'growthStage', gc.growth_stage::text,
                'survivedCount', gc.survived_count,
                'heightCm', gc.height_cm,
                'lossCause', gc.loss_cause::text,
                'notes', gc.notes
              )
              ORDER BY gc.checked_at ASC, gc.created_at ASC
            )
            FROM (
              SELECT *
              FROM public.growth_checkins
              WHERE planting_id = pl.id
              ORDER BY checked_at DESC, created_at DESC
              LIMIT 10
            ) gc
          ), '[]'::jsonb)
        )
        ORDER BY pl.planting_date DESC, pl.created_at DESC
      )
      FROM (
        SELECT *
        FROM public.plantings
        WHERE user_id = pr.id
          AND deleted_at IS NULL
          AND is_public = true
        ORDER BY planting_date DESC, created_at DESC
        LIMIT 20
      ) pl
      LEFT JOIN public.species s ON s.id = pl.species_id
    ), '[]'::jsonb)
  )
  FROM public.profiles pr
  WHERE pr.username = lower(p_username)
    AND pr.is_profile_public = true
    AND pr.is_banned = false
  LIMIT 1;
$$;

-- ----------------------------------------------------------------------------
-- 7. QR / Tree verification page (/verify?tree=)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.get_public_planting(p_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'id', p.id,
    'speciesName', COALESCE(s.common_name, p.custom_species_name, 'Tree'),
    'scientificName', s.scientific_name,
    'treesCount', p.trees_count,
    'acceptedTrees', CASE
      WHEN EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id) THEN p.trees_count
      ELSE 0
    END,
    'hasPhotoProof', EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id),
    'photoCount', (SELECT COUNT(*) FROM public.planting_photos pp WHERE pp.planting_id = p.id),
    'condition', p.condition::text,
    'protectionType', p.protection_type::text,
    'siteStatus', p.site_status::text,
    'plantingDate', p.planting_date,
    'replantedFromId', p.replanted_from_id,
    'isPublic', p.is_public,
    'latestStatus', (
      SELECT gc.status::text
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'latestCheckedAt', (
      SELECT gc.checked_at
      FROM public.growth_checkins gc
      WHERE gc.planting_id = p.id
      ORDER BY gc.checked_at DESC, gc.created_at DESC
      LIMIT 1
    ),
    'locationName', CASE WHEN p.is_public THEN p.location_name ELSE NULL END,
    'planterName', CASE
      WHEN p.is_public AND pr.is_profile_public THEN COALESCE(pr.display_name, pr.username)
      ELSE NULL
    END,
    'planterHandle', CASE
      WHEN p.is_public AND pr.is_profile_public THEN pr.username
      ELSE NULL
    END,
    'timeline', COALESCE((
      SELECT jsonb_agg(
        jsonb_build_object(
          'id', gc.id,
          'checkedAt', gc.checked_at,
          'status', gc.status::text,
          'growthStage', gc.growth_stage::text,
          'survivedCount', gc.survived_count,
          'heightCm', gc.height_cm,
          'lossCause', CASE WHEN p.is_public THEN gc.loss_cause::text ELSE NULL END,
          'notes', CASE WHEN p.is_public THEN gc.notes ELSE NULL END
        )
        ORDER BY gc.checked_at ASC, gc.created_at ASC
      )
      FROM (
        SELECT *
        FROM public.growth_checkins
        WHERE planting_id = p.id
        ORDER BY checked_at ASC, created_at ASC
        LIMIT 50
      ) gc
    ), '[]'::jsonb)
  )
  FROM public.plantings p
  JOIN public.profiles pr ON pr.id = p.user_id
  LEFT JOIN public.species s ON s.id = p.species_id
  WHERE p.id = p_id
    AND p.deleted_at IS NULL
    AND pr.is_banned = false
  LIMIT 1;
$$;

GRANT EXECUTE ON FUNCTION public.get_public_planting(uuid) TO anon, authenticated;

-- ----------------------------------------------------------------------------
-- 8. Public community growth feed with photo-proof verification flag
-- ----------------------------------------------------------------------------
DROP FUNCTION IF EXISTS public.get_community_growth_feed(integer, integer);
CREATE OR REPLACE FUNCTION public.get_community_growth_feed(
  p_limit integer DEFAULT 20,
  p_offset integer DEFAULT 0
)
RETURNS TABLE (
  event_id uuid,
  event_type text,
  planting_id uuid,
  username text,
  display_name text,
  species_name text,
  trees_count integer,
  has_photo_proof boolean,
  planting_date date,
  current_stage text,
  stage_at_event text,
  status text,
  survived_count integer,
  height_cm numeric,
  loss_cause text,
  protection_type text,
  site_status text,
  location_name text,
  notes text,
  event_date date,
  created_at timestamptz
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT *
  FROM (
    SELECT
      gc.id AS event_id,
      'stage_update'::text AS event_type,
      pl.id AS planting_id,
      pr.username,
      COALESCE(pr.display_name, pr.username) AS display_name,
      COALESCE(s.common_name, pl.custom_species_name, 'Tree') AS species_name,
      pl.trees_count,
      EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id) AS has_photo_proof,
      pl.planting_date,
      pl.condition::text AS current_stage,
      COALESCE(gc.growth_stage, pl.condition)::text AS stage_at_event,
      gc.status::text AS status,
      gc.survived_count::integer AS survived_count,
      gc.height_cm::numeric AS height_cm,
      gc.loss_cause::text AS loss_cause,
      pl.protection_type::text AS protection_type,
      pl.site_status::text AS site_status,
      pl.location_name AS location_name,
      gc.notes AS notes,
      gc.checked_at::date AS event_date,
      gc.created_at::timestamptz AS created_at
    FROM public.growth_checkins gc
    JOIN public.plantings pl ON pl.id = gc.planting_id
    JOIN public.profiles pr ON pr.id = pl.user_id
    LEFT JOIN public.species s ON s.id = pl.species_id
    WHERE pl.deleted_at IS NULL
      AND pl.is_public = true
      AND pr.is_profile_public = true
      AND pr.is_banned = false

    UNION ALL

    SELECT
      pl.id AS event_id,
      'planted'::text AS event_type,
      pl.id AS planting_id,
      pr.username,
      COALESCE(pr.display_name, pr.username) AS display_name,
      COALESCE(s.common_name, pl.custom_species_name, 'Tree') AS species_name,
      pl.trees_count,
      EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = pl.id) AS has_photo_proof,
      pl.planting_date,
      pl.condition::text AS current_stage,
      pl.condition::text AS stage_at_event,
      NULL::text AS status,
      pl.trees_count::integer AS survived_count,
      NULL::numeric AS height_cm,
      NULL::text AS loss_cause,
      pl.protection_type::text AS protection_type,
      pl.site_status::text AS site_status,
      pl.location_name AS location_name,
      pl.notes AS notes,
      pl.planting_date::date AS event_date,
      pl.created_at::timestamptz AS created_at
    FROM public.plantings pl
    JOIN public.profiles pr ON pr.id = pl.user_id
    LEFT JOIN public.species s ON s.id = pl.species_id
    WHERE pl.deleted_at IS NULL
      AND pl.is_public = true
      AND pr.is_profile_public = true
      AND pr.is_banned = false
  ) feed
  ORDER BY event_date DESC, created_at DESC
  LIMIT LEAST(GREATEST(p_limit, 1), 50)
  OFFSET GREATEST(p_offset, 0);
$$;

GRANT EXECUTE ON FUNCTION public.get_community_growth_feed(integer, integer) TO anon, authenticated;

-- ----------------------------------------------------------------------------
-- 9. Certificates only credit photo-verified active plantings
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.issue_certificate(
  p_recipient_name text,
  p_organization_id uuid DEFAULT NULL
)
RETURNS public.certificates
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_plan public.plan_tier;
  v_trees integer;
  v_species integer;
  v_code text;
  v_cert public.certificates;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'UNAUTHORIZED';
  END IF;

  IF p_organization_id IS NOT NULL THEN
    IF NOT public.has_org_role(p_organization_id, ARRAY['owner','admin']::public.org_role[]) THEN
      RAISE EXCEPTION 'FORBIDDEN: Only org owners or admins can issue organization certificates';
    END IF;
    v_plan := public.org_effective_plan(p_organization_id);
  ELSE
    v_plan := public.user_effective_plan(v_uid);
  END IF;

  IF v_plan = 'free' THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Certificates require a Pro or Team plan';
  END IF;

  SELECT
    COALESCE(SUM(trees_count), 0)::integer,
    COALESCE(COUNT(DISTINCT COALESCE(species_id::text, custom_species_name)), 0)::integer
  INTO v_trees, v_species
  FROM public.plantings p
  WHERE p.deleted_at IS NULL
    AND p.site_status = 'active'
    AND EXISTS (SELECT 1 FROM public.planting_photos pp WHERE pp.planting_id = p.id)
    AND (
      (p_organization_id IS NOT NULL AND p.organization_id = p_organization_id)
      OR (p_organization_id IS NULL AND p.user_id = v_uid AND p.organization_id IS NULL)
    );

  IF v_trees < 1 THEN
    RAISE EXCEPTION 'NO_PLANTINGS: Upload at least one planting site proof photo before issuing a certificate';
  END IF;

  v_code := 'TQ-' || to_char(now(), 'YYYY') || '-' || upper(substr(encode(gen_random_bytes(4), 'hex'), 1, 6));

  INSERT INTO public.certificates (code, user_id, organization_id, recipient_name, tree_count_snapshot, species_count_snapshot)
  VALUES (v_code, v_uid, p_organization_id, trim(p_recipient_name), v_trees, v_species)
  RETURNING * INTO v_cert;

  RETURN v_cert;
END;
$$;


-- ============================================================================
-- Treequill Seed Data: 30 Species + Milestone Badges
-- Safe to run repeatedly (idempotent via ON CONFLICT DO UPDATE).
-- Note: CO2 kg/year figures are rough species-group estimate ranges only;
--       verified regional values are flagged in docs/CONTENT_REVIEW_CHECKLIST.md.
-- ============================================================================

INSERT INTO public.species (
  slug, common_name, scientific_name, family, region, climate_zones,
  avg_co2_kg_low, avg_co2_kg_high, is_custom, is_verified
) VALUES
  ('neem-tree-planting-guide', 'Neem', 'Azadirachta indica', 'Meliaceae', 'South Asia', ARRAY['Tropical', 'Subtropical', 'Semi-arid'], 10.0, 22.0, false, true),
  ('mango-tree-planting-guide', 'Mango', 'Mangifera indica', 'Anacardiaceae', 'South & Southeast Asia', ARRAY['Tropical', 'Subtropical'], 10.0, 20.0, false, true),
  ('banyan-tree-planting-guide', 'Banyan', 'Ficus benghalensis', 'Moraceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 14.0, 28.0, false, true),
  ('peepal-tree-planting-guide', 'Peepal (Sacred Fig)', 'Ficus religiosa', 'Moraceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 12.0, 25.0, false, true),
  ('moringa-tree-planting-guide', 'Moringa (Drumstick)', 'Moringa oleifera', 'Moringaceae', 'South Asia & East Africa', ARRAY['Tropical', 'Semi-arid'], 5.0, 12.0, false, true),
  ('teak-tree-planting-guide', 'Teak', 'Tectona grandis', 'Lamiaceae', 'South & Southeast Asia', ARRAY['Tropical'], 12.0, 24.0, false, true),
  ('amla-tree-planting-guide', 'Amla (Indian Gooseberry)', 'Phyllanthus emblica', 'Phyllanthaceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 7.0, 15.0, false, true),
  ('jamun-tree-planting-guide', 'Jamun (Java Plum)', 'Syzygium cumini', 'Myrtaceae', 'South & Southeast Asia', ARRAY['Tropical', 'Subtropical'], 10.0, 21.0, false, true),
  ('tamarind-tree-planting-guide', 'Tamarind', 'Tamarindus indica', 'Fabaceae', 'Tropical Africa & South Asia', ARRAY['Tropical', 'Semi-arid'], 11.0, 22.0, false, true),
  ('coconut-palm-planting-guide', 'Coconut Palm', 'Cocos nucifera', 'Arecaceae', 'Coastal Tropics', ARRAY['Tropical Coastal'], 8.0, 18.0, false, true),
  ('mangrove-tree-planting-guide', 'Red Mangrove', 'Rhizophora mangle', 'Rhizophoraceae', 'Tropical & Subtropical Coasts', ARRAY['Tropical Coastal'], 10.0, 24.0, false, true),
  ('baobab-tree-planting-guide', 'African Baobab', 'Adansonia digitata', 'Malvaceae', 'Sub-Saharan Africa', ARRAY['Semi-arid', 'Savanna'], 12.0, 26.0, false, true),
  ('acacia-tree-planting-guide', 'Umbrella Thorn Acacia', 'Vachellia tortilis', 'Fabaceae', 'Africa & Middle East', ARRAY['Arid', 'Semi-arid'], 6.0, 14.0, false, true),
  ('shea-tree-planting-guide', 'Shea Tree', 'Vitellaria paradoxa', 'Sapotaceae', 'West & Central Africa', ARRAY['Savanna', 'Semi-arid'], 8.0, 17.0, false, true),
  ('olive-tree-planting-guide', 'Olive', 'Olea europaea', 'Oleaceae', 'Mediterranean', ARRAY['Mediterranean', 'Warm Temperate'], 6.0, 14.0, false, true),
  ('date-palm-planting-guide', 'Date Palm', 'Phoenix dactylifera', 'Arecaceae', 'North Africa & Middle East', ARRAY['Arid', 'Subtropical'], 7.0, 15.0, false, true),
  ('eucalyptus-tree-planting-guide', 'Blue Gum Eucalyptus', 'Eucalyptus globulus', 'Myrtaceae', 'Australia & Temperate Zones', ARRAY['Temperate', 'Mediterranean'], 12.0, 25.0, false, true),
  ('jacaranda-tree-planting-guide', 'Blue Jacaranda', 'Jacaranda mimosifolia', 'Bignoniaceae', 'South America & Subtropics', ARRAY['Subtropical', 'Warm Temperate'], 8.0, 17.0, false, true),
  ('guava-tree-planting-guide', 'Guava', 'Psidium guajava', 'Myrtaceae', 'Americas & Tropics', ARRAY['Tropical', 'Subtropical'], 5.0, 12.0, false, true),
  ('avocado-tree-planting-guide', 'Avocado', 'Persea americana', 'Lauraceae', 'Central America & Subtropics', ARRAY['Subtropical', 'Warm Temperate'], 8.0, 18.0, false, true),
  ('oak-tree-planting-guide', 'White Oak', 'Quercus alba', 'Fagaceae', 'North America & Europe', ARRAY['Temperate'], 10.0, 22.0, false, true),
  ('maple-tree-planting-guide', 'Sugar Maple', 'Acer saccharum', 'Sapindaceae', 'North America', ARRAY['Temperate', 'Continental'], 9.0, 20.0, false, true),
  ('pine-tree-planting-guide', 'Scots Pine', 'Pinus sylvestris', 'Pinaceae', 'Eurasia & Temperate North', ARRAY['Temperate', 'Boreal'], 8.0, 18.0, false, true),
  ('birch-tree-planting-guide', 'Silver Birch', 'Betula pendula', 'Betulaceae', 'Europe & Northern Asia', ARRAY['Temperate', 'Cool Temperate'], 6.0, 15.0, false, true),
  ('willow-tree-planting-guide', 'Weeping Willow', 'Salix babylonica', 'Salicaceae', 'Temperate & Riparian', ARRAY['Temperate'], 9.0, 19.0, false, true),
  ('cedar-tree-planting-guide', 'Deodar Cedar', 'Cedrus deodara', 'Pinaceae', 'Himalayas & Temperate', ARRAY['Mountain Temperate'], 11.0, 23.0, false, true),
  ('redwood-tree-planting-guide', 'Coast Redwood', 'Sequoia sempervirens', 'Cupressaceae', 'Pacific Coast', ARRAY['Temperate Coastal'], 15.0, 32.0, false, true),
  ('apple-tree-planting-guide', 'Apple', 'Malus domestica', 'Rosaceae', 'Temperate Worldwide', ARRAY['Temperate'], 5.0, 12.0, false, true),
  ('walnut-tree-planting-guide', 'Black Walnut', 'Juglans nigra', 'Juglandaceae', 'North America & Europe', ARRAY['Temperate'], 10.0, 21.0, false, true),
  ('cherry-blossom-planting-guide', 'Yoshino Cherry', 'Prunus Ã— yedoensis', 'Rosaceae', 'East Asia & Temperate', ARRAY['Temperate'], 5.0, 13.0, false, true)
ON CONFLICT (slug) DO UPDATE SET
  common_name = EXCLUDED.common_name,
  scientific_name = EXCLUDED.scientific_name,
  family = EXCLUDED.family,
  region = EXCLUDED.region,
  climate_zones = EXCLUDED.climate_zones,
  avg_co2_kg_low = EXCLUDED.avg_co2_kg_low,
  avg_co2_kg_high = EXCLUDED.avg_co2_kg_high;

INSERT INTO public.badges (code, name, description, threshold) VALUES
  ('first_root', 'First Root', 'Logged your very first tree in Treequill.', 1),
  ('ten_strong', 'Ten Trees Strong', 'Recorded 10 trees across your planting sites.', 10),
  ('twenty_five_grove', 'Small Grove', 'Reached 25 recorded trees.', 25),
  ('hundred_canopy', 'Century Canopy', 'Logged 100 trees and followed their progress.', 100),
  ('species_steward', 'Species Steward', 'Planted 5 or more distinct tree species.', 5)
ON CONFLICT (code) DO UPDATE SET
  name = EXCLUDED.name,
  description = EXCLUDED.description,
  threshold = EXCLUDED.threshold;

-- Support Google Play Billing alongside Stripe and Razorpay
ALTER TYPE public.billing_provider ADD VALUE IF NOT EXISTS 'google_play';

-- Reload PostgREST schema cache so new columns & RPCs work immediately
NOTIFY pgrst, 'reload schema';