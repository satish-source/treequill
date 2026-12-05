-- ============================================================================
-- Treequill Migration 0002: Row Level Security, DB Plan Limits, RPCs & Storage
-- ============================================================================

-- ----------------------------------------------------------------------------
-- Security Helper Functions
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1 FROM public.profiles
    WHERE id = auth.uid() AND role = 'admin' AND is_banned = false
  );
$$;

CREATE OR REPLACE FUNCTION public.user_effective_plan(p_uid uuid)
RETURNS public.plan_tier
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT COALESCE(
    (
      SELECT s.plan
      FROM public.subscriptions s
      WHERE s.user_id = p_uid
        AND s.status IN ('active', 'trialing')
        AND (s.current_period_end IS NULL OR s.current_period_end > now())
      LIMIT 1
    ),
    'free'::public.plan_tier
  );
$$;

CREATE OR REPLACE FUNCTION public.org_effective_plan(p_org_id uuid)
RETURNS public.plan_tier
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT COALESCE(
    (
      SELECT s.plan
      FROM public.subscriptions s
      WHERE s.organization_id = p_org_id
        AND s.status IN ('active', 'trialing')
        AND (s.current_period_end IS NULL OR s.current_period_end > now())
      LIMIT 1
    ),
    'free'::public.plan_tier
  );
$$;

CREATE OR REPLACE FUNCTION public.is_org_member(p_org_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT p_org_id IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.org_members m
    WHERE m.organization_id = p_org_id AND m.user_id = auth.uid()
  );
$$;

CREATE OR REPLACE FUNCTION public.has_org_role(p_org_id uuid, p_roles public.org_role[])
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT p_org_id IS NOT NULL AND EXISTS (
    SELECT 1 FROM public.org_members m
    WHERE m.organization_id = p_org_id
      AND m.user_id = auth.uid()
      AND m.role = ANY(p_roles)
  );
$$;

CREATE OR REPLACE FUNCTION public.effective_plan_for_planting(p_planting_id uuid)
RETURNS public.plan_tier
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT CASE
    WHEN p.organization_id IS NOT NULL THEN public.org_effective_plan(p.organization_id)
    ELSE public.user_effective_plan(p.user_id)
  END
  FROM public.plantings p
  WHERE p.id = p_planting_id;
$$;

-- ----------------------------------------------------------------------------
-- Database-Enforced Triggers (Privilege Escalation & Plan Limits)
-- ----------------------------------------------------------------------------

-- 1. Prevent users from changing role or ban status on profiles
CREATE OR REPLACE FUNCTION public.guard_profile_sensitive_columns()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
  IF auth.role() <> 'service_role' THEN
    IF NEW.role IS DISTINCT FROM OLD.role OR NEW.is_banned IS DISTINCT FROM OLD.is_banned THEN
      RAISE EXCEPTION 'FORBIDDEN_FIELD_MUTATION: role and ban status cannot be changed by client';
    END IF;
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_guard_profile_columns
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION public.guard_profile_sensitive_columns();

-- 2. Enforce Free plan 25-tree cap & ownership immutability on plantings
CREATE OR REPLACE FUNCTION public.enforce_planting_plan_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_plan public.plan_tier;
  v_existing_trees bigint;
  v_new_total bigint;
BEGIN
  IF TG_OP = 'UPDATE' AND auth.role() <> 'service_role' THEN
    IF NEW.user_id IS DISTINCT FROM OLD.user_id THEN
      RAISE EXCEPTION 'OWNERSHIP_IMMUTABLE: user_id cannot be reassigned';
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
    SELECT COALESCE(SUM(trees_count), 0)
      INTO v_existing_trees
      FROM public.plantings
      WHERE user_id = NEW.user_id
        AND organization_id IS NULL
        AND deleted_at IS NULL
        AND (TG_OP = 'INSERT' OR id <> NEW.id);

    v_new_total := v_existing_trees + NEW.trees_count;
    IF v_new_total > 25 THEN
      RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Free plan supports up to 25 active trees (requested total: %). Upgrade to Pro for unlimited tracking.', v_new_total;
    END IF;
  END IF;

  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_enforce_planting_plan_limit
  BEFORE INSERT OR UPDATE ON public.plantings
  FOR EACH ROW EXECUTE FUNCTION public.enforce_planting_plan_limit();

-- 3. Enforce photo upload plan limits (0 on Free, 5 on Pro, 10 on Team)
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
  IF v_plan = 'free' THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Photo uploads require a Pro or Team plan';
  END IF;

  v_max_photos := CASE WHEN v_plan = 'team' THEN 10 ELSE 5 END;
  SELECT COUNT(*) INTO v_current_count FROM public.planting_photos WHERE planting_id = NEW.planting_id;

  IF v_current_count >= v_max_photos THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Maximum % photos allowed per planting record on your current plan', v_max_photos;
  END IF;

  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_enforce_photo_plan_limit
  BEFORE INSERT ON public.planting_photos
  FOR EACH ROW EXECUTE FUNCTION public.enforce_photo_plan_limit();

-- 4. Enforce Free plan cap of 3 active reminders
CREATE OR REPLACE FUNCTION public.enforce_reminder_plan_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_plan public.plan_tier;
  v_active_count integer;
BEGIN
  v_plan := public.user_effective_plan(NEW.user_id);
  IF v_plan = 'free' AND NEW.status IN ('pending', 'processing') THEN
    SELECT COUNT(*) INTO v_active_count
    FROM public.reminders
    WHERE user_id = NEW.user_id AND status IN ('pending', 'processing');

    IF v_active_count >= 3 THEN
      RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Free plan supports up to 3 active reminders. Upgrade to Pro for unlimited email reminders.';
    END IF;
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_enforce_reminder_plan_limit
  BEFORE INSERT ON public.reminders
  FOR EACH ROW EXECUTE FUNCTION public.enforce_reminder_plan_limit();

-- 5. Enforce Team seat limits on org member joins & invites
CREATE OR REPLACE FUNCTION public.enforce_org_seat_limit()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_limit integer;
  v_members integer;
  v_pending integer;
BEGIN
  SELECT seat_limit INTO v_limit FROM public.organizations WHERE id = NEW.organization_id;
  SELECT COUNT(*) INTO v_members FROM public.org_members WHERE organization_id = NEW.organization_id;
  SELECT COUNT(*) INTO v_pending FROM public.org_invites
    WHERE organization_id = NEW.organization_id AND accepted_at IS NULL AND expires_at > now();

  IF (v_members + v_pending + 1) > COALESCE(v_limit, 5) THEN
    RAISE EXCEPTION 'PLAN_LIMIT_EXCEEDED: Organization seat limit (%) reached', v_limit;
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_enforce_org_invite_seats
  BEFORE INSERT ON public.org_invites
  FOR EACH ROW EXECUTE FUNCTION public.enforce_org_seat_limit();

-- ----------------------------------------------------------------------------
-- Enable RLS on ALL tables & define strict policies
-- ----------------------------------------------------------------------------
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.organizations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.org_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.org_invites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.org_challenges ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.webhook_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.species ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.plantings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.growth_checkins ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.planting_photos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.reminders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.certificates ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.badges ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_badges ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.partner_organizations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sponsor_projects ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sponsorship_orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.content_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_logs ENABLE ROW LEVEL SECURITY;

-- Profiles
CREATE POLICY profiles_select_own_or_admin ON public.profiles
  FOR SELECT USING (id = auth.uid() OR public.is_admin());

CREATE POLICY profiles_update_own ON public.profiles
  FOR UPDATE USING (id = auth.uid() AND is_banned = false)
  WITH CHECK (id = auth.uid());

-- Subscriptions (read-only for owner/org/admin; writes only via service_role webhook)
CREATE POLICY subscriptions_select_scope ON public.subscriptions
  FOR SELECT USING (
    user_id = auth.uid()
    OR public.is_org_member(organization_id)
    OR public.is_admin()
  );

-- Organizations (Team plan required to create)
CREATE POLICY orgs_select_member_or_admin ON public.organizations
  FOR SELECT USING (public.is_org_member(id) OR public.is_admin());

CREATE POLICY orgs_insert_team_plan ON public.organizations
  FOR INSERT WITH CHECK (
    created_by = auth.uid()
    AND public.user_effective_plan(auth.uid()) = 'team'
  );

CREATE POLICY orgs_update_admin ON public.organizations
  FOR UPDATE USING (public.has_org_role(id, ARRAY['owner','admin']::public.org_role[]))
  WITH CHECK (public.has_org_role(id, ARRAY['owner','admin']::public.org_role[]));

CREATE POLICY orgs_delete_owner ON public.organizations
  FOR DELETE USING (public.has_org_role(id, ARRAY['owner']::public.org_role[]));

-- Org Members
CREATE POLICY org_members_select ON public.org_members
  FOR SELECT USING (public.is_org_member(organization_id) OR public.is_admin());

CREATE POLICY org_members_manage ON public.org_members
  FOR DELETE USING (
    user_id = auth.uid()
    OR public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[])
  );

CREATE POLICY org_members_role_update ON public.org_members
  FOR UPDATE USING (public.has_org_role(organization_id, ARRAY['owner']::public.org_role[]))
  WITH CHECK (public.has_org_role(organization_id, ARRAY['owner']::public.org_role[]));

-- Org Invites
CREATE POLICY org_invites_select_admin ON public.org_invites
  FOR SELECT USING (public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[]));

CREATE POLICY org_invites_insert_admin ON public.org_invites
  FOR INSERT WITH CHECK (
    invited_by = auth.uid()
    AND public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[])
  );

CREATE POLICY org_invites_delete_admin ON public.org_invites
  FOR DELETE USING (public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[]));

-- Org Challenges
CREATE POLICY org_challenges_select ON public.org_challenges
  FOR SELECT USING (public.is_org_member(organization_id));

CREATE POLICY org_challenges_write ON public.org_challenges
  FOR ALL USING (public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[]))
  WITH CHECK (public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[]));

-- Species
CREATE POLICY species_select_catalog_or_own ON public.species
  FOR SELECT USING (is_custom = false OR created_by = auth.uid());

CREATE POLICY species_insert_pro_team ON public.species
  FOR INSERT WITH CHECK (
    is_custom = true
    AND created_by = auth.uid()
    AND public.user_effective_plan(auth.uid()) IN ('pro', 'team')
  );

CREATE POLICY species_update_delete_own ON public.species
  FOR DELETE USING (is_custom = true AND created_by = auth.uid());

-- Plantings
CREATE POLICY plantings_select_scoped ON public.plantings
  FOR SELECT USING (
    user_id = auth.uid()
    OR public.is_org_member(organization_id)
    OR public.is_admin()
  );

CREATE POLICY plantings_insert_scoped ON public.plantings
  FOR INSERT WITH CHECK (
    user_id = auth.uid()
    AND (organization_id IS NULL OR public.is_org_member(organization_id))
  );

CREATE POLICY plantings_update_scoped ON public.plantings
  FOR UPDATE USING (
    user_id = auth.uid()
    OR public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[])
  )
  WITH CHECK (
    user_id = auth.uid()
    OR public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[])
  );

CREATE POLICY plantings_delete_scoped ON public.plantings
  FOR DELETE USING (
    user_id = auth.uid()
    OR public.has_org_role(organization_id, ARRAY['owner','admin']::public.org_role[])
  );

-- Growth Check-ins (Pro & Team only)
CREATE POLICY checkins_select_scoped ON public.growth_checkins
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.plantings p
      WHERE p.id = planting_id
        AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id) OR public.is_admin())
    )
  );

CREATE POLICY checkins_insert_pro_team ON public.growth_checkins
  FOR INSERT WITH CHECK (
    user_id = auth.uid()
    AND public.effective_plan_for_planting(planting_id) IN ('pro', 'team')
    AND EXISTS (
      SELECT 1 FROM public.plantings p
      WHERE p.id = planting_id AND p.deleted_at IS NULL
        AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id))
    )
  );

CREATE POLICY checkins_delete_own ON public.growth_checkins
  FOR DELETE USING (user_id = auth.uid());

-- Planting Photos
CREATE POLICY photos_select_scoped ON public.planting_photos
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.plantings p
      WHERE p.id = planting_id
        AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id) OR public.is_admin())
    )
  );

CREATE POLICY photos_insert_scoped ON public.planting_photos
  FOR INSERT WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
      SELECT 1 FROM public.plantings p
      WHERE p.id = planting_id AND p.deleted_at IS NULL
        AND (p.user_id = auth.uid() OR public.is_org_member(p.organization_id))
    )
  );

CREATE POLICY photos_delete_scoped ON public.planting_photos
  FOR DELETE USING (user_id = auth.uid() OR public.is_admin());

-- Reminders
CREATE POLICY reminders_own_all ON public.reminders
  FOR ALL USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());

-- Certificates
CREATE POLICY certificates_select_scoped ON public.certificates
  FOR SELECT USING (
    user_id = auth.uid()
    OR public.is_org_member(organization_id)
    OR public.is_admin()
  );

-- Badges
CREATE POLICY badges_public_read ON public.badges FOR SELECT USING (true);
CREATE POLICY user_badges_own_read ON public.user_badges
  FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

-- Phase 4 Marketplace
CREATE POLICY partners_select_approved_or_own ON public.partner_organizations
  FOR SELECT USING (status = 'approved' OR owner_user_id = auth.uid() OR public.is_admin());

CREATE POLICY partners_insert_own ON public.partner_organizations
  FOR INSERT WITH CHECK (owner_user_id = auth.uid());

CREATE POLICY sponsor_projects_public_active ON public.sponsor_projects
  FOR SELECT USING (
    is_active = true AND EXISTS (
      SELECT 1 FROM public.partner_organizations po
      WHERE po.id = partner_id AND po.status = 'approved'
    )
  );

CREATE POLICY sponsorship_orders_select_scope ON public.sponsorship_orders
  FOR SELECT USING (
    sponsor_user_id = auth.uid()
    OR public.is_admin()
    OR EXISTS (
      SELECT 1 FROM public.sponsor_projects sp
      JOIN public.partner_organizations po ON po.id = sp.partner_id
      WHERE sp.id = project_id AND po.owner_user_id = auth.uid()
    )
  );

CREATE POLICY sponsorship_orders_partner_proof_update ON public.sponsorship_orders
  FOR UPDATE USING (
    EXISTS (
      SELECT 1 FROM public.sponsor_projects sp
      JOIN public.partner_organizations po ON po.id = sp.partner_id
      WHERE sp.id = project_id AND po.owner_user_id = auth.uid() AND po.status = 'approved'
    )
  )
  WITH CHECK (status IN ('planted', 'proof_submitted'));

-- Content Reports & Audit Logs
CREATE POLICY reports_insert_authenticated ON public.content_reports
  FOR INSERT WITH CHECK (auth.uid() IS NOT NULL AND reporter_id = auth.uid());

CREATE POLICY reports_admin_only ON public.content_reports
  FOR SELECT USING (public.is_admin());

CREATE POLICY reports_admin_update ON public.content_reports
  FOR UPDATE USING (public.is_admin())
  WITH CHECK (public.is_admin());

CREATE POLICY audit_logs_admin_select ON public.audit_logs
  FOR SELECT USING (public.is_admin());

-- ----------------------------------------------------------------------------
-- SQL Aggregation Views & Safe Public RPCs
-- ----------------------------------------------------------------------------

-- Real live counters for the public landing page (no PII exposed)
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
    COALESCE((SELECT SUM(trees_count) FROM public.plantings WHERE deleted_at IS NULL), 0)::bigint AS total_trees,
    COALESCE((SELECT COUNT(*) FROM public.profiles WHERE is_banned = false), 0)::bigint AS total_users,
    COALESCE((SELECT COUNT(*) FROM public.species WHERE is_custom = false), 0)::bigint AS total_species,
    COALESCE((SELECT COUNT(*) FROM public.plantings WHERE deleted_at IS NULL), 0)::bigint AS total_plantings;
$$;

-- User dashboard analytics computed strictly in PostgreSQL
CREATE OR REPLACE FUNCTION public.get_user_analytics()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = public
AS $$
  WITH active_plantings AS (
    SELECT p.*, COALESCE(s.common_name, p.custom_species_name, 'Other') AS species_label,
           COALESCE(s.avg_co2_kg_low, 5.0) AS co2_low,
           COALESCE(s.avg_co2_kg_high, 15.0) AS co2_high
    FROM public.plantings p
    LEFT JOIN public.species s ON s.id = p.species_id
    WHERE p.user_id = auth.uid()
      AND p.organization_id IS NULL
      AND p.deleted_at IS NULL
  ),
  latest_checkins AS (
    SELECT DISTINCT ON (gc.planting_id) gc.planting_id, gc.survived_count, gc.status
    FROM public.growth_checkins gc
    JOIN active_plantings ap ON ap.id = gc.planting_id
    ORDER BY gc.planting_id, gc.checked_at DESC, gc.created_at DESC
  )
  SELECT jsonb_build_object(
    'totalTrees', COALESCE((SELECT SUM(trees_count) FROM active_plantings), 0),
    'totalRecords', COALESCE((SELECT COUNT(*) FROM active_plantings), 0),
    'uniqueSpecies', COALESCE((SELECT COUNT(DISTINCT species_label) FROM active_plantings), 0),
    'estimatedAnnualCo2KgLow', COALESCE((SELECT ROUND(SUM(trees_count * co2_low), 1) FROM active_plantings), 0),
    'estimatedAnnualCo2KgHigh', COALESCE((SELECT ROUND(SUM(trees_count * co2_high), 1) FROM active_plantings), 0),
    'checkedSurvivalRate', (
      SELECT CASE WHEN SUM(ap.trees_count) > 0
        THEN ROUND((SUM(lc.survived_count)::numeric / SUM(ap.trees_count)::numeric) * 100, 1)
        ELSE NULL END
      FROM latest_checkins lc
      JOIN active_plantings ap ON ap.id = lc.planting_id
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
    'monthlyTimeline', COALESCE((
      SELECT jsonb_agg(jsonb_build_object('month', m, 'trees', cnt) ORDER BY m ASC)
      FROM (SELECT to_char(planting_date, 'YYYY-MM') AS m, SUM(trees_count) AS cnt FROM active_plantings GROUP BY 1) t
    ), '[]'::jsonb)
  );
$$;

-- Safe opt-in public profile lookup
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
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.is_public = true
    ), 0),
    'uniqueSpecies', COALESCE((
      SELECT COUNT(DISTINCT COALESCE(s.common_name, pl.custom_species_name))
      FROM public.plantings pl
      LEFT JOIN public.species s ON s.id = pl.species_id
      WHERE pl.user_id = pr.id AND pl.deleted_at IS NULL AND pl.is_public = true
    ), 0)
  )
  FROM public.profiles pr
  WHERE pr.username = lower(p_username)
    AND pr.is_profile_public = true
    AND pr.is_banned = false
  LIMIT 1;
$$;

-- Issue certificate RPC (Pro / Team only)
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
    AND (
      (p_organization_id IS NOT NULL AND organization_id = p_organization_id)
      OR (p_organization_id IS NULL AND user_id = v_uid AND organization_id IS NULL)
    );

  IF v_trees < 1 THEN
    RAISE EXCEPTION 'NO_PLANTINGS: Log at least one tree before issuing a certificate';
  END IF;

  v_code := 'TQ-' || to_char(now(), 'YYYY') || '-' || upper(substr(encode(gen_random_bytes(4), 'hex'), 1, 6));

  INSERT INTO public.certificates (code, user_id, organization_id, recipient_name, tree_count_snapshot, species_count_snapshot)
  VALUES (v_code, v_uid, p_organization_id, trim(p_recipient_name), v_trees, v_species)
  RETURNING * INTO v_cert;

  RETURN v_cert;
END;
$$;

-- Public certificate verification lookup (no sensitive PII)
CREATE OR REPLACE FUNCTION public.verify_certificate(p_code text)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT jsonb_build_object(
    'code', c.code,
    'recipientName', c.recipient_name,
    'treeCount', c.tree_count_snapshot,
    'speciesCount', c.species_count_snapshot,
    'issuedAt', c.issued_at,
    'organizationName', o.name
  )
  FROM public.certificates c
  LEFT JOIN public.organizations o ON o.id = c.organization_id
  WHERE upper(c.code) = upper(trim(p_code))
  LIMIT 1;
$$;

-- ----------------------------------------------------------------------------
-- Supabase Storage Buckets & Strict Folder-Scoped RLS Policies
-- ----------------------------------------------------------------------------
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES
  ('planting-photos', 'planting-photos', false, 5242880, ARRAY['image/jpeg', 'image/png', 'image/webp']),
  ('org-logos', 'org-logos', true, 2097152, ARRAY['image/jpeg', 'image/png', 'image/webp']),
  ('sponsor-proofs', 'sponsor-proofs', true, 5242880, ARRAY['image/jpeg', 'image/png', 'image/webp'])
ON CONFLICT (id) DO UPDATE SET
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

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

CREATE POLICY storage_planting_photos_insert ON storage.objects
  FOR INSERT WITH CHECK (
    bucket_id = 'planting-photos'
    AND (storage.foldername(name))[1] = auth.uid()::text
    AND public.user_effective_plan(auth.uid()) IN ('pro', 'team')
  );

CREATE POLICY storage_planting_photos_delete ON storage.objects
  FOR DELETE USING (
    bucket_id = 'planting-photos'
    AND (storage.foldername(name))[1] = auth.uid()::text
  );

CREATE POLICY storage_org_logos_insert ON storage.objects
  FOR INSERT WITH CHECK (
    bucket_id = 'org-logos'
    AND (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    AND public.has_org_role(((storage.foldername(name))[1])::uuid, ARRAY['owner','admin']::public.org_role[])
  );

CREATE POLICY storage_sponsor_proofs_insert ON storage.objects
  FOR INSERT WITH CHECK (
    bucket_id = 'sponsor-proofs'
    AND (storage.foldername(name))[1] = auth.uid()::text
    AND EXISTS (
      SELECT 1 FROM public.partner_organizations po
      WHERE po.owner_user_id = auth.uid() AND po.status = 'approved'
    )
  );
