import { useEffect, useState, type SyntheticEvent } from 'react';
import {
  getSupabaseClient,
  type GrowthCheckInRow,
  type PlantingRecordRow,
  type PlanTier
} from '@/lib/supabase';
import { CHECKIN_STATUSES, checkInSchema } from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';
import { sanitizeImageForUpload } from '@/lib/image-upload';

interface Props {
  userId: string;
  plan: PlanTier;
  record: PlantingRecordRow;
  onClose: () => void;
}

export function GrowthCheckInsModal({ userId, plan, record, onClose }: Props) {
  const [checkIns, setCheckIns] = useState<GrowthCheckInRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [checkedAt, setCheckedAt] = useState(new Date().toISOString().slice(0, 10));
  const [status, setStatus] = useState<'thriving' | 'healthy' | 'stressed' | 'damaged' | 'dead'>('healthy');
  const [survivedCount, setSurvivedCount] = useState(String(record.trees_count));
  const [heightCm, setHeightCm] = useState('');
  const [notes, setNotes] = useState('');
  const [photo, setPhoto] = useState<File | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function loadTimeline() {
    setLoading(true);
    const { data, error: loadErr } = await getSupabaseClient()
      .from('growth_checkins')
      .select('*')
      .eq('planting_id', record.id)
      .order('checked_at', { ascending: false });

    if (loadErr) setError(toSafeErrorMessage(loadErr));
    else setCheckIns((data || []) as GrowthCheckInRow[]);
    setLoading(false);
  }

  useEffect(() => {
    loadTimeline();
  }, [record.id]);

  async function handleAddCheckIn(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const parsed = checkInSchema.safeParse({
      checkedAt,
      status,
      survivedCount,
      heightCm: heightCm || null,
      notes: notes || null
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check check-in fields.');
      return;
    }

    setSubmitting(true);
    try {
      const supabase = getSupabaseClient();
      const { data: created, error: insErr } = await supabase
        .from('growth_checkins')
        .insert({
          planting_id: record.id,
          checked_at: parsed.data.checkedAt,
          status: parsed.data.status,
          survived_count: parsed.data.survivedCount,
          height_cm: typeof parsed.data.heightCm === 'number' ? parsed.data.heightCm : null,
          notes: parsed.data.notes ?? null
        })
        .select('id')
        .single();

      if (insErr) throw insErr;

      if (photo && created) {
        const cleanImg = await sanitizeImageForUpload(photo);
        const path = `${userId}/${record.id}/${crypto.randomUUID()}.${cleanImg.ext}`;
        const { error: upErr } = await supabase.storage
          .from('planting-photos')
          .upload(path, cleanImg.blob, { contentType: cleanImg.mimeType });
        if (upErr) throw upErr;

        await supabase.from('planting_photos').insert({
          planting_id: record.id,
          checkin_id: created.id,
          storage_path: path,
          mime_type: cleanImg.mimeType,
          size_bytes: cleanImg.blob.size
        });
      }

      setNotes('');
      setHeightCm('');
      setPhoto(null);
      await loadTimeline();
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  }

  const speciesLabel = record.species?.common_name ?? record.custom_species_name ?? 'Tree';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="checkin-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 overflow-y-auto"
    >
      <div className="w-full max-w-2xl rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 shadow-xl my-8 max-h-[90vh] overflow-y-auto">
        <div className="flex items-center justify-between border-b border-[var(--border-color)] pb-3 mb-5">
          <div>
            <h2 id="checkin-modal-title" className="font-serif-display text-xl font-bold">
              Growth timeline: {speciesLabel}
            </h2>
            <p className="text-xs text-[var(--text-secondary)]">
              Planted {record.trees_count} tree(s) on {record.planting_date}
            </p>
          </div>
          <button type="button" onClick={onClose} className="text-sm text-[var(--text-secondary)] hover:underline">
            Close
          </button>
        </div>

        {plan === 'free' ? (
          <div className="mb-6 rounded-lg border border-amber-500/40 bg-amber-500/10 p-4 text-sm">
            <p className="font-semibold">Growth check-ins require Pro or Team</p>
            <p className="mt-1 text-[var(--text-secondary)]">
              Upgrade in Billing to log survival counts, tree height measurements, and progress photos over time.
            </p>
          </div>
        ) : (
          <form onSubmit={handleAddCheckIn} className="mb-6 space-y-3 rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4">
            <h3 className="font-semibold text-sm">Add follow-up check-in</h3>
            <div className="grid gap-3 sm:grid-cols-4">
              <label className="text-xs font-medium">
                Date
                <input
                  type="date"
                  value={checkedAt}
                  onChange={(e) => setCheckedAt(e.target.value)}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
                />
              </label>
              <label className="text-xs font-medium">
                Condition
                <select
                  value={status}
                  onChange={(e) => setStatus(e.target.value as typeof status)}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
                >
                  {CHECKIN_STATUSES.map((s) => (
                    <option key={s.value} value={s.value}>
                      {s.label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="text-xs font-medium">
                Survived (of {record.trees_count})
                <input
                  type="number"
                  min={0}
                  max={record.trees_count}
                  value={survivedCount}
                  onChange={(e) => setSurvivedCount(e.target.value)}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
                />
              </label>
              <label className="text-xs font-medium">
                Height (cm)
                <input
                  type="number"
                  min={0}
                  step="0.5"
                  placeholder="Optional"
                  value={heightCm}
                  onChange={(e) => setHeightCm(e.target.value)}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
                />
              </label>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <input
                type="text"
                placeholder="Observations (leaf flush, drought stress, staking...)"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                className="rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-sm"
              />
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                onChange={(e) => setPhoto(e.target.files?.[0] || null)}
                className="text-xs text-[var(--text-secondary)]"
              />
            </div>
            {error && <p role="alert" className="text-xs text-red-600 dark:text-red-300">{error}</p>}
            <button
              type="submit"
              disabled={submitting}
              className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-xs font-semibold text-white dark:text-[#0f1a13]"
            >
              {submitting ? 'Saving check-in...' : 'Log check-in'}
            </button>
          </form>
        )}

        <div className="space-y-3">
          <h3 className="text-sm font-semibold">Check-in history</h3>
          {loading ? (
            <p className="text-sm text-[var(--text-secondary)]">Loading timeline...</p>
          ) : checkIns.length === 0 ? (
            <p className="text-sm text-[var(--text-secondary)]">No follow-up check-ins recorded yet.</p>
          ) : (
            <ol className="space-y-3 border-l-2 border-[var(--border-color)] pl-4">
              {checkIns.map((ci) => (
                <li key={ci.id} className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-3 text-sm">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold capitalize">{ci.status}</span>
                    <span className="text-xs text-[var(--text-secondary)]">{ci.checked_at}</span>
                  </div>
                  <p className="mt-1 text-xs text-[var(--text-secondary)]">
                    Survived: {ci.survived_count}/{record.trees_count}
                    {ci.height_cm !== null ? ` • Height: ${ci.height_cm} cm` : ''}
                  </p>
                  {ci.notes && <p className="mt-1.5 text-sm">{ci.notes}</p>}
                </li>
              ))}
            </ol>
          )}
        </div>
      </div>
    </div>
  );
}
