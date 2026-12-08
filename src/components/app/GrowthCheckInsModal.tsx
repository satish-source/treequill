import { useEffect, useState, type SyntheticEvent } from 'react';
import {
  getSupabaseClient,
  type GrowthCheckInRow,
  type PlantCondition,
  type PlantingPhotoRow,
  type PlantingRecordRow,
  type PlanTier
} from '@/lib/supabase';
import {
  CHECKIN_STATUSES,
  LOSS_CAUSES,
  LOSS_CAUSE_LABELS,
  PLANT_CONDITIONS,
  PLANT_CONDITION_LABELS,
  checkInSchema
} from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';
import {
  deletePlantingPhoto,
  sanitizeImageForUpload,
  signPlantingPhotoUrls
} from '@/lib/image-upload';
import { CameraProofPicker } from './CameraProofPicker';
import { PhotoThumbnails } from './PhotoThumbnails';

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
  const [growthStage, setGrowthStage] = useState<PlantCondition>(record.condition);
  const [survivedCount, setSurvivedCount] = useState(String(record.trees_count));
  const [heightCm, setHeightCm] = useState('');
  const [lossCause, setLossCause] = useState<string>('');
  const [archiveLostSpot, setArchiveLostSpot] = useState(false);
  const [isPublicSpot, setIsPublicSpot] = useState(record.is_public);
  const [togglingPublic, setTogglingPublic] = useState(false);
  const [notes, setNotes] = useState('');
  const [photo, setPhoto] = useState<File | null>(null);
  const [photos, setPhotos] = useState<PlantingPhotoRow[]>(record.planting_photos ?? []);
  const [photoUrls, setPhotoUrls] = useState<Record<string, string>>({});
  const [deletingPhotoId, setDeletingPhotoId] = useState<string | null>(null);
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
    const supabase = getSupabaseClient();
    const [checkRes, photoRes] = await Promise.all([
      supabase
        .from('growth_checkins')
        .select('*')
        .eq('planting_id', record.id)
        .order('checked_at', { ascending: false }),
      supabase
        .from('planting_photos')
        .select('*')
        .eq('planting_id', record.id)
        .order('created_at', { ascending: false })
    ]);

    if (checkRes.error) setError(toSafeErrorMessage(checkRes.error));
    else setCheckIns((checkRes.data || []) as GrowthCheckInRow[]);

    if (!photoRes.error) {
      const rows = (photoRes.data || []) as PlantingPhotoRow[];
      setPhotos(rows);
      setPhotoUrls(await signPlantingPhotoUrls(rows));
    }
    setLoading(false);
  }

  async function handleRemovePhoto(targetPhoto: PlantingPhotoRow) {
    if (!confirm('Delete this photo from the planting record?')) return;
    setDeletingPhotoId(targetPhoto.id);
    setError(null);
    try {
      await deletePlantingPhoto(targetPhoto);
      onUpdated?.();
      await loadTimeline();
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setDeletingPhotoId(null);
    }
  }

  useEffect(() => {
    loadTimeline();
  }, [record.id]);

  async function handleTogglePublic() {
    setError(null);
    setTogglingPublic(true);
    const nextPublic = !isPublicSpot;
    const { error: pubErr } = await getSupabaseClient()
      .from('plantings')
      .update({ is_public: nextPublic })
      .eq('id', record.id);
    setTogglingPublic(false);
    if (pubErr) {
      setError(toSafeErrorMessage(pubErr));
      return;
    }
    setIsPublicSpot(nextPublic);
    onUpdated?.();
  }

  async function handleAddCheckIn(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    const parsed = checkInSchema.safeParse({
      checkedAt,
      status,
      growthStage,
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
      const cleanImg = photo ? await sanitizeImageForUpload(photo) : null;

      const supabase = getSupabaseClient();
      const { data: created, error: insErr } = await supabase
        .from('growth_checkins')
        .insert({
          planting_id: record.id,
          checked_at: parsed.data.checkedAt,
          status: parsed.data.status,
          growth_stage: parsed.data.growthStage ?? growthStage,
          survived_count: parsed.data.survivedCount,
          height_cm: typeof parsed.data.heightCm === 'number' ? parsed.data.heightCm : null,
          loss_cause: parsed.data.lossCause ?? null,
          notes: parsed.data.notes ?? null
        })
        .select('id')
        .single();

      if (insErr) throw insErr;

      if (cleanImg && created) {
        const path = `${userId}/${record.id}/${crypto.randomUUID()}.${cleanImg.ext}`;
        const { error: upErr } = await supabase.storage
          .from('planting-photos')
          .upload(path, cleanImg.blob, { contentType: cleanImg.mimeType });
        if (upErr) {
          await supabase.from('growth_checkins').delete().eq('id', created.id);
          throw upErr;
        }

        const { error: photoMetaErr } = await supabase.from('planting_photos').insert({
          planting_id: record.id,
          checkin_id: created.id,
          storage_path: path,
          mime_type: cleanImg.mimeType,
          size_bytes: cleanImg.blob.size
        });
        if (photoMetaErr) {
          await supabase.storage.from('planting-photos').remove([path]).catch(() => {});
          await supabase.from('growth_checkins').delete().eq('id', created.id);
          throw photoMetaErr;
        }
      }

      if (canArchiveLostSpot && archiveLostSpot) {
        const { error: archErr } = await supabase
          .from('plantings')
          .update({ site_status: 'lost_archived' })
          .eq('id', record.id);
        if (archErr) throw archErr;
      }

      setNotes('');
      setHeightCm('');
      setLossCause('');
      setArchiveLostSpot(false);
      setPhoto(null);
      onUpdated?.();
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
          <div className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-3.5 space-y-2.5 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="font-semibold text-[var(--text-primary)]">
                Growth stage progression: {PLANT_CONDITION_LABELS[growthStage] || growthStage}
              </span>
              <button
                type="button"
                disabled={togglingPublic}
                onClick={handleTogglePublic}
                className="rounded border border-[var(--border-color)] px-2.5 py-1 font-medium hover:bg-[var(--bg-subtle)]"
              >
                {togglingPublic
                  ? 'Updating...'
                  : isPublicSpot
                    ? 'Public updates: ON (click to make private)'
                    : 'Share updates on Community Feed'}
              </button>
            </div>
            <div className="grid grid-cols-3 sm:grid-cols-6 gap-1.5">
              {PLANT_CONDITIONS.map((stage, idx) => {
                const currentIdx = PLANT_CONDITIONS.findIndex((s) => s.value === growthStage);
                const reached = currentIdx >= 0 && idx <= currentIdx;
                return (
                  <div
                    key={stage.value}
                    className={`rounded px-2 py-1 text-center text-[11px] font-medium border ${
                      stage.value === growthStage
                        ? 'border-[#163020] bg-[#163020] text-white dark:border-[#52b788] dark:bg-[#52b788] dark:text-[#0f1a13]'
                        : reached
                          ? 'border-[#2E6F40]/40 bg-[#2E6F40]/15 text-[#2E6F40] dark:text-[#74C69D]'
                          : 'border-[var(--border-color)] text-[var(--text-secondary)]'
                    }`}
                  >
                    {stage.label}
                  </div>
                );
              })}
            </div>
            {isPublicSpot && (
              <p className="text-[11px] text-[var(--text-secondary)]">
                Other users can follow this tree&apos;s stage updates on the Community Feed &amp; QR link (if your public profile is enabled in Settings).
              </p>
            )}
          </div>

          <form onSubmit={handleAddCheckIn} className="space-y-3 rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="font-semibold text-sm">Log growth stage or damage update</h3>
            {plan === 'free' && (
              <span className="text-[11px] text-[var(--text-secondary)]">
                Free plan includes up to 15 text/stage updates per planting
              </span>
            )}
          </div>
          <div className="grid gap-3 sm:grid-cols-5">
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
              Growth stage
              <select
                value={growthStage}
                onChange={(e) => setGrowthStage(e.target.value as PlantCondition)}
                className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1.5 text-sm"
              >
                {PLANT_CONDITIONS.map((s) => (
                  <option key={s.value} value={s.value}>
                    {s.label}
                  </option>
                ))}
              </select>
            </label>
            <label className="text-xs font-medium">
              Health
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

          <div className="space-y-3">
            <input
              type="text"
              placeholder="Observations (damage details, watering needed, guard condition...)"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className="w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-sm"
            />
            <div className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-3 space-y-2">
              <p className="text-xs font-medium text-[var(--text-primary)]">
                Add progress or proof photo ({plan === 'team' ? 'up to 10' : plan === 'pro' ? 'up to 5' : '1'} per planting)
              </p>
              <CameraProofPicker
                inputId="checkin-photo"
                selectedFile={photo}
                onSelectFile={setPhoto}
              />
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
          {photos.length > 0 && (
            <div className="space-y-2">
              <h3 className="text-sm font-semibold">Uploaded field photos ({photos.length})</h3>
              <PhotoThumbnails
                photos={photos}
                urlsByPath={photoUrls}
                onDelete={handleRemovePhoto}
                deletingId={deletingPhotoId}
              />
            </div>
          )}

          <h3 className="text-sm font-semibold">Check-in history</h3>
          {loading ? (
            <p className="text-sm text-[var(--text-secondary)]">Loading timeline...</p>
          ) : checkIns.length === 0 ? (
            <p className="text-sm text-[var(--text-secondary)]">No follow-up check-ins recorded yet.</p>
          ) : (
            <ol className="space-y-3 border-l-2 border-[var(--border-color)] pl-4">
              {checkIns.map((ci) => {
                const ciPhotos = photos.filter((p) => p.checkin_id === ci.id);
                return (
                  <li key={ci.id} className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-3 text-sm space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-semibold capitalize">{ci.status}</span>
                        {ci.growth_stage && (
                          <span className="rounded bg-[#2E6F40]/15 px-2 py-0.5 text-[11px] font-medium text-[#2E6F40] dark:text-[#74C69D]">
                            Stage: {PLANT_CONDITION_LABELS[ci.growth_stage] || ci.growth_stage}
                          </span>
                        )}
                        {ci.loss_cause && (
                          <span className="rounded bg-amber-500/15 px-2 py-0.5 text-[11px] font-medium text-amber-800 dark:text-amber-300">
                            {LOSS_CAUSE_LABELS[ci.loss_cause] || ci.loss_cause}
                          </span>
                        )}
                      </div>
                      <span className="text-xs text-[var(--text-secondary)]">{ci.checked_at}</span>
                    </div>
                    <p className="text-xs text-[var(--text-secondary)]">
                      Survived: {ci.survived_count}/{record.trees_count}
                      {ci.height_cm !== null ? ` • Height: ${ci.height_cm} cm` : ''}
                    </p>
                    {ci.notes && <p className="text-sm">{ci.notes}</p>}
                    {ciPhotos.length > 0 && (
                      <PhotoThumbnails photos={ciPhotos} urlsByPath={photoUrls} />
                    )}
                  </li>
                );
              })}
            </ol>
          )}
        </div>
        </div>
      </div>
    </div>
  );
}
