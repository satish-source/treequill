-- ============================================================================
-- Treequill Migration 0010: Google Play Billing Provider Support
-- Adds 'google_play' to public.billing_provider so verified Play Store
-- subscriptions sync into public.subscriptions alongside Stripe & Razorpay.
-- ============================================================================

ALTER TYPE public.billing_provider ADD VALUE IF NOT EXISTS 'google_play';
