import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { jsonResponse } from '../_shared/cors.ts';

async function verifyStripeSignature(payload: string, sigHeader: string, secret: string): Promise<boolean> {
  const parts = sigHeader.split(',').reduce<Record<string, string>>((acc, part) => {
    const [k, v] = part.split('=');
    if (k && v) acc[k] = v;
    return acc;
  }, {});

  const timestamp = parts.t;
  const v1 = parts.v1;
  if (!timestamp || !v1) return false;

  // Reject replay timestamps older than 5 minutes
  const ageSeconds = Math.abs(Math.floor(Date.now() / 1000) - Number(timestamp));
  if (!Number.isFinite(ageSeconds) || ageSeconds > 300) return false;

  const signedPayload = `${timestamp}.${payload}`;
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(signedPayload));
  const computedHex = Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');

  if (computedHex.length !== v1.length) return false;
  let diff = 0;
  for (let i = 0; i < computedHex.length; i++) {
    diff |= computedHex.charCodeAt(i) ^ v1.charCodeAt(i);
  }
  return diff === 0;
}

function resolvePlanFromMetadataOrPrice(obj: Record<string, unknown>): 'pro' | 'team' | 'free' {
  const metadata = (obj.metadata || {}) as Record<string, string>;
  if (metadata.plan === 'team') return 'team';
  if (metadata.plan === 'pro') return 'pro';

  const teamPriceMonthly = Deno.env.get('STRIPE_PRICE_TEAM_MONTHLY');
  const teamPriceYearly = Deno.env.get('STRIPE_PRICE_TEAM_YEARLY');
  const priceId = String(obj.price_id || metadata.price_id || '');
  if (priceId && (priceId === teamPriceMonthly || priceId === teamPriceYearly)) return 'team';
  return 'pro';
}

Deno.serve(async (req) => {
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405);

  const stripeSecret = Deno.env.get('STRIPE_WEBHOOK_SECRET');
  const stripeSig = req.headers.get('stripe-signature');
  const rawBody = await req.text();

  if (!stripeSecret || !stripeSig || !(await verifyStripeSignature(rawBody, stripeSig, stripeSecret))) {
    return jsonResponse({ error: 'Invalid signature' }, 400);
  }

  const event = JSON.parse(rawBody);
  const supabase = createClient(Deno.env.get('SUPABASE_URL')!, Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!);

  // Idempotency guard
  const { error: dupErr } = await supabase.from('webhook_events').insert({
    provider: 'stripe',
    event_id: event.id,
    event_type: event.type
  });
  if (dupErr) {
    return jsonResponse({ ok: true, deduplicated: true });
  }

  const dataObj = (event.data?.object || {}) as Record<string, unknown>;

  if (event.type === 'checkout.session.completed') {
    const clientRef = String(dataObj.client_reference_id || '');

    // Phase 4 sponsorship checkout format: "sponsor:<project_id>:<user_id_or_guest>"
    if (clientRef.startsWith('sponsor:')) {
      const [, projectId, sponsorUserId] = clientRef.split(':');
      if (projectId) {
        const qty = Number(((dataObj.metadata as Record<string, string>) || {}).quantity || 1);
        await supabase.from('sponsorship_orders').insert({
          project_id: projectId,
          sponsor_user_id: sponsorUserId && sponsorUserId !== 'guest' ? sponsorUserId : null,
          donor_email: String((dataObj.customer_details as Record<string, string>)?.email || ''),
          donor_name: String((dataObj.customer_details as Record<string, string>)?.name || 'Supporter'),
          quantity: qty,
          gross_amount_cents: Number(dataObj.amount_total || 500),
          currency: String(dataObj.currency || 'usd').toUpperCase(),
          payment_intent_id: String(dataObj.payment_intent || dataObj.id),
          status: 'paid'
        });
      }
      return jsonResponse({ ok: true });
    }

    if (clientRef) {
      const plan = resolvePlanFromMetadataOrPrice(dataObj);
      await supabase
        .from('subscriptions')
        .upsert(
          {
            user_id: clientRef,
            provider: 'stripe',
            plan,
            status: 'active',
            customer_id: String(dataObj.customer || ''),
            external_sub_id: dataObj.subscription ? String(dataObj.subscription) : null,
            current_period_end: new Date(Date.now() + 31 * 86400_000).toISOString()
          },
          { onConflict: 'user_id' }
        );
    }
  } else if (event.type === 'customer.subscription.updated' || event.type === 'customer.subscription.deleted') {
    const externalSubId = String(dataObj.id || '');
    const statusMap: Record<string, string> = {
      trialing: 'trialing',
      active: 'active',
      past_due: 'past_due',
      canceled: 'canceled',
      unpaid: 'past_due'
    };
    const mappedStatus = statusMap[String(dataObj.status || 'canceled')] || 'canceled';
    const plan = mappedStatus === 'canceled' ? 'free' : resolvePlanFromMetadataOrPrice(dataObj);
    const periodEnd = dataObj.current_period_end
      ? new Date(Number(dataObj.current_period_end) * 1000).toISOString()
      : null;

    if (externalSubId) {
      await supabase
        .from('subscriptions')
        .update({
          plan,
          status: mappedStatus,
          current_period_end: periodEnd,
          cancel_at_period_end: Boolean(dataObj.cancel_at_period_end)
        })
        .eq('external_sub_id', externalSubId);
    }
  }

  return jsonResponse({ ok: true });
});
