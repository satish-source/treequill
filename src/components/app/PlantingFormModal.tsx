import { Suspense, lazy, useEffect, useMemo, useState, type SyntheticEvent } from 'react';
import {
  getSupabaseClient,
  type PlantingPhotoRow,
  type PlantingRecordRow,
  type PlanTier,
  type SpeciesRow
} from '@/lib/supabase';
import {
  PLANT_CONDITIONS,
  PLANT_USES,
  PROTECTION_TYPES,
  plantingSchema
} from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';
import {
  deletePlantingPhoto,
  sanitizeImageForUpload,
  signPlantingPhotoUrls
} from '@/lib/image-upload';
import { enqueueOfflinePlanting } from '@/lib/offline-queue';
import { SPECIES_GUIDES } from '@/data/species-guides';
import { CameraProofPicker } from './CameraProofPicker';
import { PhotoThumbnails } from './PhotoThumbnails';

const LeafletMap = lazy(() =>
  import('@/components/map/LeafletMap').then((m) => ({ default: m.LeafletMap }))
);

interface Props {
  userId: string;
  plan: PlanTier;
  speciesList: SpeciesRow[];
  editingRecord: PlantingRecordRow | null;
  replantFromRecord?: PlantingRecordRow | null;
  organizationId?: string | null;
  onClose: () => void;
  onSaved: (message: string) => void;
}

export function PlantingFormModal({
  userId,
  plan,
  speciesList,
  editingRecord,
  replantFromRecord = null,
  organizationId = null,
  onClose,
  onSaved
}: Props) {
  const sourceRecord = editingRecord ?? replantFromRecord;
  const isReplant = Boolean(!editingRecord && replantFromRecord);
  const defaultProtection: NonNullable<PlantingRecordRow['protection_type']> = isReplant
    ? !replantFromRecord?.protection_type || replantFromRecord.protection_type === 'none'
      ? 'wire_cage'
      : replantFromRecord.protection_type
    : editingRecord?.protection_type ?? 'none';

  const [speciesSearch, setSpeciesSearch] = useState('');
  const [speciesId, setSpeciesId] = useState<string>(sourceRecord?.species_id ?? '');
  const [useCustomSpecies, setUseCustomSpecies] = useState(
    Boolean(sourceRecord && !sourceRecord.species_id && sourceRecord.custom_species_name)
  );
  const [customSpeciesName, setCustomSpeciesName] = useState(sourceRecord?.custom_species_name ?? '');
  const [condition, setCondition] = useState(editingRecord?.condition ?? 'sapling');
  const [purpose, setPurpose] = useState(sourceRecord?.purpose ?? 'shade_cooling');
  const [protectionType, setProtectionType] =
    useState<NonNullable<PlantingRecordRow['protection_type']>>(defaultProtection);
  const [treesCount, setTreesCount] = useState(String(sourceRecord?.trees_count ?? 1));
  const [plantingDate, setPlantingDate] = useState(
    editingRecord?.planting_date ?? new Date().toISOString().slice(0, 10)
  );
  const [latitude, setLatitude] = useState(sourceRecord?.latitude ?? 12.9716);
  const [longitude, setLongitude] = useState(sourceRecord?.longitude ?? 77.5946);
  const [locationName, setLocationName] = useState(sourceRecord?.location_name ?? '');
  const [notes, setNotes] = useState(
    isReplant
      ? `Replant at ${replantFromRecord?.location_name || 'previous site'}.`
      : editingRecord?.notes ?? ''
  );
  const [archivePreviousSpot, setArchivePreviousSpot] = useState(true);
  const [isPublic, setIsPublic] = useState(sourceRecord?.is_public ?? false);
  const [scheduleReminder, setScheduleReminder] = useState(!editingRecord);
  const [reminderDays, setReminderDays] = useState(30);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [existingPhotos, setExistingPhotos] = useState<PlantingPhotoRow[]>(
    editingRecord?.planting_photos ?? []
  );
  const [photoUrls, setPhotoUrls] = useState<Record<string, string>>({});
  const [deletingPhotoId, setDeletingPhotoId] = useState<string | null>(null);
  const [savedRecordId, setSavedRecordId] = useState<string | null>(editingRecord?.id ?? null);
  const [reminderCreated, setReminderCreated] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showPlantingGuide, setShowPlantingGuide] = useState(!editingRecord);

  useEffect(() => {
    if (!editingRecord?.id) return;
    getSupabaseClient()
      .from('planting_photos')
      .select('*')
      .eq('planting_id', editingRecord.id)
      .order('created_at', { ascending: false })
      .then(async ({ data }) => {
        const rows = (data || []) as PlantingPhotoRow[];
        setExistingPhotos(rows);
        setPhotoUrls(await signPlantingPhotoUrls(rows));
      });
  }, [editingRecord?.id]);

  async function handleDeleteExistingPhoto(target: PlantingPhotoRow) {
    if (!confirm('Remove this photo from the planting record?')) return;
    setDeletingPhotoId(target.id);
    setError(null);
    try {
      await deletePlantingPhoto(target);
      setExistingPhotos((prev) => prev.filter((p) => p.id !== target.id));
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setDeletingPhotoId(null);
    }
  }

  const filteredSpecies = useMemo(() => {
    const q = speciesSearch.trim().toLowerCase();
    if (!q) return speciesList;
    return speciesList.filter(
      (s) =>
        s.common_name.toLowerCase().includes(q) ||
        (s.scientific_name || '').toLowerCase().includes(q) ||
        s.region.toLowerCase().includes(q)
    );
  }, [speciesList, speciesSearch]);

  const selectedSpeciesGuide = useMemo(() => {
    if (useCustomSpecies || !speciesId) return null;
    const picked = speciesList.find((s) => s.id === speciesId);
    if (!picked) return null;
    return (
      SPECIES_GUIDES.find(
        (g) => g.slug === picked.slug || g.commonName.toLowerCase() === picked.common_name.toLowerCase()
      ) ?? null
    );
  }, [useCustomSpecies, speciesId, speciesList]);

  function handleUseGps() {
    if (!navigator.geolocation) {
      setError('Geolocation is not supported by your browser.');
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitude(Math.round(pos.coords.latitude * 100000) / 100000);
        setLongitude(Math.round(pos.coords.longitude * 100000) / 100000);
      },
      () => setError('Could not retrieve GPS coordinates. Pick a point on the map instead.')
    );
  }

  async function handleSubmit(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);

    const parsed = plantingSchema.safeParse({
      speciesId: useCustomSpecies ? null : speciesId || null,
      customSpeciesName: useCustomSpecies ? customSpeciesName : null,
      condition,
      purpose,
      protectionType,
      treesCount,
      plantingDate,
      latitude,
      longitude,
      locationName: locationName || null,
      notes: notes || null,
      isPublic,
      organizationId: organizationId || replantFromRecord?.organization_id || null,
      replantedFromId: isReplant ? replantFromRecord?.id ?? null : editingRecord?.replanted_from_id ?? null
    });

    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check all required fields.');
      return;
    }

    setSaving(true);
    try {
      // Offline PWA fallback for new records
      if (!navigator.onLine && !editingRecord && !savedRecordId) {
        const clientMutationId = crypto.randomUUID();
        await enqueueOfflinePlanting({
          clientMutationId,
          speciesId: parsed.data.speciesId ?? null,
          customSpeciesName: parsed.data.customSpeciesName ?? null,
          condition: parsed.data.condition,
          purpose: parsed.data.purpose,
          protectionType: parsed.data.protectionType,
          treesCount: parsed.data.treesCount,
          plantingDate: parsed.data.plantingDate,
          latitude: parsed.data.latitude,
          longitude: parsed.data.longitude,
          locationName: parsed.data.locationName ?? null,
          notes: parsed.data.notes ?? null,
          isPublic: parsed.data.isPublic,
          organizationId: parsed.data.organizationId ?? null,
          replantedFromId: parsed.data.replantedFromId ?? null,
          queuedAt: new Date().toISOString()
        });
        onSaved('Saved offline as pending (counts as 0 planted until synced and a planting site proof photo is added).');
        return;
      }

      // Validate and compress the photo locally before writing any rows to Postgres.
      const cleanImg = selectedFile ? await sanitizeImageForUpload(selectedFile) : null;

      const supabase = getSupabaseClient();
      const payload = {
        species_id: parsed.data.speciesId ?? null,
        custom_species_name: parsed.data.customSpeciesName ?? null,
        condition: parsed.data.condition,
        purpose: parsed.data.purpose,
        protection_type: parsed.data.protectionType,
        trees_count: parsed.data.treesCount,
        planting_date: parsed.data.plantingDate,
        latitude: parsed.data.latitude,
        longitude: parsed.data.longitude,
        location_name: parsed.data.locationName ?? null,
        notes: parsed.data.notes ?? null,
        is_public: parsed.data.isPublic
      };

      let savedId: string | undefined = editingRecord?.id ?? savedRecordId ?? undefined;
      let newlyInsertedId: string | null = null;
      if (savedId) {
        const { error: updErr } = await supabase
          .from('plantings')
          .update(payload)
          .eq('id', savedId);
        if (updErr) throw updErr;
      } else if (isReplant && replantFromRecord) {
        const { data: replantedId, error: repErr } = await supabase.rpc('replant_planting', {
          p_previous_planting_id: replantFromRecord.id,
          p_archive_previous: archivePreviousSpot,
          p_species_id: parsed.data.speciesId ?? null,
          p_custom_species_name: parsed.data.customSpeciesName ?? null,
          p_condition: parsed.data.condition,
          p_purpose: parsed.data.purpose,
          p_protection_type: parsed.data.protectionType,
          p_trees_count: parsed.data.treesCount,
          p_planting_date: parsed.data.plantingDate,
          p_latitude: parsed.data.latitude,
          p_longitude: parsed.data.longitude,
          p_location_name: parsed.data.locationName ?? null,
          p_notes: parsed.data.notes ?? null,
          p_is_public: parsed.data.isPublic,
          p_client_mutation_id: crypto.randomUUID()
        });
        if (repErr) throw repErr;
        savedId = String(replantedId);
        setSavedRecordId(savedId);
      } else {
        const { data: inserted, error: insErr } = await supabase
          .from('plantings')
          .insert({
            ...payload,
            organization_id: parsed.data.organizationId ?? null,
            client_mutation_id: crypto.randomUUID()
          })
          .select('id')
          .single();
        if (insErr) throw insErr;
        savedId = inserted.id;
        newlyInsertedId = inserted.id;
      }

      if (cleanImg && savedId) {
        const path = `${userId}/${savedId}/${crypto.randomUUID()}.${cleanImg.ext}`;
        const { error: uploadErr } = await supabase.storage
          .from('planting-photos')
          .upload(path, cleanImg.blob, { contentType: cleanImg.mimeType, upsert: false });
        if (uploadErr) {
          if (newlyInsertedId) {
            const { error: rollbackErr } = await supabase
              .from('plantings')
              .delete()
              .eq('id', newlyInsertedId);
            if (rollbackErr) setSavedRecordId(newlyInsertedId);
          }
          throw uploadErr;
        }

        const { error: photoMetaErr } = await supabase.from('planting_photos').insert({
          planting_id: savedId,
          storage_path: path,
          mime_type: cleanImg.mimeType,
          size_bytes: cleanImg.blob.size
        });
        if (photoMetaErr) {
          await supabase.storage.from('planting-photos').remove([path]).catch(() => {});
          if (newlyInsertedId) {
            const { error: rollbackErr } = await supabase
              .from('plantings')
              .delete()
              .eq('id', newlyInsertedId);
            if (rollbackErr) setSavedRecordId(newlyInsertedId);
          }
          throw photoMetaErr;
        }
      }

      let reminderNote = '';
      if (!editingRecord && !reminderCreated && scheduleReminder && savedId) {
        const speciesMatch = speciesList.find((s) => s.id === parsed.data.speciesId);
        const label = speciesMatch?.common_name || parsed.data.customSpeciesName || 'your tree';
        const nextDue = new Date(Date.now() + reminderDays * 86400000).toISOString();
        const { error: remErr } = await supabase.from('reminders').insert({
          planting_id: savedId,
          type: 'checkin',
          title: `Log growth stage update for ${label}`,
          scheduled_for: nextDue,
          recurrence_days: reminderDays,
          notes: 'Check survival, height, and update current growth stage.'
        });
        if (remErr) {
          reminderNote = ' (Auto-reminder skipped: Free 3-reminder limit reached.)';
        } else {
          setReminderCreated(true);
        }
      }

      const hasPhotoProof = Boolean(selectedFile) || existingPhotos.length > 0;
      const baseMsg = editingRecord
        ? 'Planting record updated.'
        : isReplant
          ? 'Replacement planting saved at the same spot.'
          : 'Planting record saved.';
      const proofMsg = hasPhotoProof
        ? ' Photo proof verified — trees accepted and counted.'
        : ' Saved without photo proof (showing 0 planted until you upload a site photo).';
      onSaved(baseMsg + proofMsg + reminderNote);
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="planting-modal-title"
      className="fixed inset-0 z-[1200] flex items-center justify-center bg-black/50 p-3 sm:p-6"
    >
      <div className="w-full max-w-2xl rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] shadow-xl flex flex-col max-h-[90vh] overflow-hidden">
        <div className="shrink-0 flex items-center justify-between border-b border-[var(--border-color)] px-5 py-3.5">
          <h2 id="planting-modal-title" className="font-serif-display text-xl font-bold">
            {editingRecord
              ? 'Edit planting record'
              : isReplant
                ? 'Replant at this exact spot'
                : 'Record a planting'}
          </h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-md px-2.5 py-1 text-sm text-[var(--text-secondary)] hover:bg-[var(--bg-subtle)]"
          >
            Close
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex flex-col flex-1 min-h-0">
          <div className="flex-1 overflow-y-auto px-5 py-4 space-y-4">
            {isReplant && replantFromRecord && (
              <div className="rounded-lg border border-[#2E6F40]/40 bg-[#2E6F40]/10 p-3 text-xs space-y-2">
                <p className="font-semibold text-[var(--text-primary)]">
                  Replanting at saved coordinates ({replantFromRecord.latitude.toFixed(4)},{' '}
                  {replantFromRecord.longitude.toFixed(4)}).
                </p>
                <p className="text-[var(--text-secondary)]">
                  {replantFromRecord.protection_type === 'none' || !replantFromRecord.protection_type
                    ? 'The previous sapling had no tree guard, so we pre-selected a Wire Mesh Cage to protect this replacement.'
                    : 'Your saved pit coordinates and site details are pre-filled below.'}
                </p>
                <label className="flex items-center gap-2 font-medium text-[var(--text-primary)]">
                  <input
                    type="checkbox"
                    checked={archivePreviousSpot}
                    onChange={(e) => setArchivePreviousSpot(e.target.checked)}
                    className="rounded border-[var(--border-color)]"
                  />
                  <span>Mark previous lost/damaged record as Replanted (frees active tree count &amp; preserves history)</span>
                </label>
              </div>
            )}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <label htmlFor="species-search" className="text-sm font-medium">
                Tree species
              </label>
              <button
                type="button"
                onClick={() => setUseCustomSpecies((prev) => !prev)}
                className="text-xs font-semibold text-[var(--accent-secondary)] underline"
              >
                {useCustomSpecies ? 'Pick from catalog' : 'Enter custom species'}
              </button>
            </div>

            {useCustomSpecies ? (
              <input
                type="text"
                placeholder="e.g. Himalayan Oak"
                value={customSpeciesName}
                onChange={(e) => setCustomSpeciesName(e.target.value)}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            ) : (
              <div className="space-y-2">
                <input
                  id="species-search"
                  type="search"
                  placeholder="Search species by name or region..."
                  value={speciesSearch}
                  onChange={(e) => setSpeciesSearch(e.target.value)}
                  className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
                />
                <select
                  aria-label="Choose species"
                  value={speciesId}
                  onChange={(e) => setSpeciesId(e.target.value)}
                  className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
                >
                  <option value="">Select a species...</option>
                  {filteredSpecies.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.common_name} {s.scientific_name ? `(${s.scientific_name})` : ''} — {s.region}
                    </option>
                  ))}
                </select>

                {selectedSpeciesGuide && (
                  <div className="rounded-lg border border-[#2E6F40]/30 bg-[#2E6F40]/5 p-3 text-xs space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <p className="font-semibold text-[var(--text-primary)]">
                          How to plant {selectedSpeciesGuide.commonName} ({selectedSpeciesGuide.howToPlant.length}-step guide)
                        </p>
                        <p className="text-[11px] text-[var(--text-secondary)]">
                          Season: {selectedSpeciesGuide.bestSeason} • Guard: {selectedSpeciesGuide.recommendedGuard}
                        </p>
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        <a
                          href={`/trees/${selectedSpeciesGuide.slug}`}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="text-[11px] font-semibold text-[var(--accent-secondary)] underline"
                        >
                          Full guide ↗
                        </a>
                        <button
                          type="button"
                          onClick={() => setShowPlantingGuide((prev) => !prev)}
                          className="rounded border border-[var(--border-color)] bg-[var(--bg-surface)] px-2 py-1 text-[11px] font-semibold text-[var(--text-primary)] hover:bg-[var(--bg-subtle)]"
                        >
                          {showPlantingGuide ? 'Hide steps' : 'Show steps'}
                        </button>
                      </div>
                    </div>

                    {showPlantingGuide && (
                      <ol className="space-y-1.5 border-t border-[var(--border-color)] pt-2">
                        {selectedSpeciesGuide.howToPlant.map((step, idx) => (
                          <li key={idx} className="flex items-start gap-2 text-[11px] leading-relaxed text-[var(--text-secondary)]">
                            <span className="shrink-0 mt-0.5 inline-flex h-4 w-4 items-center justify-center rounded-full bg-[#163020] text-[10px] font-bold text-[#74C69D]">
                              {idx + 1}
                            </span>
                            <span>{step}</span>
                          </li>
                        ))}
                      </ol>
                    )}
                  </div>
                )}
              </div>
            )}
          </div>

          <div className="grid gap-4 sm:grid-cols-3">
            <div>
              <label htmlFor="p-count" className="block text-sm font-medium mb-1">
                Trees planted
              </label>
              <input
                id="p-count"
                type="number"
                min={1}
                max={100000}
                value={treesCount}
                onChange={(e) => setTreesCount(e.target.value)}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </div>

            <div>
              <label htmlFor="p-condition" className="block text-sm font-medium mb-1">
                Stage / condition
              </label>
              <select
                id="p-condition"
                value={condition}
                onChange={(e) => setCondition(e.target.value as PlantingRecordRow['condition'])}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              >
                {PLANT_CONDITIONS.map((c) => (
                  <option key={c.value} value={c.value}>
                    {c.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="p-date" className="block text-sm font-medium mb-1">
                Planting date
              </label>
              <input
                id="p-date"
                type="date"
                value={plantingDate}
                onChange={(e) => setPlantingDate(e.target.value)}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label htmlFor="p-purpose" className="block text-sm font-medium mb-1">
                Primary purpose
              </label>
              <select
                id="p-purpose"
                value={purpose}
                onChange={(e) => setPurpose(e.target.value as PlantingRecordRow['purpose'])}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              >
                {PLANT_USES.map((u) => (
                  <option key={u.value} value={u.value}>
                    {u.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="p-loc" className="block text-sm font-medium mb-1">
                Site / neighborhood name
              </label>
              <input
                id="p-loc"
                type="text"
                placeholder="e.g. Oakridge Elementary courtyard"
                value={locationName}
                onChange={(e) => setLocationName(e.target.value)}
                className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </div>
          </div>

          <div>
            <label htmlFor="p-protection" className="block text-sm font-medium mb-1">
              Physical protection / tree guard
            </label>
            <select
              id="p-protection"
              value={protectionType}
              onChange={(e) =>
                setProtectionType(e.target.value as NonNullable<PlantingRecordRow['protection_type']>)
              }
              className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            >
              {PROTECTION_TYPES.map((p) => (
                <option key={p.value} value={p.value}>
                  {p.label}
                </option>
              ))}
            </select>
            <p className="mt-1 text-xs text-[var(--text-secondary)]">
              Tip: Recording your tree guard lets Treequill compare survival rates across guarded vs. exposed saplings.
            </p>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-sm font-medium">Site coordinates (click or drag pin)</span>
              <button
                type="button"
                onClick={handleUseGps}
                className="text-xs font-semibold text-[var(--accent-secondary)] underline"
              >
                Use my GPS location
              </button>
            </div>
            <Suspense fallback={<div className="h-44 sm:h-52 rounded-xl border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4 text-xs">Loading map picker...</div>}>
              <LeafletMap
                pickerMode={true}
                latitude={latitude}
                longitude={longitude}
                onPickCoordinates={(lat, lng) => {
                  setLatitude(lat);
                  setLongitude(lng);
                }}
                heightClass="h-44 sm:h-52"
              />
            </Suspense>
            <div className="grid grid-cols-2 gap-3 text-xs">
              <label className="block">
                Latitude
                <input
                  type="number"
                  step="any"
                  value={latitude}
                  onChange={(e) => setLatitude(Number(e.target.value))}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5"
                />
              </label>
              <label className="block">
                Longitude
                <input
                  type="number"
                  step="any"
                  value={longitude}
                  onChange={(e) => setLongitude(Number(e.target.value))}
                  className="mt-1 w-full rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5"
                />
              </label>
            </div>
          </div>

          <div>
            <label htmlFor="p-notes" className="block text-sm font-medium mb-1">
              Notes (soil prep, mulch, spacing)
            </label>
            <textarea
              id="p-notes"
              rows={2}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </div>

          <div className="rounded-lg border border-[#2E6F40]/40 bg-[var(--bg-subtle)] p-3.5 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <label htmlFor="p-photo" className="block text-sm font-semibold text-[var(--text-primary)]">
                Planting site proof photo (where you planted the tree)
              </label>
              <span
                className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                  selectedFile || existingPhotos.length > 0
                    ? 'bg-[#2E6F40]/15 text-[#2E6F40] dark:text-[#74C69D]'
                    : 'bg-amber-500/15 text-amber-800 dark:text-amber-300'
                }`}
              >
                {selectedFile || existingPhotos.length > 0
                  ? 'Proof attached — trees accepted'
                  : 'No photo yet — counts as 0 planted'}
              </span>
            </div>
            <p className="text-xs text-[var(--text-secondary)]">
              Trees are accepted and counted only after a planting-site photo is uploaded (your {plan.toUpperCase()} plan allows up to {plan === 'team' ? 10 : plan === 'pro' ? 5 : 1} photo{plan === 'free' ? '' : 's'} per planting). EXIF GPS metadata is stripped automatically before upload.
            </p>
            {existingPhotos.length > 0 && (
              <div className="space-y-1.5">
                <p className="text-xs font-semibold">Saved proof photos ({existingPhotos.length})</p>
                <PhotoThumbnails
                  photos={existingPhotos}
                  urlsByPath={photoUrls}
                  onDelete={handleDeleteExistingPhoto}
                  deletingId={deletingPhotoId}
                />
              </div>
            )}
            <CameraProofPicker
              inputId="p-photo"
              selectedFile={selectedFile}
              onSelectFile={setSelectedFile}
            />
          </div>

          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={isPublic}
              onChange={(e) => setIsPublic(e.target.checked)}
              className="rounded border-[var(--border-color)]"
            />
            <span>
              Share this planting &amp; its stage updates on the Community Feed and public profile (coordinates stay hidden)
            </span>
          </label>

          {!editingRecord && (
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <label className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={scheduleReminder}
                  onChange={(e) => setScheduleReminder(e.target.checked)}
                  className="rounded border-[var(--border-color)]"
                />
                <span>Remind me to update growth stage every</span>
              </label>
              <select
                aria-label="Growth reminder interval"
                disabled={!scheduleReminder}
                value={reminderDays}
                onChange={(e) => setReminderDays(Number(e.target.value))}
                className="rounded border border-[var(--border-color)] bg-[var(--bg-page)] px-2 py-1 text-xs disabled:opacity-50"
              >
                <option value={14}>14 days</option>
                <option value={30}>30 days</option>
                <option value={60}>60 days</option>
                <option value={90}>90 days</option>
              </select>
            </div>
          )}

          </div>

          {error && (
            <div role="alert" className="shrink-0 mx-5 mb-2 rounded-md border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-700 dark:text-red-300">
              {error}
            </div>
          )}

          <div className="shrink-0 flex justify-end gap-3 border-t border-[var(--border-color)] bg-[var(--bg-surface)] px-5 py-3">
            <button
              type="button"
              onClick={onClose}
              className="rounded-md border border-[var(--border-color)] px-4 py-2 text-sm font-semibold"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13] disabled:opacity-50"
            >
              {saving ? 'Saving...' : editingRecord ? 'Save changes' : 'Save planting'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
