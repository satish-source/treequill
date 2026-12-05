import { useEffect, useState } from 'react';
import { getSupabaseClient, isSupabaseConfigured } from '@/lib/supabase';

interface PlatformStats {
  total_trees: number;
  total_users: number;
  total_species: number;
  total_plantings: number;
}

export function LiveCounters({ initialSpeciesCount = 30 }: { initialSpeciesCount?: number }) {
  const [stats, setStats] = useState<PlatformStats>({
    total_trees: 0,
    total_users: 0,
    total_species: initialSpeciesCount,
    total_plantings: 0
  });
  const [loadedLive, setLoadedLive] = useState(false);

  useEffect(() => {
    if (!isSupabaseConfigured()) return;
    getSupabaseClient()
      .rpc('public_platform_stats')
      .then(({ data, error }) => {
        if (!error && Array.isArray(data) && data[0]) {
          setStats({
            total_trees: Number(data[0].total_trees || 0),
            total_users: Number(data[0].total_users || 0),
            total_species: Number(data[0].total_species || initialSpeciesCount),
            total_plantings: Number(data[0].total_plantings || 0)
          });
          setLoadedLive(true);
        }
      });
  }, [initialSpeciesCount]);

  return (
    <dl className="grid grid-cols-3 gap-4 border-y border-[var(--border-color)] py-5">
      <div>
        <dt className="text-xs font-medium text-[var(--text-secondary)]">Trees logged</dt>
        <dd className="mt-1 font-serif-display text-2xl font-bold text-[var(--text-primary)]">
          {loadedLive ? stats.total_trees.toLocaleString() : '0'}
        </dd>
      </div>
      <div>
        <dt className="text-xs font-medium text-[var(--text-secondary)]">Active planters</dt>
        <dd className="mt-1 font-serif-display text-2xl font-bold text-[var(--text-primary)]">
          {loadedLive ? stats.total_users.toLocaleString() : '0'}
        </dd>
      </div>
      <div>
        <dt className="text-xs font-medium text-[var(--text-secondary)]">Cataloged species</dt>
        <dd className="mt-1 font-serif-display text-2xl font-bold text-[var(--text-primary)]">
          {stats.total_species.toLocaleString()}
        </dd>
      </div>
    </dl>
  );
}
