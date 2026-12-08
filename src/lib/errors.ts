export class UserFacingError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'UserFacingError';
  }
}

/**
 * Normalizes backend errors (Supabase Auth, PostgREST, Storage, PostgreSQL triggers)
 * into actionable user-facing messages without leaking internal SQL/schema identifiers.
 */
export function toSafeErrorMessage(error: unknown): string {
  if (error instanceof UserFacingError && error.message.trim()) {
    return error.message;
  }

  const errObj = error && typeof error === 'object' ? (error as Record<string, unknown>) : null;
  const orig =
    errObj && 'originalError' in errObj && errObj.originalError && typeof errObj.originalError === 'object'
      ? (errObj.originalError as Record<string, unknown>)
      : null;
  const msg =
    typeof error === 'string'
      ? error
      : errObj && 'message' in errObj && errObj.message
        ? String(errObj.message)
        : orig && 'message' in orig && orig.message
          ? String(orig.message)
          : '';
  const altError =
    errObj && 'error' in errObj && errObj.error
      ? String(errObj.error)
      : orig && 'statusText' in orig && orig.statusText
        ? String(orig.statusText)
        : '';
  const details = errObj && 'details' in errObj && errObj.details ? String(errObj.details) : '';
  const errName = errObj && 'name' in errObj && errObj.name ? String(errObj.name) : '';
  const code =
    errObj && 'code' in errObj && errObj.code
      ? String(errObj.code)
      : orig && 'code' in orig && orig.code
        ? String(orig.code)
        : '';
  const statusCode =
    errObj && ('statusCode' in errObj || 'status' in errObj)
      ? String(errObj.statusCode ?? errObj.status ?? '')
      : orig && ('statusCode' in orig || 'status' in orig)
        ? String(orig.statusCode ?? orig.status ?? '')
        : '';

  const raw = [msg, altError, details].filter(Boolean).join(' ');
  const combined = [raw, code, statusCode, errName].filter(Boolean).join(' ');
  const lower = combined.toLowerCase();

  if (!combined) return 'Something went wrong. Please try again.';

  if (raw.includes('SUPABASE_NOT_CONFIGURED')) {
    return 'Supabase environment keys are not configured yet. Follow docs/SUPABASE_SETUP.md to connect your project.';
  }
  if (raw.includes('PLAN_LIMIT_EXCEEDED')) {
    const markerIdx = raw.indexOf('PLAN_LIMIT_EXCEEDED');
    const afterMarker = raw.slice(markerIdx);
    const colonIdx = afterMarker.indexOf(':');
    return colonIdx !== -1
      ? afterMarker.slice(colonIdx + 1).trim()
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
  if (lower.includes('email rate limit') || raw.includes('over_email_send_rate_limit')) {
    return 'Email sending limit reached temporarily. Check your inbox for an earlier link or wait before requesting another email.';
  }
  if (raw.includes('rate limit') || raw.includes('429')) {
    return 'Too many requests. Please wait a minute before trying again.';
  }
  if (
    lower.includes('jwt') ||
    lower.includes('authsessionmissing') ||
    lower.includes('invalid refresh token') ||
    lower.includes('not authenticated') ||
    statusCode === '401'
  ) {
    return 'Your sign-in session expired. Please sign out and sign back in, then try again.';
  }
  if (
    code === 'PGRST204' ||
    code === 'PGRST202' ||
    code === '42703' ||
    code === '42883' ||
    code === '42P01' ||
    lower.includes('schema cache') ||
    lower.includes('could not find the') ||
    /column .* does not exist/i.test(raw) ||
    /function .* does not exist/i.test(raw)
  ) {
    return 'Database update required. Run the latest SQL migrations (0006–0009) in your Supabase SQL Editor, then refresh and try again.';
  }
  if (lower.includes('bucket not found')) {
    return 'Photo storage bucket is missing. Run migration 0002_rls_and_limits.sql in Supabase SQL Editor and retry.';
  }
  if (
    lower.includes('exceeded the maximum allowed size') ||
    lower.includes('payload too large') ||
    statusCode === '413'
  ) {
    return 'Photo exceeds the 5 MB upload limit. Choose a smaller image or retake it.';
  }
  if (lower.includes('mime') || (lower.includes('not supported') && lower.includes('type'))) {
    return 'This image format is not supported. Capture a photo with the camera or choose a JPEG, PNG, or WebP image.';
  }
  if (
    lower.includes('row-level security') ||
    code === '42501' ||
    lower.includes('unauthorized') ||
    statusCode === '403'
  ) {
    if (lower.includes('storage') || lower.includes('bucket') || lower.includes('unauthorized') || statusCode === '403') {
      return 'Photo upload or record save was blocked by permissions. Run migration 0009_photo_proof_verification.sql in Supabase SQL Editor and retry.';
    }
    return 'Action blocked by account or plan permissions.';
  }
  if (raw.includes('23505') || code === '23505' || lower.includes('duplicate key')) {
    return 'That name or identifier is already taken. Try a different value.';
  }
  if (code === '23514' || lower.includes('check constraint')) {
    return 'One of the entered values is not allowed by current database rules. Check your inputs or run the latest Supabase migrations.';
  }
  if (code === '22P02' || lower.includes('invalid input syntax')) {
    return 'One of the submitted fields has an invalid format. Check date, species, and coordinates.';
  }
  if (/failed to fetch|networkerror|load failed|network request failed|timed out|err_internet_disconnected/i.test(raw)) {
    return 'Network error while reaching the server. Check your internet connection and try again.';
  }
  if (
    errName === 'NotReadableError' ||
    errName === 'SecurityError' ||
    lower.includes('indexeddb') ||
    lower.includes('idb')
  ) {
    return 'Could not read the selected photo or offline storage in this mobile browser. Try "Take photo with camera" or use a normal browser tab.';
  }

  const safeRef = [code, statusCode].find((token) => /^(PGRST\d+|[0-9]{3}|[0-9A-Z]{5})$/.test(token));
  return safeRef
    ? `Unable to complete the request right now. Please check your input and try again. (Ref: ${safeRef})`
    : 'Unable to complete the request right now. Please check your input and try again.';
}
