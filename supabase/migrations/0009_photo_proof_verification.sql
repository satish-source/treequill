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
