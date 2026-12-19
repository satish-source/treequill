export type PaidPlanTier = 'pro' | 'team';

export function buildStripeCheckoutUrl(
  baseUrl: string | undefined,
  userId: string,
  email: string
): string | null {
  const raw = baseUrl?.trim();
  if (!raw) return null;
  try {
    const url = new URL(raw);
    if (url.protocol !== 'https:' && url.protocol !== 'http:') return null;
    if (userId) url.searchParams.set('client_reference_id', userId);
    if (email) url.searchParams.set('prefilled_email', email);
    return url.toString();
  } catch {
    return null;
  }
}

export function buildRazorpayCheckoutUrl(
  baseUrl: string | undefined,
  userId: string,
  email: string,
  plan: PaidPlanTier
): string | null {
  const raw = baseUrl?.trim();
  if (!raw) return null;
  try {
    const url = new URL(raw);
    if (url.protocol !== 'https:' && url.protocol !== 'http:') return null;
    if (userId) url.searchParams.set('notes[user_id]', userId);
    url.searchParams.set('notes[plan]', plan);
    if (email) url.searchParams.set('prefill[email]', email);
    return url.toString();
  } catch {
    return null;
  }
}
