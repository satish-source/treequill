export function buildCorsHeaders(origin: string | null): Record<string, string> {
  const allowedOrigin = Deno.env.get('PUBLIC_SITE_URL') || '*';
  const resolved = allowedOrigin === '*' || origin === allowedOrigin ? origin || '*' : allowedOrigin;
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
