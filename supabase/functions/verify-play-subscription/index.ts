import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { buildCorsHeaders, jsonResponse } from '../_shared/cors.ts';

function base64UrlEncode(data: Uint8Array | string): string {
  const bytes = typeof data === 'string' ? new TextEncoder().encode(data) : data;
  let binary = '';
  for (let i = 0; i < bytes.length; i += 1) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const clean = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, '')
    .replace(/-----END PRIVATE KEY-----/g, '')
    .replace(/\s+/g, '');
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getGoogleAccessToken(serviceAccountJson: string): Promise<string> {
  const creds = JSON.parse(serviceAccountJson) as {
    client_email?: string;
    private_key?: string;
    token_uri?: string;
  };
  if (!creds.client_email || !creds.private_key) {
    throw new Error('Invalid GOOGLE_PLAY_SERVICE_ACCOUNT_JSON');
  }

  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: creds.client_email,
      scope: 'https://www.googleapis.com/auth/androidpublisher',
      aud: creds.token_uri || 'https://oauth2.googleapis.com/token',
      iat: now,
      exp: now + 3600
    })
  );
  const signingInput = `${header}.${claim}`;

  const cryptoKey = await crypto.subtle.importKey(
    'pkcs8',
    pemToArrayBuffer(creds.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign(
    'RSASSA-PKCS1-v1_5',
    cryptoKey,
    new TextEncoder().encode(signingInput)
  );
  const assertion = `${signingInput}.${base64UrlEncode(new Uint8Array(sig))}`;

  const tokenResp = await fetch(creds.token_uri || 'https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion
    })
  });
  const tokenJson = (await tokenResp.json()) as { access_token?: string; error_description?: string };
  if (!tokenResp.ok || !tokenJson.access_token) {
    throw new Error(tokenJson.error_description || 'Google OAuth2 token exchange failed');
  }
  return tokenJson.access_token;
}

function mapPlayProductToPlan(productId: string): 'pro' | 'team' {
  return productId.toLowerCase().includes('team') ? 'team' : 'pro';
}

Deno.serve(async (req) => {
  const origin = req.headers.get('origin');
  const corsHeaders = buildCorsHeaders(origin);

  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders });
  }
  if (req.method !== 'POST') {
    return jsonResponse({ error: 'Method not allowed' }, 405, corsHeaders);
  }

  const authHeader = req.headers.get('Authorization') || '';
  const jwt = authHeader.replace(/^Bearer\s+/i, '').trim();
  if (!jwt) {
    return jsonResponse({ error: 'Missing Authorization header' }, 401, corsHeaders);
  }

  const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
  const serviceRoleKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
  const supabase = createClient(supabaseUrl, serviceRoleKey);

  const { data: userData, error: userErr } = await supabase.auth.getUser(jwt);
  if (userErr || !userData?.user) {
    return jsonResponse({ error: 'Invalid user token' }, 401, corsHeaders);
  }

  let body: { purchaseToken?: string; productId?: string; packageName?: string };
  try {
    body = await req.json();
  } catch {
    return jsonResponse({ error: 'Invalid JSON body' }, 400, corsHeaders);
  }

  const purchaseToken = (body.purchaseToken || '').trim();
  const requestedProductId = (body.productId || '').trim();
  const allowedPackage = Deno.env.get('ANDROID_PACKAGE_NAME') || 'dev.treequill.app';
  const packageName = (body.packageName || allowedPackage).trim();

  if (!purchaseToken || !requestedProductId) {
    return jsonResponse({ error: 'purchaseToken and productId are required' }, 400, corsHeaders);
  }
  if (packageName !== allowedPackage) {
    return jsonResponse({ error: 'Unexpected Android package name' }, 400, corsHeaders);
  }

  const saJson = Deno.env.get('GOOGLE_PLAY_SERVICE_ACCOUNT_JSON');
  if (!saJson) {
    return jsonResponse(
      { error: 'GOOGLE_PLAY_SERVICE_ACCOUNT_JSON secret not configured on Supabase Edge Functions yet.' },
      503,
      corsHeaders
    );
  }

  try {
    const accessToken = await getGoogleAccessToken(saJson);
    const playUrl =
      `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(packageName)}` +
      `/purchases/subscriptionsv2/tokens/${encodeURIComponent(purchaseToken)}`;

    const playResp = await fetch(playUrl, {
      headers: { Authorization: `Bearer ${accessToken}` }
    });
    const playData = (await playResp.json()) as {
      subscriptionState?: string;
      externalAccountIdentifiers?: {
        obfuscatedExternalAccountId?: string;
        obfuscatedExternalProfileId?: string;
      };
      lineItems?: Array<{
        productId?: string;
        expiryTime?: string;
        autoRenewingPlan?: { autoRenewEnabled?: boolean };
      }>;
      error?: { message?: string };
    };

    if (!playResp.ok) {
      return jsonResponse(
        { error: playData.error?.message || 'Google Play purchase verification rejected' },
        400,
        corsHeaders
      );
    }

    const boundAccountId = playData.externalAccountIdentifiers?.obfuscatedExternalAccountId?.trim();
    if (boundAccountId && boundAccountId !== userData.user.id) {
      return jsonResponse(
        { error: 'This Google Play subscription is bound to a different Treequill account.' },
        403,
        corsHeaders
      );
    }

    const { data: existingTokenOwner } = await supabase
      .from('subscriptions')
      .select('user_id')
      .eq('provider', 'google_play')
      .eq('external_sub_id', purchaseToken)
      .neq('user_id', userData.user.id)
      .maybeSingle();

    if (existingTokenOwner?.user_id) {
      return jsonResponse(
        { error: 'This Google Play purchase is already linked to another Treequill account.' },
        409,
        corsHeaders
      );
    }

    const lineItem = playData.lineItems?.[0];
    const verifiedProductId = lineItem?.productId || requestedProductId;
    const expiryTime = lineItem?.expiryTime || new Date(Date.now() + 31 * 86400_000).toISOString();
    const autoRenewEnabled = lineItem?.autoRenewingPlan?.autoRenewEnabled ?? false;

    const rawState = playData.subscriptionState || '';
    const isActiveOrCanceledInPeriod =
      rawState === 'SUBSCRIPTION_STATE_ACTIVE' ||
      rawState === 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD' ||
      (rawState === 'SUBSCRIPTION_STATE_CANCELED' && new Date(expiryTime).getTime() > Date.now());

    const mappedStatus = isActiveOrCanceledInPeriod
      ? 'active'
      : rawState === 'SUBSCRIPTION_STATE_ON_HOLD' || rawState === 'SUBSCRIPTION_STATE_PAUSED'
        ? 'past_due'
        : 'canceled';

    const plan = mappedStatus === 'canceled' ? 'free' : mapPlayProductToPlan(verifiedProductId);

    const { error: upsertErr } = await supabase.from('subscriptions').upsert(
      {
        user_id: userData.user.id,
        provider: 'google_play',
        plan,
        status: mappedStatus,
        external_sub_id: purchaseToken,
        price_id: verifiedProductId,
        current_period_end: expiryTime,
        cancel_at_period_end: !autoRenewEnabled
      },
      { onConflict: 'user_id' }
    );
    if (upsertErr) throw upsertErr;

    await supabase.from('webhook_events').upsert(
      {
        provider: 'google_play',
        event_id: `play:${purchaseToken.slice(0, 64)}:${rawState}`,
        event_type: rawState || 'VERIFIED'
      },
      { onConflict: 'event_id' }
    );

    return jsonResponse(
      {
        ok: true,
        plan,
        status: mappedStatus,
        productId: verifiedProductId,
        currentPeriodEnd: expiryTime
      },
      200,
      corsHeaders
    );
  } catch (err) {
    return jsonResponse(
      { error: err instanceof Error ? err.message : 'Unable to verify Play purchase' },
      500,
      corsHeaders
    );
  }
});
