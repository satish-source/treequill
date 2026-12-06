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
