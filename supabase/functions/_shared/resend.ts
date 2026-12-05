export async function sendEmailViaResend(input: {
  to: string;
  subject: string;
  html: string;
  text: string;
  replyTo?: string;
}): Promise<void> {
  const apiKey = Deno.env.get('RESEND_API_KEY');
  const from = Deno.env.get('EMAIL_FROM') || 'Treequill <noreply@treequill.com>';
  if (!apiKey) {
    throw new Error('RESEND_API_KEY is not configured in Edge Function secrets.');
  }

  const res = await fetch('https://api.resend.com/emails', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${apiKey}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      from,
      to: [input.to],
      subject: input.subject,
      html: input.html,
      text: input.text,
      ...(input.replyTo ? { reply_to: input.replyTo } : {})
    })
  });

  if (!res.ok) {
    const errText = await res.text();
    throw new Error(`Resend failed (${res.status}): ${errText}`);
  }
}
