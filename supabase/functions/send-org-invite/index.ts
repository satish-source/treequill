import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { buildCorsHeaders, jsonResponse } from '../_shared/cors.ts';
import { sendEmailViaResend } from '../_shared/resend.ts';

async function sha256Hex(raw: string): Promise<string> {
  const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(raw));
  return Array.from(new Uint8Array(bytes))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

Deno.serve(async (req) => {
  const cors = buildCorsHeaders(req.headers.get('origin'));
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors });
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405, cors);

  try {
    const authHeader = req.headers.get('Authorization');
    if (!authHeader) return jsonResponse({ error: 'Unauthorized' }, 401, cors);

    const { organizationId, email, role } = await req.json();
    const cleanEmail = String(email || '').trim().toLowerCase();
    const targetRole = role === 'admin' ? 'admin' : 'member';
    if (!organizationId || !cleanEmail.includes('@')) {
      return jsonResponse({ error: 'Valid organization and email required.' }, 400, cors);
    }

    const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
    const anonKey = Deno.env.get('SUPABASE_ANON_KEY')!;
    const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
    const siteUrl = Deno.env.get('PUBLIC_SITE_URL') || 'https://treequill.pages.dev';

    const userClient = createClient(supabaseUrl, anonKey, {
      global: { headers: { Authorization: authHeader } }
    });
    const { data: userData } = await userClient.auth.getUser();
    if (!userData.user) return jsonResponse({ error: 'Unauthorized' }, 401, cors);

    const rawToken = crypto.randomUUID() + crypto.randomUUID().replaceAll('-', '');
    const tokenHash = await sha256Hex(rawToken);
    const expiresAt = new Date(Date.now() + 7 * 86400_000).toISOString();

    // Insert under caller's RLS so org owner/admin + seat_limit trigger enforce permissions!
    const { error: insertErr } = await userClient.from('org_invites').insert({
      organization_id: organizationId,
      email: cleanEmail,
      role: targetRole,
      token_hash: tokenHash,
      invited_by: userData.user.id,
      expires_at: expiresAt
    });

    if (insertErr) {
      return jsonResponse({ error: insertErr.message }, 403, cors);
    }

    const adminClient = createClient(supabaseUrl, serviceKey);
    const { data: org } = await adminClient
      .from('organizations')
      .select('name')
      .eq('id', organizationId)
      .single();

    const orgName = org?.name || 'a Treequill organization';
    const safeOrgName = orgName.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
    const joinUrl = `${siteUrl}/app/org?invite=${encodeURIComponent(rawToken)}`;
    await sendEmailViaResend({
      to: cleanEmail,
      subject: `You were invited to ${orgName}`,
      text: `Join ${orgName} on Treequill: ${joinUrl}\n\nThis invitation expires in 7 days.`,
      html: `<div style="font-family:sans-serif;max-width:560px;margin:0 auto;color:#1a211c;">
        <h2>Join ${safeOrgName}</h2>
        <p>You have been invited as a <strong>${targetRole}</strong> to collaborate on tree planting drives and impact reports.</p>
        <p style="margin:24px 0;">
          <a href="${joinUrl}" style="background:#163020;color:#ffffff;padding:12px 20px;border-radius:6px;text-decoration:none;font-weight:600;">Accept Invitation</a>
        </p>
        <p style="font-size:12px;color:#4b584f;">Sign in with ${cleanEmail} to accept. Link expires in 7 days.</p>
      </div>`
    });

    return jsonResponse({ ok: true }, 200, cors);
  } catch {
    return jsonResponse({ error: 'Unable to send invite right now.' }, 500, cors);
  }
});
