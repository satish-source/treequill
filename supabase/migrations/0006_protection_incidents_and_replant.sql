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
