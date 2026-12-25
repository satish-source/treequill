import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';
import { jsonResponse } from '../_shared/cors.ts';
import { sendEmailViaResend } from '../_shared/resend.ts';

function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;');
}

Deno.serve(async (req) => {
  if (req.method !== 'POST') return jsonResponse({ error: 'Method not allowed' }, 405);

  const cronSecret = Deno.env.get('CRON_SECRET');
  const authHeader = req.headers.get('Authorization');
  if (!cronSecret || authHeader !== `Bearer ${cronSecret}`) {
    return jsonResponse({ error: 'Unauthorized' }, 401);
  }

  const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
  const siteUrl = Deno.env.get('PUBLIC_SITE_URL') || 'https://treequill.pages.dev';
  const adminClient = createClient(supabaseUrl, serviceKey);

  const { data: dueList, error } = await adminClient.rpc('claim_due_reminders', { p_limit: 50 });
  if (error) {
    return jsonResponse({ error: 'Failed to claim due reminders' }, 500);
  }

  let sentCount = 0;
  let failedCount = 0;

  for (const item of dueList || []) {
    try {
      await sendEmailViaResend({
        to: item.recipient_email,
        subject: `Treequill reminder: ${item.title}`,
        text: `Hi ${item.recipient_name},\n\nReminder (${item.reminder_type}): ${item.title}\n${item.notes || ''}\n\nOpen your Treequill dashboard: ${siteUrl}/app/reminders\n`,
        html: `<div style="font-family:sans-serif;max-width:560px;margin:0 auto;color:#1a211c;">
          <p style="font-size:12px;text-transform:uppercase;letter-spacing:1px;color:#2e6f40;font-weight:700;">Treequill Care Reminder</p>
          <h2 style="margin:8px 0;">${escapeHtml(item.title)}</h2>
          <p>Hi ${escapeHtml(item.recipient_name)},</p>
          <p>This is your scheduled <strong>${escapeHtml(item.reminder_type)}</strong> reminder.</p>
          ${item.notes ? `<p style="background:#f2efe8;padding:12px;border-radius:6px;">${escapeHtml(item.notes)}</p>` : ''}
          <p style="margin-top:20px;">
            <a href="${siteUrl}/app/reminders" style="background:#163020;color:#ffffff;padding:10px 18px;border-radius:6px;text-decoration:none;font-weight:600;">Open Treequill</a>
          </p>
        </div>`
      });

      if (item.recurrence_days && item.recurrence_days > 0) {
        const nextDate = new Date(Date.now() + item.recurrence_days * 86400_000).toISOString();
        await adminClient
          .from('reminders')
          .update({ status: 'pending', scheduled_for: nextDate, sent_at: new Date().toISOString(), locked_at: null })
          .eq('id', item.reminder_id);
      } else {
        await adminClient
          .from('reminders')
          .update({ status: 'sent', sent_at: new Date().toISOString(), locked_at: null })
          .eq('id', item.reminder_id);
      }
      sentCount++;
    } catch (err) {
      failedCount++;
      await adminClient
        .from('reminders')
        .update({
          status: 'failed',
          locked_at: null,
          last_error: err instanceof Error ? err.message.slice(0, 240) : 'Send error'
        })
        .eq('id', item.reminder_id);
    }
  }

  return jsonResponse({ ok: true, sentCount, failedCount });
});
