import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { buildCorsHeaders, jsonResponse } from '../_shared/cors.ts';

async function collectBucketPathsRecursive(
  adminClient: ReturnType<typeof createClient>,
  bucket: string,
  prefix: string
): Promise<string[]> {
  const paths: string[] = [];
  const queue: string[] = [prefix];

  while (queue.length > 0) {
    const currentPrefix = queue.shift()!;
    let offset = 0;
    const pageSize = 1000;

    while (true) {
      const { data, error } = await adminClient.storage
        .from(bucket)
        .list(currentPrefix, { limit: pageSize, offset });

      if (error || !data || data.length === 0) break;

      for (const entry of data) {
        if (!entry.name || entry.name === '.emptyFolderPlaceholder') continue;
        const fullPath = `${currentPrefix}/${entry.name}`;
        // Supabase Storage returns id === null for virtual folder entries inside a prefix
        if (entry.id === null) {
          queue.push(fullPath);
        } else {
          paths.push(fullPath);
        }
      }

      if (data.length < pageSize) break;
      offset += pageSize;
    }
  }

  return paths;
}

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

    // Recursively purge user's storage files across ${uid}/${plantingId}/${file} subfolders
    const objectPaths = await collectBucketPathsRecursive(adminClient, 'planting-photos', uid);
    for (let i = 0; i < objectPaths.length; i += 100) {
      const batch = objectPaths.slice(i, i + 100);
      await adminClient.storage.from('planting-photos').remove(batch);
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
