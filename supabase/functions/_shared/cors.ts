export function buildCorsHeaders(origin: string | null): Record<string, string> {
  const configured = Deno.env.get('PUBLIC_SITE_URL') || 'https://treequill.pages.dev';
  const allowed = new Set([configured.replace(/\/+$/, ''), 'http://localhost:4321', 'http://127.0.0.1:4321']);
  const resolved = origin && allowed.has(origin) ? origin : configured;
  return {
    'Access-Control-Allow-Origin': resolved,
    'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
    'Access-Control-Allow-Methods': 'POST, OPTIONS'
  };
}

export function jsonResponse(body: unknown, status = 200, corsHeaders: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...corsHeaders }
  });
}
