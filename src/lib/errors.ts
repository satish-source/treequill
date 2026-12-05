export function toSafeErrorMessage(error: unknown): string {
  const raw =
    typeof error === 'string'
      ? error
      : error && typeof error === 'object' && 'message' in error
        ? String((error as { message: unknown }).message)
        : '';

  if (!raw) return 'Something went wrong. Please try again.';

  if (raw.includes('SUPABASE_NOT_CONFIGURED')) {
    return 'Supabase environment keys are not configured yet. Follow docs/SUPABASE_SETUP.md to connect your project.';
  }
  if (raw.includes('PLAN_LIMIT_EXCEEDED')) {
    const colonIdx = raw.indexOf(':');
    return colonIdx !== -1
      ? raw.slice(colonIdx + 1).trim()
      : 'This action exceeds your current plan limit. Upgrade in Billing to continue.';
  }
  if (raw.includes('OWNERSHIP_IMMUTABLE') || raw.includes('FORBIDDEN')) {
    return 'You do not have permission to make that change.';
  }
  if (raw.includes('NO_PLANTINGS')) {
    return 'Log at least one tree before issuing a certificate.';
  }
  if (raw.includes('Invalid login credentials')) {
    return 'Incorrect email or password.';
  }
  if (raw.includes('Email not confirmed')) {
    return 'Please verify your email address using the link sent to your inbox before signing in.';
  }
  if (raw.includes('User already registered')) {
    return 'An account with this email already exists. Try signing in or resetting your password.';
  }
  if (raw.includes('code verifier') || raw.includes('auth code')) {
    return 'Sign-in link expired or was already used. Please click Sign in to try again.';
  }
  if (raw.includes('provider is not enabled')) {
    return 'This social sign-in provider is not enabled yet in Supabase Authentication Providers.';
  }
  if (raw.toLowerCase().includes('email rate limit') || raw.includes('over_email_send_rate_limit')) {
    return 'Email sending limit reached temporarily. Check your inbox for an earlier link or wait before requesting another email.';
  }
  if (raw.includes('rate limit') || raw.includes('429')) {
    return 'Too many requests. Please wait a minute before trying again.';
  }
  if (raw.includes('row-level security') || raw.includes('42501')) {
    return 'Action blocked by account or plan permissions.';
  }
  if (raw.includes('23505') || raw.includes('duplicate key')) {
    return 'That name or identifier is already taken. Try a different value.';
  }

  return 'Unable to complete the request right now. Please check your input and try again.';
}
