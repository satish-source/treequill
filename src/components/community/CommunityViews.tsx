import { useEffect, useState } from 'react';
import { getSupabaseClient, isSupabaseConfigured } from '@/lib/supabase';
import {
  CHECKIN_STATUS_LABELS,
  LOSS_CAUSE_LABELS,
  PLANT_CONDITION_LABELS,
  PROTECTION_LABELS,
  SITE_STATUS_LABELS
} from '@/lib/validation/schemas';
import { siteConfig } from '@/config/site';

interface PublicTimelineEntry {
  id: string;
  checkedAt: string;
  status: string;
  growthStage: string | null;
  survivedCount: number;
  heightCm: number | null;
  lossCause: string | null;
  notes: string | null;
}

interface PublicPlantingItem {
  id: string;
  speciesName: string;
  scientificName: string | null;
  treesCount: number;
  acceptedTrees?: number;
  hasPhotoProof?: boolean;
  photoCount?: number;
  condition: string;
  protectionType: string;
  siteStatus: string;
  plantingDate: string;
  locationName: string | null;
  replantedFromId: string | null;
  timeline?: PublicTimelineEntry[];
}

interface PublicProfileData {
  username: string;
  displayName: string | null;
  bio: string | null;
  location: string | null;
  streakWeeks: number;
  joinedAt: string;
  totalTrees: number;
  unverifiedTrees?: number;
  uniqueSpecies: number;
  publicPlantings?: PublicPlantingItem[];
}

function PublicStageTimeline({
  timeline = [],
  plantingDate,
  treesCount
}: {
  timeline?: PublicTimelineEntry[];
  plantingDate: string;
  treesCount: number;
}) {
  return (
    <ol className="space-y-2.5 border-l-2 border-[#2E6F40]/40 pl-3.5 text-xs">
      <li className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-2.5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <span className="font-semibold text-[#2E6F40] dark:text-[#74C69D]">
            Initial planting ({treesCount} tree{treesCount === 1 ? '' : 's'})
          </span>
          <span className="text-[var(--text-secondary)]">{plantingDate}</span>
        </div>
      </li>
      {timeline.map((entry) => (
        <li
          key={entry.id}
          className="rounded-lg border border-[var(--border-color)] bg-[var(--bg-page)] p-2.5 space-y-1"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1.5">
              {entry.growthStage && (
                <span className="rounded bg-[#2E6F40]/15 px-2 py-0.5 font-semibold text-[#2E6F40] dark:text-[#74C69D]">
                  Stage: {PLANT_CONDITION_LABELS[entry.growthStage] || entry.growthStage}
                </span>
              )}
              <span className="font-semibold capitalize">
                {CHECKIN_STATUS_LABELS[entry.status] || entry.status}
              </span>
              {entry.lossCause && (
                <span className="rounded bg-amber-500/15 px-2 py-0.5 font-medium text-amber-800 dark:text-amber-300">
                  {LOSS_CAUSE_LABELS[entry.lossCause] || entry.lossCause}
                </span>
              )}
            </div>
            <span className="text-[var(--text-secondary)]">{entry.checkedAt}</span>
          </div>
          <p className="text-[var(--text-secondary)]">
            Survived: {entry.survivedCount}/{treesCount}
            {entry.heightCm !== null && entry.heightCm !== undefined ? ` • Height: ${entry.heightCm} cm` : ''}
          </p>
          {entry.notes && <p className="text-sm text-[var(--text-primary)]">{entry.notes}</p>}
        </li>
      ))}
    </ol>
  );
}

export function PublicProfileView() {
  const [profile, setProfile] = useState<PublicProfileData | null>(null);
  const [loading, setLoading] = useState(true);
  const [notFound, setNotFound] = useState(false);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const segments = window.location.pathname.replace(/^\/+|\/+$/g, '').split('/');
    const handle = params.get('handle') || (segments[0] === 'u' && segments[1] ? segments[1] : '');

    if (!handle || !isSupabaseConfigured()) {
      setNotFound(true);
      setLoading(false);
      return;
    }

    getSupabaseClient()
      .rpc('get_public_profile', { p_username: handle })
      .then(({ data, error }) => {
        if (error || !data) setNotFound(true);
        else setProfile(data as PublicProfileData);
        setLoading(false);
      });
  }, []);

  if (loading) return <p className="text-sm text-[var(--text-secondary)]">Loading public impact profile...</p>;

  if (notFound || !profile) {
    return (
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-2 text-sm">
        <h2 className="font-serif-display text-xl font-bold">Profile unavailable</h2>
        <p className="text-[var(--text-secondary)]">
          This Treequill profile either does not exist or is kept private by its owner.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wider text-[var(--accent-secondary)]">
            @{profile.username}
          </p>
          <h2 className="mt-1 font-serif-display text-3xl font-bold">
            {profile.displayName || profile.username}
          </h2>
          {profile.location && <p className="text-sm text-[var(--text-secondary)]">{profile.location}</p>}
          {profile.bio && <p className="mt-3 text-sm leading-relaxed text-[var(--text-secondary)]">{profile.bio}</p>}
        </div>

        <dl className="grid grid-cols-3 gap-4 border-t border-[var(--border-color)] pt-4">
          <div>
            <dt className="text-xs text-[var(--text-secondary)]">Planted (photo-verified)</dt>
            <dd className="font-serif-display text-2xl font-bold">{profile.totalTrees.toLocaleString()}</dd>
            {((profile.unverifiedTrees ?? 0) > 0 || profile.totalTrees === 0) && (
              <p className="mt-0.5 text-[11px] text-amber-700 dark:text-amber-300">
                0 counted without planting-site photo proof
              </p>
            )}
          </div>
          <div>
            <dt className="text-xs text-[var(--text-secondary)]">Distinct species</dt>
            <dd className="font-serif-display text-2xl font-bold">{profile.uniqueSpecies}</dd>
          </div>
          <div>
            <dt className="text-xs text-[var(--text-secondary)]">Planting streak</dt>
            <dd className="font-serif-display text-2xl font-bold">{profile.streakWeeks} wk</dd>
          </div>
        </dl>
      </div>

      {(profile.publicPlantings?.length || 0) > 0 && (
        <div className="space-y-4">
          <h3 className="font-serif-display text-xl font-bold">Public plantings &amp; growth stages</h3>
          {profile.publicPlantings!.map((item) => {
            const hasProof = item.hasPhotoProof !== false;
            const accepted = item.acceptedTrees ?? (hasProof ? item.treesCount : 0);
            return (
              <div
                key={item.id}
                className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5 space-y-3"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <h4 className="font-serif-display text-lg font-bold">
                      {item.speciesName} ({accepted} accepted)
                    </h4>
                    <p className="text-xs text-[var(--text-secondary)]">
                      Planted {item.plantingDate}
                      {item.locationName ? ` • ${item.locationName}` : ''}
                      {item.protectionType !== 'none'
                        ? ` • ${PROTECTION_LABELS[item.protectionType] || item.protectionType}`
                        : ''}
                    </p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <span
                      className={`rounded px-2.5 py-0.5 text-xs font-semibold ${
                        hasProof
                          ? 'bg-[#2E6F40]/15 text-[#2E6F40] dark:text-[#74C69D]'
                          : 'bg-amber-500/15 text-amber-800 dark:text-amber-300'
                      }`}
                    >
                      {hasProof ? 'Photo verified' : 'No photo proof • Shows 0 planted'}
                    </span>
                    <span className="rounded bg-[#2E6F40]/15 px-2.5 py-0.5 text-xs font-semibold text-[#2E6F40] dark:text-[#74C69D]">
                      Current stage: {PLANT_CONDITION_LABELS[item.condition] || item.condition}
                    </span>
                    <a
                      href={`/verify?tree=${encodeURIComponent(item.id)}`}
                      className="text-xs font-semibold text-[var(--accent-secondary)] underline"
                    >
                      Share link
                    </a>
                  </div>
                </div>

                <PublicStageTimeline
                  timeline={item.timeline}
                  plantingDate={item.plantingDate}
                  treesCount={item.treesCount}
                />
              </div>
            );
          })}
        </div>
      )}

      <p className="text-xs text-[var(--text-secondary)]">
        Powered by{' '}
        <a href={siteConfig.siteUrl} className="font-semibold text-[var(--accent-secondary)] underline">
          {siteConfig.brandName}
        </a>
        . Exact GPS coordinates and private records are never shown publicly.
      </p>
    </div>
  );
}

interface VerifiedCertData {
  code: string;
  recipientName: string;
  treeCount: number;
  speciesCount: number;
  issuedAt: string;
  organizationName: string | null;
}

interface VerifiedTreeData {
  id: string;
  speciesName: string;
  scientificName: string | null;
  treesCount: number;
  acceptedTrees?: number;
  hasPhotoProof?: boolean;
  photoCount?: number;
  condition: string;
  protectionType: string;
  siteStatus: string;
  plantingDate: string;
  replantedFromId: string | null;
  isPublic: boolean;
  latestStatus: string | null;
  latestCheckedAt: string | null;
  locationName: string | null;
  planterName: string | null;
  planterHandle: string | null;
  timeline?: PublicTimelineEntry[];
}

export function CertificateVerifier() {
  const [codeInput, setCodeInput] = useState('');
  const [cert, setCert] = useState<VerifiedCertData | null>(null);
  const [treeData, setTreeData] = useState<VerifiedTreeData | null>(null);
  const [checked, setChecked] = useState(false);
  const [treeChecked, setTreeChecked] = useState(false);
  const [loading, setLoading] = useState(false);

  async function lookupTree(treeId: string) {
    if (!treeId.trim() || !isSupabaseConfigured()) {
      setTreeChecked(true);
      setTreeData(null);
      return;
    }
    setLoading(true);
    setCert(null);
    setChecked(false);
    const { data, error } = await getSupabaseClient().rpc('get_public_planting', { p_id: treeId.trim() });
    setTreeData(error ? null : ((data as VerifiedTreeData) || null));
    setTreeChecked(true);
    setLoading(false);
  }

  async function lookup(rawInput: string) {
    const trimmed = rawInput.trim();
    if (!trimmed || !isSupabaseConfigured()) {
      setChecked(true);
      setCert(null);
      return;
    }
    if (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(trimmed)) {
      await lookupTree(trimmed);
      return;
    }
    setTreeChecked(false);
    setTreeData(null);
    setLoading(true);
    const { data } = await getSupabaseClient().rpc('verify_certificate', { p_code: trimmed });
    setCert((data as VerifiedCertData) || null);
    setChecked(true);
    setLoading(false);
  }

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const treeId = params.get('tree');
    if (treeId) {
      setCodeInput(treeId);
      lookupTree(treeId);
      return;
    }
    const segments = window.location.pathname.replace(/^\/+|\/+$/g, '').split('/');
    const initialCode = params.get('code') || (segments[0] === 'verify' && segments[1] ? segments[1] : '');
    if (initialCode) {
      setCodeInput(initialCode);
      lookup(initialCode);
    }
  }, []);

  return (
    <div className="space-y-6">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          lookup(codeInput);
        }}
        className="flex flex-wrap gap-3"
      >
        <input
          type="text"
          aria-label="Certificate code or tree site ID"
          placeholder="TQ-2026-XXXXXX or Tree Site UUID"
          value={codeInput}
          onChange={(e) => setCodeInput(e.target.value)}
          className="flex-1 rounded-md border border-[var(--border-color)] bg-[var(--bg-surface)] px-3 py-2 text-sm font-mono"
        />
        <button
          type="submit"
          disabled={loading}
          className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
        >
          {loading ? 'Checking...' : 'Verify record'}
        </button>
      </form>

      {checked && !cert && (
        <div role="status" className="rounded-xl border border-red-500/40 bg-red-500/10 p-5 text-sm">
          No matching certificate record was found for that code.
        </div>
      )}

      {treeChecked && !treeData && (
        <div role="status" className="rounded-xl border border-red-500/40 bg-red-500/10 p-5 text-sm">
          No active tree stake record was found for that QR tag.
        </div>
      )}

      {cert && (
        <div className="rounded-xl border border-[#2E6F40] bg-[var(--bg-surface)] p-6 space-y-3">
          <p className="text-xs font-semibold uppercase tracking-wider text-[#2E6F40] dark:text-[#74C69D]">
            Verified Treequill Certificate
          </p>
          <h2 className="font-serif-display text-2xl font-bold">{cert.recipientName}</h2>
          {cert.organizationName && (
            <p className="text-sm font-medium text-[var(--accent-warm)]">{cert.organizationName}</p>
          )}
          <p className="text-sm text-[var(--text-secondary)]">
            Recorded <strong>{cert.treeCount.toLocaleString()}</strong> trees across{' '}
            <strong>{cert.speciesCount}</strong> distinct species.
          </p>
          <p className="text-xs text-[var(--text-secondary)]">
            Code: <span className="font-mono">{cert.code}</span> • Issued{' '}
            {new Date(cert.issuedAt).toLocaleDateString()}
          </p>
        </div>
      )}

      {treeData && (
        <div className="rounded-xl border-2 border-[#2E6F40] bg-[var(--bg-surface)] p-6 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs font-semibold uppercase tracking-wider text-[#2E6F40] dark:text-[#74C69D]">
              Protected Treequill Planting Site
            </p>
            <span className="rounded bg-[var(--bg-subtle)] px-2.5 py-0.5 text-xs font-semibold capitalize">
              {SITE_STATUS_LABELS[treeData.siteStatus] || treeData.siteStatus}
            </span>
          </div>

          <div>
            <h2 className="font-serif-display text-2xl font-bold">{treeData.speciesName}</h2>
            {treeData.scientificName && (
              <p className="text-sm italic text-[var(--text-secondary)]">{treeData.scientificName}</p>
            )}
          </div>

          <dl className="grid grid-cols-2 gap-3 border-y border-[var(--border-color)] py-3 text-sm">
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Planted date</dt>
              <dd className="font-semibold">{treeData.plantingDate}</dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Accepted trees (photo proof)</dt>
              <dd className="font-semibold">
                {treeData.hasPhotoProof === false ? 0 : (treeData.acceptedTrees ?? treeData.treesCount)}
                {treeData.hasPhotoProof === false && (
                  <span className="ml-1.5 text-xs font-normal text-amber-700 dark:text-amber-300">
                    (unverified — 0 counted without photo)
                  </span>
                )}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Protection guard</dt>
              <dd className="font-semibold">
                {PROTECTION_LABELS[treeData.protectionType] || treeData.protectionType}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Current growth stage</dt>
              <dd className="font-semibold">
                {PLANT_CONDITION_LABELS[treeData.condition] || treeData.condition}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Latest check-in</dt>
              <dd className="font-semibold capitalize">
                {treeData.latestStatus
                  ? `${CHECKIN_STATUS_LABELS[treeData.latestStatus] || treeData.latestStatus} (${treeData.latestCheckedAt})`
                  : 'Initial planting logged'}
              </dd>
            </div>
          </dl>

          <div className="space-y-2">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-[var(--text-secondary)]">
              Stage-by-stage growth timeline
            </h3>
            <PublicStageTimeline
              timeline={treeData.timeline}
              plantingDate={treeData.plantingDate}
              treesCount={treeData.treesCount}
            />
          </div>

          {treeData.replantedFromId && (
            <p className="rounded-md bg-[var(--bg-subtle)] px-3 py-2 text-xs text-[var(--text-secondary)]">
              This is a documented replant replacing an earlier lost sapling at this site.
            </p>
          )}

          {treeData.isPublic ? (
            <div className="text-xs text-[var(--text-secondary)] space-y-1">
              {treeData.locationName && (
                <p>
                  Site: <strong className="text-[var(--text-primary)]">{treeData.locationName}</strong>
                </p>
              )}
              {treeData.planterName && (
                <p>
                  Caretaker:{' '}
                  {treeData.planterHandle ? (
                    <a
                      href={`/u?handle=${encodeURIComponent(treeData.planterHandle)}`}
                      className="font-semibold text-[var(--accent-secondary)] underline"
                    >
                      {treeData.planterName}
                    </a>
                  ) : (
                    <strong>{treeData.planterName}</strong>
                  )}
                </p>
              )}
            </div>
          ) : (
            <p className="text-xs text-[var(--text-secondary)]">
              Personal details and exact coordinates are kept private by the grower. Please do not cut or disturb this sapling.
            </p>
          )}
        </div>
      )}
    </div>
  );
}

interface LeaderboardRow {
  username: string;
  display_name: string;
  location: string | null;
  total_trees: number;
  unique_species: number;
  streak_weeks: number;
}

interface CommunityFeedEvent {
  event_id: string;
  event_type: 'stage_update' | 'planted';
  planting_id: string;
  username: string;
  display_name: string;
  species_name: string;
  trees_count: number;
  has_photo_proof?: boolean;
  planting_date: string;
  current_stage: string;
  stage_at_event: string;
  status: string | null;
  survived_count: number;
  height_cm: number | null;
  loss_cause: string | null;
  protection_type: string;
  site_status: string;
  location_name: string | null;
  notes: string | null;
  event_date: string;
}

export function LeaderboardView() {
  const [rows, setRows] = useState<LeaderboardRow[]>([]);
  const [feed, setFeed] = useState<CommunityFeedEvent[]>([]);
  const [feedFilter, setFeedFilter] = useState<'all' | 'stage_update' | 'planted'>('all');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!isSupabaseConfigured()) {
      setLoading(false);
      return;
    }
    const supabase = getSupabaseClient();
    Promise.all([
      supabase.rpc('get_community_growth_feed', { p_limit: 24, p_offset: 0 }),
      supabase.rpc('get_public_leaderboard', { p_limit: 25, p_offset: 0 })
    ]).then(([feedRes, lbRes]) => {
      if (!feedRes.error) setFeed((feedRes.data || []) as CommunityFeedEvent[]);
      if (!lbRes.error) setRows((lbRes.data || []) as LeaderboardRow[]);
      setLoading(false);
    });
  }, []);

  if (loading) return <p className="text-sm text-[var(--text-secondary)]">Loading community growth feed...</p>;

  const visibleFeed =
    feedFilter === 'all' ? feed : feed.filter((item) => item.event_type === feedFilter);

  return (
    <div className="space-y-10">
      <section className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-serif-display text-2xl font-bold">Live community growth journal</h2>
            <p className="text-xs text-[var(--text-secondary)]">
              Stage-by-stage growth updates shared publicly by opted-in planters. Want yours listed? Enable Public Profile in Settings and mark a planting public.
            </p>
          </div>
          <div className="flex flex-wrap gap-1.5 text-xs">
            {(
              [
                ['all', 'All updates'],
                ['stage_update', 'Stage updates'],
                ['planted', 'New plantings']
              ] as const
            ).map(([val, label]) => (
              <button
                key={val}
                type="button"
                onClick={() => setFeedFilter(val)}
                className={`rounded-md px-3 py-1.5 font-medium border ${
                  feedFilter === val
                    ? 'border-[#163020] bg-[#163020] text-white dark:border-[#52b788] dark:bg-[#52b788] dark:text-[#0f1a13]'
                    : 'border-[var(--border-color)] hover:bg-[var(--bg-subtle)]'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        {visibleFeed.length === 0 ? (
          <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 text-sm text-[var(--text-secondary)]">
            No public growth updates match this filter yet. Enable your public profile in Settings and tick &ldquo;Share on Community Feed&rdquo; on a planting to inspire other growers.
          </div>
        ) : (
          <div className="grid gap-4 md:grid-cols-2">
            {visibleFeed.map((ev) => (
              <article
                key={`${ev.event_type}-${ev.event_id}`}
                className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5 space-y-2.5 text-sm"
              >
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                  <a
                    href={`/u?handle=${encodeURIComponent(ev.username)}`}
                    className="font-semibold text-[var(--accent-secondary)] underline"
                  >
                    {ev.display_name} (@{ev.username})
                  </a>
                  <span className="text-[var(--text-secondary)]">{ev.event_date}</span>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <h3 className="font-serif-display text-lg font-bold">
                    {ev.species_name} ({ev.has_photo_proof === false ? 0 : ev.trees_count} accepted)
                  </h3>
                  <span
                    className={`rounded px-2 py-0.5 text-xs font-semibold ${
                      ev.has_photo_proof === false
                        ? 'bg-amber-500/15 text-amber-800 dark:text-amber-300'
                        : 'bg-[#2E6F40]/15 text-[#2E6F40] dark:text-[#74C69D]'
                    }`}
                  >
                    {ev.has_photo_proof === false ? 'No photo proof • Shows 0' : 'Photo verified'}
                  </span>
                  <span className="rounded bg-[#2E6F40]/15 px-2 py-0.5 text-xs font-semibold text-[#2E6F40] dark:text-[#74C69D]">
                    {ev.event_type === 'planted' ? 'Planted: ' : 'Stage: '}
                    {PLANT_CONDITION_LABELS[ev.stage_at_event] || ev.stage_at_event}
                  </span>
                  {ev.status && (
                    <span className="rounded bg-[var(--bg-subtle)] px-2 py-0.5 text-xs font-medium capitalize">
                      {CHECKIN_STATUS_LABELS[ev.status] || ev.status}
                    </span>
                  )}
                </div>

                <div className="flex flex-wrap gap-2 text-xs text-[var(--text-secondary)]">
                  <span>Survived: {ev.survived_count}/{ev.trees_count}</span>
                  {ev.height_cm !== null && ev.height_cm !== undefined && <span>• Height: {ev.height_cm} cm</span>}
                  {ev.protection_type !== 'none' && (
                    <span>• Guard: {PROTECTION_LABELS[ev.protection_type] || ev.protection_type}</span>
                  )}
                  {ev.location_name && <span>• {ev.location_name}</span>}
                </div>

                {ev.loss_cause && (
                  <p className="text-xs font-medium text-amber-700 dark:text-amber-300">
                    Incident cause: {LOSS_CAUSE_LABELS[ev.loss_cause] || ev.loss_cause}
                  </p>
                )}

                {ev.notes && <p className="text-sm text-[var(--text-secondary)]">{ev.notes}</p>}

                <div className="pt-1">
                  <a
                    href={`/verify?tree=${encodeURIComponent(ev.planting_id)}`}
                    className="text-xs font-semibold text-[var(--accent-secondary)] underline"
                  >
                    View full growth timeline &rarr;
                  </a>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>

      <section className="space-y-4">
        <h2 className="font-serif-display text-2xl font-bold">Opt-in planter leaderboard</h2>
        {rows.length === 0 ? (
          <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 text-sm text-[var(--text-secondary)]">
            No opted-in public planters yet. Enable your public profile in Account Settings to appear here.
          </div>
        ) : (
          <div className="overflow-x-auto rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)]">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-[var(--border-color)] bg-[var(--bg-subtle)] text-xs text-[var(--text-secondary)]">
                  <th className="p-3">#</th>
                  <th className="p-3">Planter</th>
                  <th className="p-3">Location</th>
                  <th className="p-3">Planted (Photo-Verified)</th>
                  <th className="p-3">Species</th>
                  <th className="p-3">Streak</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border-color)]">
                {rows.map((r, i) => {
                  const verifiedCount = Number(r.total_trees) || 0;
                  return (
                    <tr key={r.username}>
                      <td className="p-3 font-semibold">{i + 1}</td>
                      <td className="p-3">
                        <a
                          href={`/u?handle=${encodeURIComponent(r.username)}`}
                          className="font-semibold text-[var(--accent-secondary)] underline"
                        >
                          {r.display_name}
                        </a>
                      </td>
                      <td className="p-3 text-[var(--text-secondary)]">{r.location || '—'}</td>
                      <td className="p-3 font-semibold">
                        <span>{verifiedCount.toLocaleString()}</span>
                        {verifiedCount === 0 && (
                          <span className="ml-2 rounded bg-amber-500/15 px-2 py-0.5 text-[11px] font-medium text-amber-800 dark:text-amber-300">
                            0 planted (no photo proof)
                          </span>
                        )}
                      </td>
                      <td className="p-3">{r.unique_species}</td>
                      <td className="p-3">{r.streak_weeks} wk</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
