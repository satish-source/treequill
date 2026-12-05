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
