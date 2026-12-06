import { useEffect, useState } from 'react';
import { getSupabaseClient, isSupabaseConfigured } from '@/lib/supabase';
import { PROTECTION_LABELS, SITE_STATUS_LABELS } from '@/lib/validation/schemas';
import { siteConfig } from '@/config/site';

interface PublicProfileData {
  username: string;
  displayName: string | null;
  bio: string | null;
  location: string | null;
  streakWeeks: number;
  joinedAt: string;
  totalTrees: number;
  uniqueSpecies: number;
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
            <dt className="text-xs text-[var(--text-secondary)]">Public trees</dt>
            <dd className="font-serif-display text-2xl font-bold">{profile.totalTrees.toLocaleString()}</dd>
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
              <dt className="text-xs text-[var(--text-secondary)]">Trees at spot</dt>
              <dd className="font-semibold">{treeData.treesCount}</dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Protection guard</dt>
              <dd className="font-semibold">
                {PROTECTION_LABELS[treeData.protectionType] || treeData.protectionType}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-[var(--text-secondary)]">Latest check-in</dt>
              <dd className="font-semibold capitalize">
                {treeData.latestStatus
                  ? `${treeData.latestStatus} (${treeData.latestCheckedAt})`
                  : 'Initial planting logged'}
              </dd>
            </div>
          </dl>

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

export function LeaderboardView() {
  const [rows, setRows] = useState<LeaderboardRow[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!isSupabaseConfigured()) {
      setLoading(false);
      return;
    }
    getSupabaseClient()
      .rpc('get_public_leaderboard', { p_limit: 25, p_offset: 0 })
      .then(({ data }) => {
        setRows((data || []) as LeaderboardRow[]);
        setLoading(false);
      });
  }, []);

  if (loading) return <p className="text-sm text-[var(--text-secondary)]">Loading opt-in community leaderboard...</p>;

  if (rows.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 text-sm text-[var(--text-secondary)]">
        No opted-in public planters yet. Enable your public profile in Account Settings to appear here.
      </div>
    );
  }

  return (
    <div className="overflow-x-auto rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)]">
      <table className="w-full text-left text-sm">
        <thead>
          <tr className="border-b border-[var(--border-color)] bg-[var(--bg-subtle)] text-xs text-[var(--text-secondary)]">
            <th className="p-3">#</th>
            <th className="p-3">Planter</th>
            <th className="p-3">Location</th>
            <th className="p-3">Public Trees</th>
            <th className="p-3">Species</th>
            <th className="p-3">Streak</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--border-color)]">
          {rows.map((r, i) => (
            <tr key={r.username}>
              <td className="p-3 font-semibold">{i + 1}</td>
              <td className="p-3">
                <a href={`/u/${r.username}`} className="font-semibold text-[var(--accent-secondary)] underline">
                  {r.display_name}
                </a>
              </td>
              <td className="p-3 text-[var(--text-secondary)]">{r.location || '—'}</td>
              <td className="p-3 font-semibold">{Number(r.total_trees).toLocaleString()}</td>
              <td className="p-3">{r.unique_species}</td>
              <td className="p-3">{r.streak_weeks} wk</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
