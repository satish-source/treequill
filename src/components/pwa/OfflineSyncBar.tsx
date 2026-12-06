import { useEffect, useState } from 'react';
import { getSupabaseClient } from '@/lib/supabase';
import { listOfflinePlantings, removeOfflinePlanting } from '@/lib/offline-queue';

interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

export function OfflineSyncBar({ onSynced }: { onSynced: () => void }) {
  const [online, setOnline] = useState(typeof navigator !== 'undefined' ? navigator.onLine : true);
  const [queuedCount, setQueuedCount] = useState(0);
  const [syncing, setSyncing] = useState(false);
  const [installEvent, setInstallEvent] = useState<BeforeInstallPromptEvent | null>(null);

  async function refreshQueueCount() {
    try {
      const items = await listOfflinePlantings();
      setQueuedCount(items.length);
    } catch {
      setQueuedCount(0);
    }
  }

  async function syncPending() {
    if (!navigator.onLine) return;
    setSyncing(true);
    try {
      const items = await listOfflinePlantings();
      if (items.length === 0) return;
      const supabase = getSupabaseClient();
      for (const item of items) {
        const { error } = await supabase.from('plantings').upsert(
          {
            species_id: item.speciesId,
            custom_species_name: item.customSpeciesName,
            condition: item.condition,
            purpose: item.purpose,
            protection_type: item.protectionType ?? 'none',
            trees_count: item.treesCount,
            planting_date: item.plantingDate,
            latitude: item.latitude,
            longitude: item.longitude,
            location_name: item.locationName,
            notes: item.notes,
            is_public: item.isPublic,
            organization_id: item.organizationId,
            replanted_from_id: item.replantedFromId ?? null,
            client_mutation_id: item.clientMutationId
          },
          { onConflict: 'client_mutation_id', ignoreDuplicates: true }
        );
        if (!error) {
          await removeOfflinePlanting(item.clientMutationId);
        }
      }
      await refreshQueueCount();
      onSynced();
    } finally {
      setSyncing(false);
    }
  }

  useEffect(() => {
    refreshQueueCount();
    const onOnline = () => {
      setOnline(true);
      syncPending();
    };
    const onOffline = () => setOnline(false);
    const onBeforeInstall = (e: Event) => {
      e.preventDefault();
      setInstallEvent(e as BeforeInstallPromptEvent);
    };

    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    window.addEventListener('beforeinstallprompt', onBeforeInstall);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.removeEventListener('beforeinstallprompt', onBeforeInstall);
    };
  }, []);

  if (online && queuedCount === 0 && !installEvent) return null;

  return (
    <div className="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)] px-4 py-2.5 text-xs">
      <div className="flex items-center gap-2">
        {!online && (
          <span className="font-semibold text-[#9C5A3C]">
            Offline mode — new plantings save locally and sync automatically when online.
          </span>
        )}
        {queuedCount > 0 && (
          <span>
            <strong>{queuedCount}</strong> offline planting record(s) queued for sync.
          </span>
        )}
      </div>
      <div className="flex items-center gap-2">
        {queuedCount > 0 && online && (
          <button
            type="button"
            disabled={syncing}
            onClick={syncPending}
            className="rounded bg-[#163020] px-3 py-1 font-semibold text-white"
          >
            {syncing ? 'Syncing...' : 'Sync now'}
          </button>
        )}
        {installEvent && (
          <button
            type="button"
            onClick={async () => {
              await installEvent.prompt();
              await installEvent.userChoice;
              setInstallEvent(null);
            }}
            className="rounded border border-[var(--border-color)] bg-[var(--bg-surface)] px-3 py-1 font-semibold"
          >
            Install Treequill app
          </button>
        )}
      </div>
    </div>
  );
}
