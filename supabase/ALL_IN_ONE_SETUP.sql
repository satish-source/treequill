-- === supabase/migrations/0001_initial_schema.sql ===
-- ============================================================================
-- Treequill Migration 0001: Core Schema, Indexes, Views & RPC Functions
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ----------------------------------------------------------------------------
-- Enums
-- ----------------------------------------------------------------------------
CREATE TYPE public.user_role AS ENUM ('user', 'admin');
CREATE TYPE public.plan_tier AS ENUM ('free', 'pro', 'team');
CREATE TYPE public.subscription_status AS ENUM ('trialing', 'active', 'past_due', 'canceled', 'incomplete');
CREATE TYPE public.billing_provider AS ENUM ('stripe', 'razorpay');
CREATE TYPE public.org_role AS ENUM ('owner', 'admin', 'member');
CREATE TYPE public.plant_condition AS ENUM ('seed', 'seedling', 'sapling', 'young_tree', 'mature_tree', 'old_growth');
CREATE TYPE public.plant_use AS ENUM (
  'shade_cooling',
  'fruit_production',
  'wood_timber',
  'medicinal',
  'ornamental',
  'soil_conservation',
  'wildlife_habitat',
  'estimated_carbon',
  'other'
);
CREATE TYPE public.checkin_status AS ENUM ('thriving', 'healthy', 'stressed', 'damaged', 'dead');
CREATE TYPE public.reminder_type AS ENUM ('watering', 'checkin', 'pruning', 'custom');
CREATE TYPE public.reminder_status AS ENUM ('pending', 'processing', 'sent', 'failed', 'canceled');
CREATE TYPE public.partner_status AS ENUM ('pending', 'approved', 'suspended');
CREATE TYPE public.sponsorship_status AS ENUM ('pending', 'paid', 'planted', 'proof_submitted', 'refunded');
CREATE TYPE public.report_status AS ENUM ('open', 'reviewed', 'dismissed', 'actioned');

-- ----------------------------------------------------------------------------
-- Updated-at Trigger Helper
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.set_updated_at()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
  NEW.updated_at = now();
  RETURN NEW;
END;
$$;

-- ----------------------------------------------------------------------------
-- Profiles (1:1 with auth.users)
-- ----------------------------------------------------------------------------
CREATE TABLE public.profiles (
  id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  username text NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9][a-z0-9_-]{2,29}$'),
  display_name text CHECK (display_name IS NULL OR char_length(display_name) BETWEEN 1 AND 80),
  role public.user_role NOT NULL DEFAULT 'user',
  bio text CHECK (bio IS NULL OR char_length(bio) <= 400),
  location text CHECK (location IS NULL OR char_length(location) <= 120),
  is_profile_public boolean NOT NULL DEFAULT false,
  streak_weeks integer NOT NULL DEFAULT 0 CHECK (streak_weeks >= 0),
  last_planted_at timestamptz,
  is_banned boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_profiles_public ON public.profiles (is_profile_public, is_banned);
CREATE TRIGGER trg_profiles_updated_at
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

-- ----------------------------------------------------------------------------
-- Organizations & Teams (B2B)
-- ----------------------------------------------------------------------------
CREATE TABLE public.organizations (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL CHECK (char_length(trim(name)) BETWEEN 2 AND 120),
  slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9][a-z0-9-]{2,48}$'),
  description text CHECK (description IS NULL OR char_length(description) <= 500),
  logo_path text,
  brand_color text DEFAULT '#163020' CHECK (brand_color ~ '^#[0-9A-Fa-f]{6}$'),
  seat_limit integer NOT NULL DEFAULT 5 CHECK (seat_limit >= 1 AND seat_limit <= 5000),
  created_by uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_organizations_updated_at
  BEFORE UPDATE ON public.organizations
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

CREATE TABLE public.org_members (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  role public.org_role NOT NULL DEFAULT 'member',
  joined_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, user_id)
);

CREATE INDEX idx_org_members_user ON public.org_members (user_id, organization_id);

CREATE TABLE public.org_invites (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
  email text NOT NULL CHECK (position('@' IN email) > 1),
  role public.org_role NOT NULL DEFAULT 'member',
  token_hash text NOT NULL UNIQUE,
  invited_by uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  expires_at timestamptz NOT NULL,
  accepted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_org_invites_org_email ON public.org_invites (organization_id, lower(email));

CREATE TABLE public.org_challenges (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE CASCADE,
  title text NOT NULL CHECK (char_length(trim(title)) BETWEEN 3 AND 120),
  target_trees integer NOT NULL CHECK (target_trees >= 1),
  starts_at timestamptz NOT NULL,
  ends_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT challenge_dates_valid CHECK (ends_at > starts_at)
);

CREATE INDEX idx_org_challenges_org ON public.org_challenges (organization_id, ends_at DESC);

-- ----------------------------------------------------------------------------
-- Subscriptions & Billing Webhook Idempotency
-- ----------------------------------------------------------------------------
CREATE TABLE public.subscriptions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid UNIQUE REFERENCES auth.users(id) ON DELETE CASCADE,
  organization_id uuid UNIQUE REFERENCES public.organizations(id) ON DELETE CASCADE,
  provider public.billing_provider NOT NULL DEFAULT 'stripe',
  plan public.plan_tier NOT NULL DEFAULT 'free',
  status public.subscription_status NOT NULL DEFAULT 'active',
  customer_id text,
  external_sub_id text UNIQUE,
  price_id text,
  trial_ends_at timestamptz,
  current_period_end timestamptz,
  cancel_at_period_end boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT sub_single_owner CHECK (
    (user_id IS NOT NULL AND organization_id IS NULL)
    OR (user_id IS NULL AND organization_id IS NOT NULL)
  )
);

CREATE INDEX idx_subscriptions_customer ON public.subscriptions (customer_id);
CREATE INDEX idx_subscriptions_status_plan ON public.subscriptions (status, plan);

CREATE TRIGGER trg_subscriptions_updated_at
  BEFORE UPDATE ON public.subscriptions
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

CREATE TABLE public.webhook_events (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  provider public.billing_provider NOT NULL,
  event_id text NOT NULL UNIQUE,
  event_type text NOT NULL,
  processed_at timestamptz NOT NULL DEFAULT now()
);

-- ----------------------------------------------------------------------------
-- Species Catalog (built-in + Pro/Team custom species)
-- ----------------------------------------------------------------------------
CREATE TABLE public.species (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9][a-z0-9-]{1,80}$'),
  common_name text NOT NULL CHECK (char_length(trim(common_name)) BETWEEN 2 AND 100),
  scientific_name text CHECK (scientific_name IS NULL OR char_length(scientific_name) <= 120),
  family text CHECK (family IS NULL OR char_length(family) <= 80),
  region text NOT NULL CHECK (char_length(trim(region)) BETWEEN 2 AND 100),
  climate_zones text[] NOT NULL DEFAULT '{}',
  avg_co2_kg_low numeric(6,2) NOT NULL DEFAULT 5.0 CHECK (avg_co2_kg_low >= 0),
  avg_co2_kg_high numeric(6,2) NOT NULL DEFAULT 15.0 CHECK (avg_co2_kg_high >= avg_co2_kg_low),
  is_custom boolean NOT NULL DEFAULT false,
  is_verified boolean NOT NULL DEFAULT true,
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_species_common_name ON public.species (common_name);
CREATE INDEX idx_species_custom_owner ON public.species (is_custom, created_by);

-- ----------------------------------------------------------------------------
-- Planting Records
-- ----------------------------------------------------------------------------
CREATE TABLE public.plantings (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  organization_id uuid REFERENCES public.organizations(id) ON DELETE SET NULL,
  species_id uuid REFERENCES public.species(id) ON DELETE SET NULL,
  custom_species_name text CHECK (custom_species_name IS NULL OR char_length(trim(custom_species_name)) <= 120),
  condition public.plant_condition NOT NULL,
  purpose public.plant_use NOT NULL,
  trees_count integer NOT NULL CHECK (trees_count >= 1 AND trees_count <= 100000),
  planting_date date NOT NULL,
  latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
  longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
  location_name text CHECK (location_name IS NULL OR char_length(location_name) <= 160),
  notes text CHECK (notes IS NULL OR char_length(notes) <= 1500),
  is_public boolean NOT NULL DEFAULT false,
  client_mutation_id uuid UNIQUE,
  deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT planting_species_present CHECK (
    species_id IS NOT NULL
    OR (custom_species_name IS NOT NULL AND char_length(trim(custom_species_name)) >= 2)
  )
);

CREATE INDEX idx_plantings_user_active ON public.plantings (user_id, planting_date DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_plantings_org_active ON public.plantings (organization_id, planting_date DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_plantings_coords ON public.plantings (latitude, longitude) WHERE deleted_at IS NULL;
CREATE INDEX idx_plantings_public ON public.plantings (is_public, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_plantings_species ON public.plantings (species_id) WHERE deleted_at IS NULL;

CREATE TRIGGER trg_plantings_updated_at
  BEFORE UPDATE ON public.plantings
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

-- ----------------------------------------------------------------------------
-- Growth Check-ins & Photos
-- ----------------------------------------------------------------------------
CREATE TABLE public.growth_checkins (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  planting_id uuid NOT NULL REFERENCES public.plantings(id) ON DELETE CASCADE,
  user_id uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  checked_at date NOT NULL DEFAULT CURRENT_DATE,
  status public.checkin_status NOT NULL,
  survived_count integer NOT NULL CHECK (survived_count >= 0),
  height_cm numeric(7,2) CHECK (height_cm IS NULL OR height_cm >= 0),
  notes text CHECK (notes IS NULL OR char_length(notes) <= 1000),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_checkins_planting ON public.growth_checkins (planting_id, checked_at DESC);

CREATE TABLE public.planting_photos (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  planting_id uuid NOT NULL REFERENCES public.plantings(id) ON DELETE CASCADE,
  checkin_id uuid REFERENCES public.growth_checkins(id) ON DELETE SET NULL,
  user_id uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  storage_path text NOT NULL UNIQUE,
  mime_type text NOT NULL CHECK (mime_type IN ('image/jpeg', 'image/png', 'image/webp')),
  size_bytes integer NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 5242880),
  caption text CHECK (caption IS NULL OR char_length(caption) <= 200),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_photos_planting ON public.planting_photos (planting_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- Reminders (Watering & Growth Check-ins)
-- ----------------------------------------------------------------------------
CREATE TABLE public.reminders (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  planting_id uuid REFERENCES public.plantings(id) ON DELETE SET NULL,
  type public.reminder_type NOT NULL DEFAULT 'watering',
  title text NOT NULL CHECK (char_length(trim(title)) BETWEEN 2 AND 160),
  notes text CHECK (notes IS NULL OR char_length(notes) <= 500),
  scheduled_for timestamptz NOT NULL,
  recurrence_days integer CHECK (recurrence_days IS NULL OR (recurrence_days BETWEEN 1 AND 365)),
  status public.reminder_status NOT NULL DEFAULT 'pending',
  attempts integer NOT NULL DEFAULT 0,
  locked_at timestamptz,
  sent_at timestamptz,
  last_error text,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_reminders_due ON public.reminders (status, scheduled_for) WHERE status = 'pending';
CREATE INDEX idx_reminders_user ON public.reminders (user_id, scheduled_for);

CREATE TRIGGER trg_reminders_updated_at
  BEFORE UPDATE ON public.reminders
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

-- ----------------------------------------------------------------------------
-- Certificates & Badges
-- ----------------------------------------------------------------------------
CREATE TABLE public.certificates (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  organization_id uuid REFERENCES public.organizations(id) ON DELETE SET NULL,
  recipient_name text NOT NULL CHECK (char_length(trim(recipient_name)) BETWEEN 2 AND 120),
  tree_count_snapshot integer NOT NULL CHECK (tree_count_snapshot >= 1),
  species_count_snapshot integer NOT NULL CHECK (species_count_snapshot >= 1),
  issued_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_certificates_user ON public.certificates (user_id, issued_at DESC);

CREATE TABLE public.badges (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  name text NOT NULL,
  description text NOT NULL,
  threshold integer NOT NULL CHECK (threshold >= 1)
);

CREATE TABLE public.user_badges (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  badge_id uuid NOT NULL REFERENCES public.badges(id) ON DELETE CASCADE,
  awarded_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, badge_id)
);

-- ----------------------------------------------------------------------------
-- Phase 4: Sponsor-a-Tree Marketplace & Nurseries
-- ----------------------------------------------------------------------------
CREATE TABLE public.partner_organizations (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  owner_user_id uuid NOT NULL UNIQUE REFERENCES auth.users(id) ON DELETE CASCADE,
  name text NOT NULL CHECK (char_length(trim(name)) BETWEEN 2 AND 140),
  slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9][a-z0-9-]{2,60}$'),
  country text NOT NULL CHECK (char_length(trim(country)) BETWEEN 2 AND 80),
  description text NOT NULL CHECK (char_length(trim(description)) BETWEEN 10 AND 1500),
  website text,
  status public.partner_status NOT NULL DEFAULT 'pending',
  verified_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE public.sponsor_projects (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  partner_id uuid NOT NULL REFERENCES public.partner_organizations(id) ON DELETE CASCADE,
  title text NOT NULL CHECK (char_length(trim(title)) BETWEEN 3 AND 140),
  slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9][a-z0-9-]{2,80}$'),
  country text NOT NULL,
  region text NOT NULL,
  latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
  longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
  price_per_tree_cents integer NOT NULL CHECK (price_per_tree_cents >= 100),
  currency text NOT NULL DEFAULT 'USD',
  payment_link_url text,
  target_trees integer NOT NULL CHECK (target_trees >= 1),
  funded_trees integer NOT NULL DEFAULT 0 CHECK (funded_trees >= 0),
  planted_trees integer NOT NULL DEFAULT 0 CHECK (planted_trees >= 0),
  species_summary text NOT NULL,
  is_sponsored_listing boolean NOT NULL DEFAULT false,
  affiliate_url text,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_sponsor_projects_active ON public.sponsor_projects (is_active, country);

CREATE TABLE public.sponsorship_orders (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  project_id uuid NOT NULL REFERENCES public.sponsor_projects(id) ON DELETE RESTRICT,
  sponsor_user_id uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  donor_email text NOT NULL,
  donor_name text NOT NULL,
  quantity integer NOT NULL CHECK (quantity >= 1),
  gross_amount_cents integer NOT NULL CHECK (gross_amount_cents >= 100),
  currency text NOT NULL DEFAULT 'USD',
  payment_intent_id text NOT NULL UNIQUE,
  status public.sponsorship_status NOT NULL DEFAULT 'pending',
  proof_photo_path text,
  proof_note text CHECK (proof_note IS NULL OR char_length(proof_note) <= 500),
  planted_latitude double precision,
  planted_longitude double precision,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_sponsorship_orders_project ON public.sponsorship_orders (project_id, status);

CREATE TRIGGER trg_sponsorship_orders_updated_at
  BEFORE UPDATE ON public.sponsorship_orders
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

-- ----------------------------------------------------------------------------
-- Moderation Reports & Audit Logs
-- ----------------------------------------------------------------------------
CREATE TABLE public.content_reports (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reporter_id uuid DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE SET NULL,
  target_type text NOT NULL CHECK (target_type IN ('user_profile', 'photo', 'project')),
  target_id text NOT NULL,
  reason text NOT NULL CHECK (char_length(trim(reason)) BETWEEN 5 AND 500),
  status public.report_status NOT NULL DEFAULT 'open',
  resolved_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_content_reports_status ON public.content_reports (status, created_at DESC);

CREATE TRIGGER trg_content_reports_updated_at
  BEFORE UPDATE ON public.content_reports
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

CREATE TABLE public.audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_id uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  action text NOT NULL,
  target text,
  metadata jsonb DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_logs_created ON public.audit_logs (created_at DESC);

-- ----------------------------------------------------------------------------
-- Automatic Profile + Free Subscription Provisioning on Auth Signup
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  base_username text;
  candidate text;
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

  INSERT INTO public.subscriptions (user_id, plan, status)
  VALUES (NEW.id, 'free', 'active')
  ON CONFLICT (user_id) DO NOTHING;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
  AFTER INSERT ON auth.users
  FOR EACH ROW EXECUTE FUNCTION public.handle_new_user();

-- Automatically add organization creator as 'owner'
CREATE OR REPLACE FUNCTION public.handle_new_organization()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  INSERT INTO public.org_members (organization_id, user_id, role)
  VALUES (NEW.id, NEW.created_by, 'owner')
  ON CONFLICT (organization_id, user_id) DO NOTHING;

  INSERT INTO public.subscriptions (organization_id, plan, status)
  VALUES (NEW.id, 'team', 'active')
  ON CONFLICT (organization_id) DO NOTHING;

  RETURN NEW;
END;
$$;

CREATE TRIGGER trg_organizations_after_insert
  AFTER INSERT ON public.organizations
  FOR EACH ROW EXECUTE FUNCTION public.handle_new_organization();

-- === supabase/migrations/0002_rls_and_limits.sql ===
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

-- === supabase/migrations/0003_reminders_cron.sql ===
-- ============================================================================
-- Treequill Migration 0003: Atomic Reminder Claiming & Scheduled Cron Template
-- ============================================================================

-- Atomically claim due reminders for Pro/Team users (called by send-reminders Edge Function)
CREATE OR REPLACE FUNCTION public.claim_due_reminders(p_limit integer DEFAULT 50)
RETURNS TABLE (
  reminder_id uuid,
  user_id uuid,
  recipient_email text,
  recipient_name text,
  title text,
  notes text,
  reminder_type public.reminder_type,
  scheduled_for timestamptz,
  recurrence_days integer
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
  RETURN QUERY
  WITH due AS (
    SELECT r.id
    FROM public.reminders r
    WHERE r.status = 'pending'
      AND r.scheduled_for <= now()
      AND (r.locked_at IS NULL OR r.locked_at < now() - interval '15 minutes')
      AND public.user_effective_plan(r.user_id) IN ('pro', 'team')
    ORDER BY r.scheduled_for ASC
    LIMIT p_limit
    FOR UPDATE OF r SKIP LOCKED
  ),
  locked AS (
    UPDATE public.reminders r
    SET status = 'processing',
        locked_at = now(),
        attempts = r.attempts + 1
    FROM due
    WHERE r.id = due.id
    RETURNING r.*
  )
  SELECT
    l.id,
    l.user_id,
    u.email::text,
    COALESCE(p.display_name, p.username)::text,
    l.title,
    l.notes,
    l.type,
    l.scheduled_for,
    l.recurrence_days
  FROM locked l
  JOIN auth.users u ON u.id = l.user_id
  JOIN public.profiles p ON p.id = l.user_id
  WHERE u.email IS NOT NULL AND p.is_banned = false;
END;
$$;

-- Restrict direct execution of claim_due_reminders to service_role only
REVOKE ALL ON FUNCTION public.claim_due_reminders(integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.claim_due_reminders(integer) FROM anon, authenticated;
GRANT EXECUTE ON FUNCTION public.claim_due_reminders(integer) TO service_role;

-- ----------------------------------------------------------------------------
-- Optional Scheduled Job Setup (Enable pg_cron + pg_net in Supabase Dashboard)
-- Replace <PROJECT_REF> and <CRON_SECRET> before running in Supabase SQL Editor
-- in Phase 2 when deploying the `send-reminders` Edge Function.
-- ----------------------------------------------------------------------------
-- SELECT cron.schedule(
--   'treequill-hourly-reminders',
--   '0 * * * *',
--   $$
--   SELECT net.http_post(
--     url := 'https://<PROJECT_REF>.supabase.co/functions/v1/send-reminders',
--     headers := jsonb_build_object(
--       'Content-Type', 'application/json',
--       'Authorization', 'Bearer <CRON_SECRET>'
--     ),
--     body := '{}'::jsonb
--   );
--   $$
-- );

-- === supabase/migrations/0004_community_org_admin_rpcs.sql ===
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

-- === supabase/migrations/0005_org_profile_visibility.sql ===
-- Allow organization members to read display names/usernames of teammates in the same org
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

-- === supabase/migrations/0006_protection_incidents_and_replant.sql ===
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
        ORDER BY incidents DESC, trees_affected DESC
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

-- === supabase/migrations/0007_growth_stages_and_community_feed.sql ===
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

-- === supabase/migrations/0008_one_year_free_pro_launch.sql ===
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

-- === supabase/migrations/0009_photo_proof_verification.sql ===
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
        ORDER BY incidents DESC, trees_affected DESC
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

-- === supabase/seed.sql ===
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
  ('cherry-blossom-planting-guide', 'Yoshino Cherry', 'Prunus × yedoensis', 'Rosaceae', 'East Asia & Temperate', ARRAY['Temperate'], 5.0, 13.0, false, true)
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
