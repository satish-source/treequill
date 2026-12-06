import { useEffect, useState, type SyntheticEvent } from 'react';
import {
  getSupabaseClient,
  type GrowthCheckInRow,
  type PlantingRecordRow,
  type PlanTier
} from '@/lib/supabase';
import {
  CHECKIN_STATUSES,
  LOSS_CAUSES,
  LOSS_CAUSE_LABELS,
  checkInSchema
} from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';
import { sanitizeImageForUpload } from '@/lib/image-upload';

interface Props {
  userId: string;
  plan: PlanTier;
  record: PlantingRecordRow;
  onClose: () => void;
  onUpdated?: () => void;
  onReplantRequest?: (record: PlantingRecordRow) => void;
}

export function GrowthCheckInsModal({
  userId,
  plan,
  record,
  onClose,
  onUpdated,
  onReplantRequest
}: Props) {
  const [checkIns, setCheckIns] = useState<GrowthCheckInRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [checkedAt, setCheckedAt] = useState(new Date().toISOString().slice(0, 10));
  const [status, setStatus] = useState<'thriving' | 'healthy' | 'stressed' | 'damaged' | 'dead'>('healthy');
  const [survivedCount, setSurvivedCount] = useState(String(record.trees_count));
  const [heightCm, setHeightCm] = useState('');
  const [lossCause, setLossCause] = useState<string>('');
  const [archiveLostSpot, setArchiveLostSpot] = useState(false);
  const [notes, setNotes] = useState('');
  const [photo, setPhoto] = useState<File | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const showLossCause = status === 'damaged' || status === 'dead' || status === 'stressed';
  const canArchiveLostSpot =
    (status === 'dead' || (status === 'damaged' && Number(survivedCount) === 0)) &&
    (record.site_status ?? 'active') === 'active';

  function handleStatusChange(nextStatus: typeof status) {
    setStatus(nextStatus);
    if (nextStatus === 'dead') {
      setSurvivedCount('0');
      if ((record.site_status ?? 'active') === 'active') {
        setArchiveLostSpot(true);
      }
    } else if (nextStatus === 'thriving' || nextStatus === 'healthy') {
      setLossCause('');
      setArchiveLostSpot(false);
    } else {
      setArchiveLostSpot(false);
    }
  }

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
      lossCause: showLossCause && lossCause ? lossCause : null,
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
          loss_cause: parsed.data.lossCause ?? null,
          notes: parsed.data.notes ?? null
        })
        .select('id')
        .single();

      if (insErr) throw insErr;

      if (photo && created && plan !== 'free') {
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

      if (canArchiveLostSpot && archiveLostSpot) {
        const { error: archErr } = await supabase
          .from('plantings')
          .update({ site_status: 'lost_archived' })
          .eq('id', record.id);
        if (archErr) throw archErr;
        onUpdated?.();
      }

      setNotes('');
      setHeightCm('');
      setLossCause('');
      setArchiveLostSpot(false);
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
      className="fixed inset-0 z-[1200] flex items-center justify-center bg-black/50 p-3 sm:p-6"
    >
      <div className="w-full max-w-2xl rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] shadow-xl flex flex-col max-h-[90vh] overflow-hidden">
        <div className="shrink-0 flex items-center justify-between border-b border-[var(--border-color)] px-5 py-3.5">
          <div>
            <h2 id="checkin-modal-title" className="font-serif-display text-xl font-bold">
              Growth timeline: {speciesLabel}
            </h2>
            <p className="text-xs text-[var(--text-secondary)]">
              Planted {record.trees_count} tree(s) on {record.planting_date}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-md px-2.5 py-1 text-sm text-[var(--text-secondary)] hover:bg-[var(--bg-subtle)]"
          >
            Close
          </button>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-4 space-y-6">

        <form onSubmit={handleAddCheckIn} className="mb-6 space-y-3 rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="font-semibold text-sm">Add follow-up check-in or damage report</h3>
            {plan === 'free' && (
              <span className="text-[11px] text-[var(--text-secondary)]">
                Free plan includes up to 15 text/incident check-ins per planting
              </span>
            )}
          </div>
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
                onChange={(e) => handleStatusChange(e.target.value as typeof status)}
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

          {showLossCause && (
            <div className="space-y-2 rounded-md border border-amber-500/30 bg-amber-500/10 p-3">
              <label className="block text-xs font-medium">
                What caused the damage or loss? (optional)
                <select
                  value={lossCause}
                  onChange={(e) => setLossCause(e.target.value)}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
                >
                  <option value="">Select cause...</option>
                  {LOSS_CAUSES.map((c) => (
                    <option key={c.value} value={c.value}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </label>

              {canArchiveLostSpot && (
                <label className="flex items-center gap-2 text-xs font-medium">
                  <input
                    type="checkbox"
                    checked={archiveLostSpot}
                    onChange={(e) => setArchiveLostSpot(e.target.checked)}
                    className="rounded border-[var(--border-color)]"
                  />
                  <span>Archive as lost spot (keeps loss history &amp; frees this active slot)</span>
                </label>
              )}
            </div>
          )}

          <div className="grid gap-3 sm:grid-cols-2">
            <input
              type="text"
              placeholder="Observations (damage details, watering needed, guard condition...)"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className="rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-sm"
            />
            <div>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                disabled={plan === 'free'}
                onChange={(e) => setPhoto(e.target.files?.[0] || null)}
                className="block w-full text-xs text-[var(--text-secondary)] disabled:opacity-50"
              />
              {plan === 'free' && (
                <p className="mt-1 text-[11px] text-[var(--text-secondary)]">
                  Photo uploads require Pro or Team.
                </p>
              )}
            </div>
          </div>
          {error && <p role="alert" className="text-xs text-red-600 dark:text-red-300">{error}</p>}
          <div className="flex flex-wrap items-center gap-3">
            <button
              type="submit"
              disabled={submitting}
              className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-xs font-semibold text-white dark:text-[#0f1a13]"
            >
              {submitting ? 'Saving check-in...' : 'Log check-in'}
            </button>
            {onReplantRequest && (
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onReplantRequest(record);
                }}
                className="rounded-md border border-[#2E6F40] px-3 py-2 text-xs font-semibold text-[#2E6F40] dark:text-[#74C69D] hover:bg-[#2E6F40]/10"
              >
                Replant at this exact spot
              </button>
            )}
          </div>
        </form>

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
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-semibold capitalize">{ci.status}</span>
                      {ci.loss_cause && (
                        <span className="rounded bg-amber-500/15 px-2 py-0.5 text-[11px] font-medium text-amber-800 dark:text-amber-300">
                          {LOSS_CAUSE_LABELS[ci.loss_cause] || ci.loss_cause}
                        </span>
                      )}
                    </div>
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
    </div>
  );
}
