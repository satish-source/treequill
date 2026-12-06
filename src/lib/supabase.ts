import { createClient, type SupabaseClient } from '@supabase/supabase-js';

export type PlanTier = 'free' | 'pro' | 'team';
export type SubscriptionStatus = 'trialing' | 'active' | 'past_due' | 'canceled' | 'incomplete';
export type PlantCondition = 'seed' | 'seedling' | 'sapling' | 'young_tree' | 'mature_tree' | 'old_growth';
export type PlantUse =
  | 'shade_cooling'
  | 'fruit_production'
  | 'wood_timber'
  | 'medicinal'
  | 'ornamental'
  | 'soil_conservation'
  | 'wildlife_habitat'
  | 'estimated_carbon'
  | 'other';
export type CheckInStatus = 'thriving' | 'healthy' | 'stressed' | 'damaged' | 'dead';
export type ProtectionType =
  | 'none'
  | 'wire_cage'
  | 'bamboo_guard'
  | 'wooden_stake'
  | 'tree_shelter'
  | 'fenced_plot'
  | 'thorny_brush'
  | 'other';
export type SiteStatus = 'active' | 'lost_archived' | 'replanted';
export type LossCause =
  | 'animal_grazing'
  | 'mowed_cleared'
  | 'vandalism'
  | 'construction'
  | 'drought_heat'
  | 'flood_storm'
  | 'pest_disease'
  | 'uprooted_stolen'
  | 'other';
export type ReminderType = 'watering' | 'checkin' | 'pruning' | 'custom';
export type ReminderStatus = 'pending' | 'processing' | 'sent' | 'failed' | 'canceled';
export type OrgRole = 'owner' | 'admin' | 'member';

export interface ProfileRow {
  id: string;
  username: string;
  display_name: string | null;
  role: 'user' | 'admin';
  bio: string | null;
  location: string | null;
  is_profile_public: boolean;
  streak_weeks: number;
  last_planted_at: string | null;
  is_banned: boolean;
  created_at: string;
}

export interface SubscriptionRow {
  id: string;
  user_id: string | null;
  organization_id: string | null;
  provider: 'stripe' | 'razorpay';
  plan: PlanTier;
  status: SubscriptionStatus;
  trial_ends_at: string | null;
  current_period_end: string | null;
  cancel_at_period_end: boolean;
}

export interface SpeciesRow {
  id: string;
  slug: string;
  common_name: string;
  scientific_name: string | null;
  region: string;
  climate_zones: string[];
  avg_co2_kg_low: number;
  avg_co2_kg_high: number;
  is_custom: boolean;
  created_by: string | null;
}

export interface PlantingPhotoRow {
  id: string;
  planting_id: string;
  checkin_id: string | null;
  user_id: string;
  storage_path: string;
  mime_type: string;
  size_bytes: number;
  caption: string | null;
  created_at: string;
}

export interface PlantingRecordRow {
  id: string;
  user_id: string;
  organization_id: string | null;
  species_id: string | null;
  custom_species_name: string | null;
  condition: PlantCondition;
  purpose: PlantUse;
  trees_count: number;
  planting_date: string;
  latitude: number;
  longitude: number;
  location_name: string | null;
  notes: string | null;
  is_public: boolean;
  protection_type?: ProtectionType;
  site_status?: SiteStatus;
  replanted_from_id?: string | null;
  client_mutation_id: string | null;
  deleted_at: string | null;
  created_at: string;
  updated_at: string;
  species?: SpeciesRow | null;
  planting_photos?: PlantingPhotoRow[];
}

export interface GrowthCheckInRow {
  id: string;
  planting_id: string;
  user_id: string;
  checked_at: string;
  status: CheckInStatus;
  growth_stage?: PlantCondition | null;
  survived_count: number;
  height_cm: number | null;
  loss_cause?: LossCause | null;
  notes: string | null;
  created_at: string;
}

export interface ReminderRow {
  id: string;
  user_id: string;
  planting_id: string | null;
  type: ReminderType;
  title: string;
  notes: string | null;
  scheduled_for: string;
  recurrence_days: number | null;
  status: ReminderStatus;
  sent_at: string | null;
  created_at: string;
}

export function getEffectivePlan(
  subscription: SubscriptionRow | null | undefined,
  nowMs = Date.now()
): PlanTier {
  if (!subscription) return 'free';
  if (subscription.status !== 'active' && subscription.status !== 'trialing') return 'free';
  if (subscription.current_period_end) {
    const endMs = new Date(subscription.current_period_end).getTime();
    if (!Number.isFinite(endMs) || endMs <= nowMs) return 'free';
  }
  return subscription.plan;
}

const supabaseUrl =
  (typeof import.meta !== 'undefined' && import.meta.env?.PUBLIC_SUPABASE_URL) || '';
const supabaseAnonKey =
  (typeof import.meta !== 'undefined' && import.meta.env?.PUBLIC_SUPABASE_ANON_KEY) || '';

export function isSupabaseConfigured(): boolean {
  return Boolean(
    supabaseUrl &&
      supabaseAnonKey &&
      !supabaseUrl.includes('your-project-ref') &&
      !supabaseAnonKey.includes('replace-with')
  );
}

let cachedClient: SupabaseClient | null = null;

export function getSupabaseClient(): SupabaseClient {
  if (!cachedClient) {
    if (!supabaseUrl || !supabaseAnonKey) {
      throw new Error('SUPABASE_NOT_CONFIGURED');
    }
    cachedClient = createClient(supabaseUrl, supabaseAnonKey, {
      auth: {
        persistSession: true,
        autoRefreshToken: true,
        detectSessionInUrl: true,
        flowType: 'pkce'
      }
    });
  }
  return cachedClient;
}
