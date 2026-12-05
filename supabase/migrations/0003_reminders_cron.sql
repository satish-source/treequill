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
