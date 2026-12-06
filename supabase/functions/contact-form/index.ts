import { buildCorsHeaders, jsonResponse } from '../_shared/cors.ts';
import { sendEmailViaResend } from '../_shared/resend.ts';

function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

Deno.serve(async (req) => {
  const cors = buildCorsHeaders(req.headers.get('origin'));
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors });
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405, cors);

  try {
    const body = await req.json();
    // Honeypot spam trap
    if (typeof body.website === 'string' && body.website.trim().length > 0) {
      return jsonResponse({ ok: true }, 200, cors);
    }

    const name = String(body.name || '').trim();
    const email = String(body.email || '').trim();
    const topic = String(body.topic || 'General question').trim();
    const message = String(body.message || '').trim();

    if (name.length < 2 || !email.includes('@') || message.length < 10) {
      return jsonResponse({ error: 'Please complete all required fields.' }, 400, cors);
    }

    const supportEmail = Deno.env.get('SUPPORT_EMAIL') || 'kavachavyuha@gmail.com';
    await sendEmailViaResend({
      to: supportEmail,
      replyTo: email,
      subject: `[Treequill Contact] ${topic} from ${name}`,
      text: `Name: ${name}\nEmail: ${email}\nTopic: ${topic}\n\n${message}`,
      html: `<p><strong>Name:</strong> ${escapeHtml(name)}</p>
             <p><strong>Email:</strong> ${escapeHtml(email)}</p>
             <p><strong>Topic:</strong> ${escapeHtml(topic)}</p>
             <hr />
             <p style="white-space:pre-wrap">${escapeHtml(message)}</p>`
    });

    return jsonResponse({ ok: true }, 200, cors);
  } catch {
    return jsonResponse({ error: 'Could not deliver message. Please email support directly.' }, 500, cors);
  }
});
