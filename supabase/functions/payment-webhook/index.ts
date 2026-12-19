import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { jsonResponse } from '../_shared/cors.ts';

function constantTimeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(message));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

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

  const computedHex = await hmacSha256Hex(secret, `${timestamp}.${payload}`);
  return constantTimeEqual(computedHex, v1);
}

async function verifyRazorpaySignature(payload: string, sigHeader: string, secret: string): Promise<boolean> {
  const computedHex = await hmacSha256Hex(secret, payload);
  return constantTimeEqual(computedHex, sigHeader.trim().toLowerCase());
}

function resolveStripePlan(obj: Record<string, unknown>): { plan: 'pro' | 'team' | 'free'; priceId: string | null } {
  const metadata = (obj.metadata || {}) as Record<string, string>;
  const itemsData = ((obj.items as Record<string, unknown> | undefined)?.data as Array<Record<string, unknown>> | undefined) || [];
  const firstPriceId = String((itemsData[0]?.price as Record<string, unknown> | undefined)?.id || obj.price_id || metadata.price_id || '');
  const priceId = firstPriceId || null;

  if (metadata.plan === 'team') return { plan: 'team', priceId };
  if (metadata.plan === 'pro') return { plan: 'pro', priceId };

  const teamPriceMonthly = Deno.env.get('STRIPE_PRICE_TEAM_MONTHLY');
  const teamPriceYearly = Deno.env.get('STRIPE_PRICE_TEAM_YEARLY');
  if (priceId && (priceId === teamPriceMonthly || priceId === teamPriceYearly)) {
    return { plan: 'team', priceId };
  }
  return { plan: 'pro', priceId };
}

function resolveRazorpayPlan(entity: Record<string, unknown>): { plan: 'pro' | 'team'; planId: string | null } {
  const notes = (entity.notes || {}) as Record<string, unknown>;
  const rawPlan = String(notes.plan || '').toLowerCase();
  const planId = entity.plan_id ? String(entity.plan_id) : null;

  if (rawPlan === 'team') return { plan: 'team', planId };
  if (rawPlan === 'pro') return { plan: 'pro', planId };

  const rzpTeamMonthly = Deno.env.get('RAZORPAY_PLAN_TEAM_MONTHLY');
  const rzpTeamYearly = Deno.env.get('RAZORPAY_PLAN_TEAM_YEARLY');
  if (planId && (planId === rzpTeamMonthly || planId === rzpTeamYearly)) {
    return { plan: 'team', planId };
  }
  return { plan: 'pro', planId };
}

Deno.serve(async (req) => {
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405);

  const rawBody = await req.text();
  const stripeSig = req.headers.get('stripe-signature');
  const razorpaySig = req.headers.get('x-razorpay-signature');

  const supabase = createClient(
    Deno.env.get('SUPABASE_URL')!,
    Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!
  );

  // ---------------------------------------------------------------------------
  // Branch 1: Razorpay Webhook (India UPI / Cards / Subscriptions)
  // ---------------------------------------------------------------------------
  if (razorpaySig) {
    const rzpSecret = Deno.env.get('RAZORPAY_WEBHOOK_SECRET');
    if (!rzpSecret || !(await verifyRazorpaySignature(rawBody, razorpaySig, rzpSecret))) {
      return jsonResponse({ error: 'Invalid Razorpay signature' }, 400);
    }

    const payload = JSON.parse(rawBody) as Record<string, unknown>;
    const eventType = String(payload.event || 'unknown');
    const subEntity = (((payload.payload as Record<string, unknown> | undefined)?.subscription as Record<string, unknown> | undefined)?.entity || {}) as Record<string, unknown>;
    const payEntity = (((payload.payload as Record<string, unknown> | undefined)?.payment as Record<string, unknown> | undefined)?.entity || {}) as Record<string, unknown>;

    const entityId = String(subEntity.id || payEntity.id || payload.created_at || Date.now());
    const eventId = req.headers.get('x-razorpay-event-id') || `${eventType}:${entityId}`;

    const { error: dupErr } = await supabase.from('webhook_events').insert({
      provider: 'razorpay',
      event_id: eventId,
      event_type: eventType
    });
    if (dupErr) {
      return jsonResponse({ ok: true, deduplicated: true });
    }

    const activeEntity = Object.keys(subEntity).length > 0 ? subEntity : payEntity;
    const notes = (activeEntity.notes || {}) as Record<string, unknown>;
    const userId = String(notes.user_id || notes.client_reference_id || notes.supabase_user_id || '').trim();
    const externalSubId = subEntity.id ? String(subEntity.id) : (payEntity.id ? String(payEntity.id) : null);

    const activeEvents = new Set([
      'subscription.authenticated',
      'subscription.activated',
      'subscription.charged',
      'payment.captured'
    ]);
    const pastDueEvents = new Set(['subscription.halted', 'subscription.paused', 'payment.failed']);
    const cancelEvents = new Set(['subscription.cancelled', 'subscription.completed', 'subscription.expired']);

    if (activeEvents.has(eventType)) {
      const { plan, planId } = resolveRazorpayPlan(activeEntity);
      const currentEndSec = Number(subEntity.current_end || subEntity.charge_at || 0);
      const periodEnd = currentEndSec > 0
        ? new Date(currentEndSec * 1000).toISOString()
        : new Date(Date.now() + 31 * 86400_000).toISOString();

      if (userId) {
        await supabase.from('subscriptions').upsert(
          {
            user_id: userId,
            provider: 'razorpay',
            plan,
            status: 'active',
            customer_id: activeEntity.customer_id ? String(activeEntity.customer_id) : null,
            external_sub_id: externalSubId,
            price_id: planId,
            current_period_end: periodEnd,
            cancel_at_period_end: false
          },
          { onConflict: 'user_id' }
        );
      } else if (externalSubId) {
        await supabase
          .from('subscriptions')
          .update({
            plan,
            status: 'active',
            current_period_end: periodEnd,
            cancel_at_period_end: false
          })
          .eq('external_sub_id', externalSubId);
      }
    } else if (pastDueEvents.has(eventType) && externalSubId) {
      await supabase
        .from('subscriptions')
        .update({ status: 'past_due' })
        .eq('external_sub_id', externalSubId);
    } else if (cancelEvents.has(eventType) && externalSubId) {
      await supabase
        .from('subscriptions')
        .update({
          plan: 'free',
          status: 'canceled',
          cancel_at_period_end: true
        })
        .eq('external_sub_id', externalSubId);
    }

    return jsonResponse({ ok: true, provider: 'razorpay' });
  }

  // ---------------------------------------------------------------------------
  // Branch 2: Stripe Webhook (Global Cards / Subscriptions / Portal)
  // ---------------------------------------------------------------------------
  const stripeSecret = Deno.env.get('STRIPE_WEBHOOK_SECRET');
  if (!stripeSecret || !stripeSig || !(await verifyStripeSignature(rawBody, stripeSig, stripeSecret))) {
    return jsonResponse({ error: 'Invalid signature' }, 400);
  }

  const event = JSON.parse(rawBody);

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
      const { plan, priceId } = resolveStripePlan(dataObj);
      const metadata = (dataObj.metadata || {}) as Record<string, string>;
      const intervalDays = metadata.interval === 'year' ? 366 : 31;
      await supabase.from('subscriptions').upsert(
        {
          user_id: clientRef,
          provider: 'stripe',
          plan,
          status: 'active',
          customer_id: String(dataObj.customer || ''),
          external_sub_id: dataObj.subscription ? String(dataObj.subscription) : null,
          price_id: priceId,
          current_period_end: new Date(Date.now() + intervalDays * 86400_000).toISOString(),
          cancel_at_period_end: false
        },
        { onConflict: 'user_id' }
      );
    }
  } else if (
    event.type === 'customer.subscription.created' ||
    event.type === 'customer.subscription.updated' ||
    event.type === 'customer.subscription.deleted'
  ) {
    const externalSubId = String(dataObj.id || '');
    const statusMap: Record<string, string> = {
      trialing: 'trialing',
      active: 'active',
      past_due: 'past_due',
      canceled: 'canceled',
      unpaid: 'past_due'
    };
    const mappedStatus = statusMap[String(dataObj.status || 'canceled')] || 'canceled';
    const resolved = resolveStripePlan(dataObj);
    const plan = mappedStatus === 'canceled' ? 'free' : resolved.plan;
    const periodEnd = dataObj.current_period_end
      ? new Date(Number(dataObj.current_period_end) * 1000).toISOString()
      : null;

    if (externalSubId) {
      await supabase
        .from('subscriptions')
        .update({
          plan,
          status: mappedStatus,
          price_id: resolved.priceId,
          current_period_end: periodEnd,
          cancel_at_period_end: Boolean(dataObj.cancel_at_period_end)
        })
        .eq('external_sub_id', externalSubId);
    }
  }

  return jsonResponse({ ok: true, provider: 'stripe' });
});
