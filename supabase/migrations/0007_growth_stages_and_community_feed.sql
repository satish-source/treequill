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
