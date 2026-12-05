import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { buildCorsHeaders, jsonResponse } from '../_shared/cors.ts';

Deno.serve(async (req) => {
  const cors = buildCorsHeaders(req.headers.get('origin'));
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors });
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405, cors);

  try {
    const authHeader = req.headers.get('Authorization');
    if (!authHeader) return jsonResponse({ error: 'Unauthorized' }, 401, cors);

    const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
    const anonKey = Deno.env.get('SUPABASE_ANON_KEY')!;
    const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;

    const userClient = createClient(supabaseUrl, anonKey, {
      global: { headers: { Authorization: authHeader } }
    });
    const { data: userData, error: userErr } = await userClient.auth.getUser();
    if (userErr || !userData.user) {
      return jsonResponse({ error: 'Unauthorized' }, 401, cors);
    }

    const uid = userData.user.id;
    const adminClient = createClient(supabaseUrl, serviceKey);

    // Purge user's storage files before deleting auth user
    const { data: files } = await adminClient.storage.from('planting-photos').list(uid, { limit: 1000 });
    if (files && files.length > 0) {
      const paths = files.map((f) => `${uid}/${f.name}`);
      await adminClient.storage.from('planting-photos').remove(paths);
    }

    const { error: deleteErr } = await adminClient.auth.admin.deleteUser(uid);
    if (deleteErr) {
      return jsonResponse({ error: 'Unable to delete account right now' }, 500, cors);
    }

    return jsonResponse({ ok: true }, 200, cors);
  } catch {
    return jsonResponse({ error: 'Unexpected error' }, 500, cors);
  }
});
