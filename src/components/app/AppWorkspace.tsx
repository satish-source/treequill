import { Suspense, lazy, useEffect, useRef, useState } from 'react';
import {
  getEffectivePlan,
  getSupabaseClient,
  isSupabaseConfigured,
  resolveActiveSession,
  type PlantingRecordRow,
  type ProfileRow,
  type SpeciesRow,
  type SubscriptionRow
} from '@/lib/supabase';
import { toSafeErrorMessage } from '@/lib/errors';
import { buildPlantingsCsv, triggerFileDownload } from '@/lib/csv';
import { PROTECTION_LABELS, SITE_STATUS_LABELS } from '@/lib/validation/schemas';
import type { UserAnalyticsData } from '@/components/charts/AnalyticsCharts';
import { PlantingFormModal } from './PlantingFormModal';
import { GrowthCheckInsModal } from './GrowthCheckInsModal';
import { RemindersPanel } from './RemindersPanel';
import { CertificatesPanel } from './CertificatesPanel';
import { BillingPanel } from './BillingPanel';
import { OrgPanel } from './OrgPanel';
import { SettingsPanel } from './SettingsPanel';
import { AdminPanel } from './AdminPanel';
import { OfflineSyncBar } from '@/components/pwa/OfflineSyncBar';

const AnalyticsCharts = lazy(() =>
  import('@/components/charts/AnalyticsCharts').then((m) => ({ default: m.AnalyticsCharts }))
);
const LeafletMap = lazy(() =>
  import('@/components/map/LeafletMap').then((m) => ({ default: m.LeafletMap }))
);

export type WorkspaceTab =
  | 'dashboard'
  | 'plantings'
  | 'map'
  | 'analytics'
  | 'reminders'
  | 'certificates'
  | 'org'
  | 'billing'
  | 'settings'
  | 'admin'
  | 'checkout-result';

const PAGE_SIZE = 12;

export function AppWorkspace({ initialTab = 'dashboard' }: { initialTab?: WorkspaceTab }) {
  const [tab, setTab] = useState<WorkspaceTab>(initialTab);
  const [loading, setLoading] = useState(true);
  const [userId, setUserId] = useState<string>('');
  const [userEmail, setUserEmail] = useState<string>('');
  const [profile, setProfile] = useState<ProfileRow | null>(null);
  const [subscription, setSubscription] = useState<SubscriptionRow | null>(null);
  const [speciesList, setSpeciesList] = useState<SpeciesRow[]>([]);
  const [plantings, setPlantings] = useState<PlantingRecordRow[]>([]);
  const [totalCount, setTotalCount] = useState(0);
  const [page, setPage] = useState(0);
  const [searchQuery, setSearchQuery] = useState('');
  const [conditionFilter, setConditionFilter] = useState('');
  const [siteStatusFilter, setSiteStatusFilter] = useState('all');
  const [analytics, setAnalytics] = useState<UserAnalyticsData | null>(null);

  const [showPlantForm, setShowPlantForm] = useState(false);
  const [editingRecord, setEditingRecord] = useState<PlantingRecordRow | null>(null);
  const [replantSource, setReplantSource] = useState<PlantingRecordRow | null>(null);
  const [checkInRecord, setCheckInRecord] = useState<PlantingRecordRow | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const explicitSignOutRef = useRef(false);

  const configured = isSupabaseConfigured();

  async function loadWorkspaceData(
    uid: string,
    pageNum = page,
    search = searchQuery,
    cond = conditionFilter,
    siteStat = siteStatusFilter,
    fallbackEmail = userEmail
  ) {
    const supabase = getSupabaseClient();
    const from = pageNum * PAGE_SIZE;
    const to = from + PAGE_SIZE - 1;

    const buildPlantingQuery = () => {
      let query = supabase
        .from('plantings')
        .select('*, species(*), planting_photos(*)', { count: 'exact' })
        .eq('user_id', uid)
        .is('organization_id', null)
        .is('deleted_at', null)
        .order('planting_date', { ascending: false })
        .range(from, to);

      if (cond) query = query.eq('condition', cond);
      if (siteStat && siteStat !== 'all') query = query.eq('site_status', siteStat);
      if (search.trim()) {
        const term = `%${search.trim()}%`;
        query = query.or(`location_name.ilike.${term},custom_species_name.ilike.${term},notes.ilike.${term}`);
      }
      return query;
    };

    const runBatch = () =>
      Promise.all([
        supabase.from('profiles').select('*').eq('id', uid).maybeSingle(),
        supabase.from('subscriptions').select('*').eq('user_id', uid).maybeSingle(),
        supabase.from('species').select('*').order('common_name', { ascending: true }),
        buildPlantingQuery(),
        supabase.rpc('get_user_analytics')
      ]);

    let [profileRes, subRes, speciesRes, listRes, analyticsRes] = await runBatch();

    if (profileRes.error && /jwt|token|401|auth/i.test(profileRes.error.message || '')) {
      const refreshed = await supabase.auth.refreshSession();
      if (refreshed.data.session) {
        [profileRes, subRes, speciesRes, listRes, analyticsRes] = await runBatch();
      }
    }

    if (profileRes.data) {
      setProfile(profileRes.data as ProfileRow);
    } else if (!profileRes.error) {
      const emailPrefix = (fallbackEmail || '').split('@')[0] || 'planter';
      const safeName = emailPrefix.toLowerCase().replace(/[^a-z0-9_-]/g, '') || 'planter';
      setProfile({
        id: uid,
        username: safeName.slice(0, 20),
        display_name: emailPrefix,
        role: 'user',
        bio: null,
        location: null,
        is_profile_public: false,
        streak_weeks: 0,
        last_planted_at: null,
        is_banned: false,
        created_at: new Date().toISOString()
      });
    } else {
      setError(toSafeErrorMessage(profileRes.error));
    }

    if (subRes.data) setSubscription(subRes.data as SubscriptionRow);
    if (speciesRes.data) setSpeciesList(speciesRes.data as SpeciesRow[]);
    if (listRes.data) setPlantings(listRes.data as PlantingRecordRow[]);
    setTotalCount(listRes.count || 0);
    if (analyticsRes.data) setAnalytics(analyticsRes.data as UserAnalyticsData);
  }

  useEffect(() => {
    if (!configured) {
      setLoading(false);
      return;
    }

    let active = true;
    const supabase = getSupabaseClient();
    const { data: authSub } = supabase.auth.onAuthStateChange(async (event, session) => {
      if (!active) return;
      if (event === 'SIGNED_OUT' && !session) {
        if (explicitSignOutRef.current) {
          window.location.replace('/');
          return;
        }
        const recovered = await resolveActiveSession();
        if (active && !recovered) {
          window.location.replace('/login');
        }
        return;
      }
      if (session) {
        setUserId(session.user.id);
        setUserEmail(session.user.email || '');
      }
    });

    const validTabs: WorkspaceTab[] = [
      'dashboard',
      'plantings',
      'map',
      'analytics',
      'reminders',
      'certificates',
      'org',
      'billing',
      'settings',
      'admin',
      'checkout-result'
    ];
    const handlePopState = () => {
      const seg = window.location.pathname.replace(/^\/+|\/+$/g, '').split('/')[1] as WorkspaceTab | undefined;
      setTab(seg && validTabs.includes(seg) ? seg : 'dashboard');
    };
    window.addEventListener('popstate', handlePopState);

    resolveActiveSession().then(async (session) => {
      if (!active) return;
      if (!session) {
        window.location.replace('/login');
        return;
      }
      const u = session.user;
      setUserId(u.id);
      setUserEmail(u.email || '');
      try {
        await loadWorkspaceData(u.id, page, searchQuery, conditionFilter, siteStatusFilter, u.email || '');
      } catch (err) {
        if (active) setError(toSafeErrorMessage(err));
      } finally {
        if (active) setLoading(false);
      }
    });

    return () => {
      active = false;
      authSub.subscription.unsubscribe();
      window.removeEventListener('popstate', handlePopState);
    };
  }, [configured]);

  useEffect(() => {
    if (!userId) return;
    loadWorkspaceData(userId, page, searchQuery, conditionFilter, siteStatusFilter);
  }, [page, conditionFilter, siteStatusFilter]);

  function switchTab(next: WorkspaceTab) {
    setTab(next);
    const nextPath = next === 'dashboard' ? '/app' : `/app/${next}`;
    window.history.pushState({}, '', nextPath);
  }

  async function handleSoftDelete(id: string) {
    if (!confirm('Remove this planting record?')) return;
    const { error: delErr } = await getSupabaseClient()
      .from('plantings')
      .update({ deleted_at: new Date().toISOString() })
      .eq('id', id);

    if (delErr) setError(toSafeErrorMessage(delErr));
    else {
      setToast('Planting record removed.');
      await loadWorkspaceData(userId);
    }
  }

  async function handleExportCsv() {
    if (plan === 'free') {
      setError('CSV export requires a Pro or Team plan.');
      return;
    }
    const { data, error: expErr } = await getSupabaseClient()
      .from('plantings')
      .select('*, species(*)')
      .eq('user_id', userId)
      .is('deleted_at', null)
      .order('planting_date', { ascending: false })
      .limit(5000);

    if (expErr) {
      setError(toSafeErrorMessage(expErr));
      return;
    }
    const csv = buildPlantingsCsv((data || []) as PlantingRecordRow[]);
    triggerFileDownload(`treequill-plantings-${new Date().toISOString().slice(0, 10)}.csv`, csv, 'text/csv;charset=utf-8');
  }

  async function handleDownloadTreeTag(record: PlantingRecordRow) {
    try {
      const { generateTreeTagPdfBytes, downloadPdfBytes } = await import('@/lib/pdf');
      const speciesName = record.species?.common_name ?? record.custom_species_name ?? 'Tree Sapling';
      const protectionKey = record.protection_type ?? 'none';
      const bytes = await generateTreeTagPdfBytes({
        plantingId: record.id,
        speciesName,
        scientificName: record.species?.scientific_name ?? null,
        treesCount: record.trees_count,
        plantingDate: record.planting_date,
        protectionLabel: PROTECTION_LABELS[protectionKey] || protectionKey,
        locationName: record.location_name
      });
      const safeSlug = speciesName.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 24) || 'tree';
      downloadPdfBytes(`treequill-qr-tag-${safeSlug}.pdf`, bytes);
      setToast('QR stake tag PDF downloaded. Print and place it beside your protected sapling.');
    } catch (err) {
      setError(toSafeErrorMessage(err));
    }
  }

  async function handleSignOut() {
    explicitSignOutRef.current = true;
    await getSupabaseClient().auth.signOut();
    window.location.replace('/');
  }

  if (!configured) {
    return (
      <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 p-6 text-sm space-y-2">
        <h1 className="font-serif-display text-xl font-bold">Connect Supabase to unlock your workspace</h1>
        <p className="text-[var(--text-secondary)]">
          Copy <code className="font-mono">.env.example</code> to <code className="font-mono">.env</code> and set{' '}
          <code className="font-mono">PUBLIC_SUPABASE_URL</code> + <code className="font-mono">PUBLIC_SUPABASE_ANON_KEY</code>.
        </p>
      </div>
    );
  }

  if (loading) {
    return <p className="text-sm text-[var(--text-secondary)] py-12">Loading your Treequill workspace...</p>;
  }

  if (!profile) {
    return (
      <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 p-6 text-sm space-y-3">
        <h1 className="font-serif-display text-xl font-bold">Workspace session could not load your profile</h1>
        <p className="text-[var(--text-secondary)]">
          {error || 'Please check your connection and retry loading your workspace.'}
        </p>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={async () => {
              setLoading(true);
              setError(null);
              try {
                await loadWorkspaceData(userId);
              } catch (err) {
                setError(toSafeErrorMessage(err));
              } finally {
                setLoading(false);
              }
            }}
            className="rounded-md bg-[#163020] px-4 py-2 text-xs font-semibold text-white"
          >
            Retry loading dashboard
          </button>
          <button
            type="button"
            onClick={handleSignOut}
            className="rounded-md border border-[var(--border-color)] px-4 py-2 text-xs font-semibold"
          >
            Sign out
          </button>
        </div>
      </div>
    );
  }

  const plan = getEffectivePlan(subscription);
  const launchPassEnds =
    plan !== 'free' &&
    subscription?.status === 'trialing' &&
    subscription.current_period_end
      ? new Date(subscription.current_period_end).toLocaleDateString()
      : null;
  const navTabs: Array<{ id: WorkspaceTab; label: string }> = [
    { id: 'dashboard', label: 'Overview' },
    { id: 'plantings', label: 'Plantings' },
    { id: 'map', label: 'Map' },
    { id: 'analytics', label: 'Analytics' },
    { id: 'reminders', label: 'Reminders' },
    { id: 'certificates', label: 'Certificates' },
    { id: 'org', label: 'Teams' },
    { id: 'billing', label: 'Billing' },
    { id: 'settings', label: 'Settings' }
  ];
  if (profile.role === 'admin') navTabs.push({ id: 'admin', label: 'Admin' });

  return (
    <div className="space-y-6">
      <OfflineSyncBar onSynced={() => loadWorkspaceData(userId)} />

      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[var(--border-color)] pb-4">
        <div>
          <h1 className="font-serif-display text-2xl font-bold">
            {profile.display_name || profile.username}
          </h1>
          <p className="text-xs text-[var(--text-secondary)]">
            Plan: <span className="uppercase font-semibold">{plan}</span>
            {launchPassEnds && ` (Free Launch Pass ends ${launchPassEnds})`}
            {plan === 'free' && ` (${analytics?.totalTrees ?? 0} / 25 trees used)`} • Streak: {profile.streak_weeks} week(s)
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => {
              setEditingRecord(null);
              setReplantSource(null);
              setShowPlantForm(true);
            }}
            className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
          >
            + Record planting
          </button>
          <button
            type="button"
            onClick={handleSignOut}
            className="rounded-md border border-[var(--border-color)] px-3 py-2 text-xs font-semibold hover:bg-[var(--bg-subtle)]"
          >
            Sign out
          </button>
        </div>
      </div>

      <nav aria-label="Workspace sections" className="flex flex-wrap gap-1.5 border-b border-[var(--border-color)] pb-3">
        {navTabs.map((item) => (
          <button
            key={item.id}
            type="button"
            onClick={() => switchTab(item.id)}
            className={`rounded-md px-3 py-1.5 text-sm font-medium transition-colors ${
              tab === item.id
                ? 'bg-[#163020] text-white dark:bg-[#52b788] dark:text-[#0f1a13]'
                : 'text-[var(--text-secondary)] hover:bg-[var(--bg-subtle)]'
            }`}
          >
            {item.label}
          </button>
        ))}
      </nav>

      {toast && (
        <div role="status" className="rounded-md border border-[#2E6F40]/40 bg-[#2E6F40]/10 px-4 py-2.5 text-sm flex justify-between">
          <span>{toast}</span>
          <button type="button" onClick={() => setToast(null)} className="text-xs underline">
            Dismiss
          </button>
        </div>
      )}
      {error && (
        <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 px-4 py-2.5 text-sm text-red-700 dark:text-red-300 flex justify-between">
          <span>{error}</span>
          <button type="button" onClick={() => setError(null)} className="text-xs underline">
            Dismiss
          </button>
        </div>
      )}

      {tab === 'checkout-result' && (
        <div className="rounded-xl border border-[#2E6F40]/40 bg-[#2E6F40]/10 p-6 space-y-2 text-sm">
          <h2 className="font-serif-display text-xl font-bold">Checkout completed</h2>
          <p className="text-[var(--text-secondary)]">
            Your payment is confirmed. Supabase updates your plan automatically as soon as the Stripe webhook processes (usually within seconds).
          </p>
          <button
            type="button"
            onClick={() => {
              loadWorkspaceData(userId);
              switchTab('billing');
            }}
            className="mt-2 rounded bg-[#163020] px-4 py-2 text-xs font-semibold text-white"
          >
            Check billing status
          </button>
        </div>
      )}

      {(tab === 'dashboard' || tab === 'plantings') && (
        <div className="space-y-6">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Planted &amp; Accepted Trees</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{(analytics?.totalTrees ?? 0).toLocaleString()}</p>
              {(analytics?.unverifiedTrees ?? 0) > 0 && (
                <p className="mt-0.5 text-[11px] font-medium text-amber-700 dark:text-amber-300">
                  {analytics?.unverifiedTrees} logged without proof photo (showing 0 planted)
                </p>
              )}
              {(analytics?.totalLostTrees ?? 0) > 0 && (
                <p className="mt-0.5 text-[11px] text-[var(--text-secondary)]">
                  {analytics?.totalLostTrees} archived lost / replanted
                </p>
              )}
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Verified Plantings</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{analytics?.totalRecords ?? 0}</p>
              {(analytics?.unverifiedRecords ?? 0) > 0 && (
                <p className="mt-0.5 text-[11px] text-amber-700 dark:text-amber-300">
                  {analytics?.unverifiedRecords} missing proof photo
                </p>
              )}
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Distinct Species</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{analytics?.uniqueSpecies ?? 0}</p>
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Checked Survival Rate</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">
                {analytics?.checkedSurvivalRate !== null && analytics?.checkedSurvivalRate !== undefined
                  ? `${analytics.checkedSurvivalRate}%`
                  : '—'}
              </p>
            </div>
          </div>

          {tab === 'dashboard' && (
            <div>
              <h2 className="font-serif-display text-lg font-bold mb-3">Planting sites map</h2>
              <Suspense fallback={<div className="h-72 rounded-xl border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4 text-xs">Loading map...</div>}>
                <LeafletMap
                  records={
                    siteStatusFilter === 'all'
                      ? plantings.filter((p) => (p.site_status ?? 'active') === 'active')
                      : plantings
                  }
                  heightClass="h-72"
                />
              </Suspense>
            </div>
          )}

          <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="font-serif-display text-lg font-bold">Planting log ({totalCount})</h2>
              <div className="flex flex-wrap items-center gap-2">
                <input
                  type="search"
                  placeholder="Search location or notes..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      loadWorkspaceData(userId, 0, searchQuery, conditionFilter, siteStatusFilter);
                    }
                  }}
                  className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-sm"
                />
                <select
                  aria-label="Filter by condition"
                  value={conditionFilter}
                  onChange={(e) => {
                    setPage(0);
                    setConditionFilter(e.target.value);
                  }}
                  className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                >
                  <option value="">All stages</option>
                  <option value="seed">Seed</option>
                  <option value="seedling">Seedling</option>
                  <option value="sapling">Sapling</option>
                  <option value="young_tree">Young Tree</option>
                  <option value="mature_tree">Mature Tree</option>
                </select>
                <select
                  aria-label="Filter by site status"
                  value={siteStatusFilter}
                  onChange={(e) => {
                    setPage(0);
                    setSiteStatusFilter(e.target.value);
                  }}
                  className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                >
                  <option value="all">All site statuses</option>
                  <option value="active">Active spots</option>
                  <option value="lost_archived">Archived losses</option>
                  <option value="replanted">Replanted</option>
                </select>
                <button
                  type="button"
                  onClick={() => loadWorkspaceData(userId, 0, searchQuery, conditionFilter, siteStatusFilter)}
                  className="rounded-md border border-[var(--border-color)] px-3 py-1.5 text-xs font-semibold"
                >
                  Apply
                </button>
                <button
                  type="button"
                  onClick={handleExportCsv}
                  className="rounded-md border border-[var(--border-color)] px-3 py-1.5 text-xs font-semibold"
                >
                  Export CSV
                </button>
              </div>
            </div>

            {plantings.length === 0 ? (
              <p className="py-8 text-center text-sm text-[var(--text-secondary)]">
                No planting records match your current view. Click "+ Record planting" to log your first tree.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead>
                    <tr className="border-b border-[var(--border-color)] text-xs text-[var(--text-secondary)]">
                      <th className="py-2 pr-4">Species &amp; guard</th>
                      <th className="py-2 pr-4">Trees</th>
                      <th className="py-2 pr-4">Stage</th>
                      <th className="py-2 pr-4">Site</th>
                      <th className="py-2 pr-4">Date</th>
                      <th className="py-2 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[var(--border-color)]">
                    {plantings.map((r) => {
                      const guardKey = r.protection_type ?? 'none';
                      const siteStatusKey = r.site_status ?? 'active';
                      const hasPhotoProof = (r.planting_photos?.length || 0) > 0;
                      const acceptedCount = hasPhotoProof && siteStatusKey === 'active' ? r.trees_count : 0;
                      return (
                        <tr key={r.id}>
                          <td className="py-3 pr-4">
                            <div className="font-semibold">
                              {r.species?.common_name ?? r.custom_species_name ?? 'Other'}
                              {hasPhotoProof && (
                                <button
                                  type="button"
                                  onClick={() => setCheckInRecord(r)}
                                  className="ml-2 text-xs font-normal text-[var(--accent-secondary)] underline"
                                >
                                  ({r.planting_photos?.length} photo{r.planting_photos?.length === 1 ? '' : 's'})
                                </button>
                              )}
                            </div>
                            <div className="mt-1 flex flex-wrap gap-1.5 text-[11px]">
                              {hasPhotoProof ? (
                                <span className="rounded bg-[#2E6F40]/15 px-1.5 py-0.5 font-semibold text-[#2E6F40] dark:text-[#74C69D]">
                                  Accepted (Photo proof)
                                </span>
                              ) : (
                                <span className="rounded bg-amber-500/15 px-1.5 py-0.5 font-semibold text-amber-800 dark:text-amber-300">
                                  No photo proof • Shows 0 planted
                                </span>
                              )}
                              {guardKey !== 'none' && (
                                <span className="rounded bg-[#2E6F40]/15 px-1.5 py-0.5 font-medium text-[#2E6F40] dark:text-[#74C69D]">
                                  {PROTECTION_LABELS[guardKey] || guardKey}
                                </span>
                              )}
                              {r.replanted_from_id && (
                                <span className="rounded bg-sky-500/15 px-1.5 py-0.5 font-medium text-sky-700 dark:text-sky-300">
                                  Replanted spot
                                </span>
                              )}
                              {siteStatusKey !== 'active' && (
                                <span className="rounded bg-amber-500/15 px-1.5 py-0.5 font-medium text-amber-800 dark:text-amber-300">
                                  {SITE_STATUS_LABELS[siteStatusKey] || siteStatusKey}
                                </span>
                              )}
                            </div>
                          </td>
                          <td className="py-3 pr-4">
                            <span className="font-semibold">{acceptedCount}</span>
                            {!hasPhotoProof && (
                              <span className="block text-[11px] text-amber-700 dark:text-amber-300">
                                {r.trees_count} logged without photo
                              </span>
                            )}
                          </td>
                          <td className="py-3 pr-4 capitalize">{r.condition.replace('_', ' ')}</td>
                          <td className="py-3 pr-4 text-[var(--text-secondary)]">
                            {r.location_name || `${r.latitude.toFixed(2)}, ${r.longitude.toFixed(2)}`}
                          </td>
                          <td className="py-3 pr-4 text-xs text-[var(--text-secondary)]">{r.planting_date}</td>
                          <td className="py-3 text-right space-x-2 whitespace-nowrap">
                            {!hasPhotoProof && (
                              <button
                                type="button"
                                onClick={() => {
                                  setReplantSource(null);
                                  setEditingRecord(r);
                                  setShowPlantForm(true);
                                }}
                                className="text-xs font-semibold text-amber-700 dark:text-amber-300 hover:underline"
                              >
                                Add proof photo
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => setCheckInRecord(r)}
                              className="text-xs font-semibold text-[var(--accent-secondary)] hover:underline"
                            >
                              Check-ins
                            </button>
                            <button
                              type="button"
                              onClick={() => handleDownloadTreeTag(r)}
                              className="text-xs font-medium text-[var(--text-primary)] hover:underline"
                            >
                              QR tag
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                setEditingRecord(null);
                                setReplantSource(r);
                                setShowPlantForm(true);
                              }}
                              className="text-xs font-medium text-[#2E6F40] dark:text-[#74C69D] hover:underline"
                            >
                              Replant
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                setReplantSource(null);
                                setEditingRecord(r);
                                setShowPlantForm(true);
                              }}
                              className="text-xs hover:underline"
                            >
                              Edit
                            </button>
                            <button
                              type="button"
                              onClick={() => handleSoftDelete(r.id)}
                              className="text-xs text-red-600 dark:text-red-300 hover:underline"
                            >
                              Delete
                            </button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}

            {totalCount > PAGE_SIZE && (
              <div className="flex items-center justify-between pt-2 text-xs">
                <button
                  type="button"
                  disabled={page === 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  className="rounded border border-[var(--border-color)] px-3 py-1 disabled:opacity-40"
                >
                  Previous
                </button>
                <span>
                  Page {page + 1} of {Math.ceil(totalCount / PAGE_SIZE)}
                </span>
                <button
                  type="button"
                  disabled={(page + 1) * PAGE_SIZE >= totalCount}
                  onClick={() => setPage((p) => p + 1)}
                  className="rounded border border-[var(--border-color)] px-3 py-1 disabled:opacity-40"
                >
                  Next
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {tab === 'map' && (
        <div className="space-y-3">
          <h2 className="font-serif-display text-xl font-bold">Clustered planting map</h2>
          <Suspense fallback={<div className="h-[520px] rounded-xl border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4 text-xs">Loading map...</div>}>
            <LeafletMap records={plantings} heightClass="h-[520px]" />
          </Suspense>
        </div>
      )}

      {tab === 'analytics' && (
        <Suspense fallback={<div className="rounded-xl border border-[var(--border-color)] p-6 text-sm">Loading analytics charts...</div>}>
          <AnalyticsCharts data={analytics} />
        </Suspense>
      )}
      {tab === 'reminders' && <RemindersPanel userId={userId} plan={plan} />}
      {tab === 'certificates' && (
        <CertificatesPanel
          userId={userId}
          defaultName={profile.display_name || profile.username}
          plan={plan}
        />
      )}
      {tab === 'org' && <OrgPanel userId={userId} plan={plan} />}
      {tab === 'billing' && (
        <BillingPanel userId={userId} userEmail={userEmail} subscription={subscription} />
      )}
      {tab === 'settings' && (
        <SettingsPanel
          userId={userId}
          userEmail={userEmail}
          profile={profile}
          onProfileUpdated={(next) => setProfile(next)}
        />
      )}
      {tab === 'admin' && <AdminPanel isAdmin={profile.role === 'admin'} />}

      {showPlantForm && (
        <PlantingFormModal
          userId={userId}
          plan={plan}
          speciesList={speciesList}
          editingRecord={editingRecord}
          replantFromRecord={replantSource}
          onClose={() => {
            setShowPlantForm(false);
            setReplantSource(null);
          }}
          onSaved={async (msg) => {
            setShowPlantForm(false);
            setReplantSource(null);
            setToast(msg);
            await loadWorkspaceData(userId);
          }}
        />
      )}

      {checkInRecord && (
        <GrowthCheckInsModal
          userId={userId}
          plan={plan}
          record={checkInRecord}
          onUpdated={() => loadWorkspaceData(userId)}
          onReplantRequest={(source) => {
            setCheckInRecord(null);
            setEditingRecord(null);
            setReplantSource(source);
            setShowPlantForm(true);
          }}
          onClose={() => {
            setCheckInRecord(null);
            loadWorkspaceData(userId);
          }}
        />
      )}
    </div>
  );
}
