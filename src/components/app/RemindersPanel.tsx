import { useEffect, useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, type PlanTier, type ReminderRow } from '@/lib/supabase';
import { reminderSchema } from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';

export function RemindersPanel({ userId, plan }: { userId: string; plan: PlanTier }) {
  const [reminders, setReminders] = useState<ReminderRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [title, setTitle] = useState('');
  const [type, setType] = useState<'watering' | 'checkin' | 'pruning' | 'custom'>('watering');
  const [scheduledFor, setScheduledFor] = useState('');
  const [recurrenceDays, setRecurrenceDays] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function loadReminders() {
    setLoading(true);
    const { data, error: loadErr } = await getSupabaseClient()
      .from('reminders')
      .select('*')
      .eq('user_id', userId)
      .order('scheduled_for', { ascending: true })
      .limit(50);
    if (loadErr) setError(toSafeErrorMessage(loadErr));
    else setReminders((data || []) as ReminderRow[]);
    setLoading(false);
  }

  useEffect(() => {
    loadReminders();
  }, [userId]);

  async function handleAdd(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const parsed = reminderSchema.safeParse({
      title,
      type,
      scheduledFor,
      recurrenceDays: recurrenceDays || null,
      notes: notes || null
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check reminder fields.');
      return;
    }

    setSaving(true);
    const { error: insErr } = await getSupabaseClient().from('reminders').insert({
      title: parsed.data.title,
      type: parsed.data.type,
      scheduled_for: new Date(parsed.data.scheduledFor).toISOString(),
      recurrence_days: typeof parsed.data.recurrenceDays === 'number' ? parsed.data.recurrenceDays : null,
      notes: parsed.data.notes ?? null
    });
    setSaving(false);

    if (insErr) {
      setError(toSafeErrorMessage(insErr));
      return;
    }
    setTitle('');
    setNotes('');
    setRecurrenceDays('');
    await loadReminders();
  }

  async function handleDelete(id: string) {
    const { error: delErr } = await getSupabaseClient().from('reminders').delete().eq('id', id);
    if (delErr) setError(toSafeErrorMessage(delErr));
    else await loadReminders();
  }

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <div className="flex flex-wrap items-center justify-between gap-2 mb-4">
          <h2 className="font-serif-display text-xl font-bold">Care & watering reminders</h2>
          <span className="text-xs text-[var(--text-secondary)]">
            {plan === 'free'
              ? 'Free plan: up to 3 in-app reminders (no email alerts)'
              : 'Email notifications active via scheduled Treequill reminders'}
          </span>
        </div>

        <form onSubmit={handleAdd} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <label className="text-xs font-medium">
            Title
            <input
              type="text"
              placeholder="Water Neem saplings"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </label>
          <label className="text-xs font-medium">
            Type
            <select
              value={type}
              onChange={(e) => setType(e.target.value as typeof type)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            >
              <option value="watering">Watering</option>
              <option value="checkin">Survival check-in</option>
              <option value="pruning">Pruning & staking</option>
              <option value="custom">Custom</option>
            </select>
          </label>
          <label className="text-xs font-medium">
            Scheduled date & time
            <input
              type="datetime-local"
              value={scheduledFor}
              onChange={(e) => setScheduledFor(e.target.value)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </label>
          <label className="text-xs font-medium">
            Repeat every (days)
            <input
              type="number"
              min={1}
              max={365}
              placeholder="Optional (e.g. 7)"
              value={recurrenceDays}
              onChange={(e) => setRecurrenceDays(e.target.value)}
              className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </label>
          <div className="sm:col-span-2 lg:col-span-3">
            <input
              type="text"
              placeholder="Optional note (e.g. Check mulch ring and stakes)"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </div>
          <button
            type="submit"
            disabled={saving}
            className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
          >
            {saving ? 'Saving...' : 'Schedule reminder'}
          </button>
        </form>
        {error && (
          <p role="alert" className="mt-3 text-sm text-red-700 dark:text-red-300">
            {error}
          </p>
        )}
      </div>

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <h3 className="font-semibold text-base mb-4">Scheduled reminders</h3>
        {loading ? (
          <p className="text-sm text-[var(--text-secondary)]">Loading reminders...</p>
        ) : reminders.length === 0 ? (
          <p className="text-sm text-[var(--text-secondary)]">No reminders scheduled yet.</p>
        ) : (
          <ul className="divide-y divide-[var(--border-color)]">
            {reminders.map((r) => (
              <li key={r.id} className="py-3 flex flex-wrap items-center justify-between gap-3 text-sm">
                <div>
                  <p className="font-semibold text-[var(--text-primary)]">{r.title}</p>
                  <p className="text-xs text-[var(--text-secondary)]">
                    {new Date(r.scheduled_for).toLocaleString()} • <span className="capitalize">{r.type}</span>
                    {r.recurrence_days ? ` • Repeats every ${r.recurrence_days}d` : ''} • Status: {r.status}
                  </p>
                  {r.notes && <p className="mt-1 text-xs text-[var(--text-secondary)]">{r.notes}</p>}
                </div>
                <button
                  type="button"
                  onClick={() => handleDelete(r.id)}
                  className="rounded border border-[var(--border-color)] px-3 py-1 text-xs text-red-600 dark:text-red-300 hover:bg-red-500/10"
                >
                  Delete
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
