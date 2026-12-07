import { useEffect, useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, type OrgRole, type PlanTier } from '@/lib/supabase';
import { organizationSchema } from '@/lib/validation/schemas';
import { toSafeErrorMessage } from '@/lib/errors';

interface OrgItem {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  brand_color: string;
  seat_limit: number;
  myRole: OrgRole;
}

interface MemberItem {
  id: string;
  user_id: string;
  role: OrgRole;
  profiles?: { username: string; display_name: string | null } | null;
}

interface ChallengeItem {
  id: string;
  title: string;
  target_trees: number;
  starts_at: string;
  ends_at: string;
}

interface OrgAnalytics {
  totalTrees: number;
  totalRecords: number;
  unverifiedTrees?: number;
  unverifiedRecords?: number;
  uniqueSpecies: number;
  memberCount: number;
  estimatedAnnualCo2KgLow: number;
  estimatedAnnualCo2KgHigh: number;
  bySpecies: Array<{ name: string; trees: number }>;
}

export function OrgPanel({ userId, plan }: { userId: string; plan: PlanTier }) {
  const [orgs, setOrgs] = useState<OrgItem[]>([]);
  const [selectedOrgId, setSelectedOrgId] = useState<string>('');
  const [members, setMembers] = useState<MemberItem[]>([]);
  const [challenges, setChallenges] = useState<ChallengeItem[]>([]);
  const [analytics, setAnalytics] = useState<OrgAnalytics | null>(null);

  const [orgName, setOrgName] = useState('');
  const [orgSlug, setOrgSlug] = useState('');
  const [orgColor, setOrgColor] = useState('#163020');

  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteRole, setInviteRole] = useState<'member' | 'admin'>('member');
  const [challengeTitle, setChallengeTitle] = useState('');
  const [challengeTarget, setChallengeTarget] = useState('500');
  const [challengeEnd, setChallengeEnd] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);

  async function loadOrgs() {
    setLoading(true);
    const supabase = getSupabaseClient();
    const { data, error: orgErr } = await supabase
      .from('org_members')
      .select('role, organizations(id, name, slug, description, brand_color, seat_limit)')
      .eq('user_id', userId);

    if (orgErr) {
      setError(toSafeErrorMessage(orgErr));
      setLoading(false);
      return;
    }

    const mapped: OrgItem[] = (data || [])
      .filter((row: Record<string, unknown>) => row.organizations)
      .map((row: Record<string, unknown>) => {
        const org = row.organizations as Record<string, unknown>;
        return {
          id: String(org.id),
          name: String(org.name),
          slug: String(org.slug),
          description: (org.description as string | null) ?? null,
          brand_color: String(org.brand_color || '#163020'),
          seat_limit: Number(org.seat_limit || 5),
          myRole: row.role as OrgRole
        };
      });

    setOrgs(mapped);
    if (mapped.length > 0 && !selectedOrgId && mapped[0]) {
      setSelectedOrgId(mapped[0].id);
    }
    setLoading(false);
  }

  async function loadOrgDetails(orgId: string) {
    const supabase = getSupabaseClient();
    const [mRes, cRes, aRes] = await Promise.all([
      supabase
        .from('org_members')
        .select('id, user_id, role, profiles(username, display_name)')
        .eq('organization_id', orgId),
      supabase
        .from('org_challenges')
        .select('*')
        .eq('organization_id', orgId)
        .order('ends_at', { ascending: true }),
      supabase.rpc('get_org_analytics', { p_org_id: orgId })
    ]);

    if (!mRes.error) setMembers((mRes.data || []) as unknown as MemberItem[]);
    if (!cRes.error) setChallenges((cRes.data || []) as ChallengeItem[]);
    if (!aRes.error && aRes.data) setAnalytics(aRes.data as OrgAnalytics);
  }

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const inviteToken = params.get('invite');
    if (inviteToken) {
      getSupabaseClient()
        .rpc('accept_org_invite', { p_raw_token: inviteToken })
        .then(({ error: invErr }) => {
          if (invErr) setError(toSafeErrorMessage(invErr));
          else {
            setStatus('Organization invitation accepted.');
            window.history.replaceState({}, '', window.location.pathname);
          }
          loadOrgs();
        });
    } else {
      loadOrgs();
    }
  }, [userId]);

  useEffect(() => {
    if (selectedOrgId) loadOrgDetails(selectedOrgId);
  }, [selectedOrgId]);

  async function handleCreateOrg(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setStatus(null);
    const parsed = organizationSchema.safeParse({
      name: orgName,
      slug: orgSlug,
      brandColor: orgColor
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message || 'Check organization inputs.');
      return;
    }

    const { data, error: insErr } = await getSupabaseClient()
      .from('organizations')
      .insert({
        name: parsed.data.name,
        slug: parsed.data.slug,
        brand_color: parsed.data.brandColor
      })
      .select('id')
      .single();

    if (insErr) {
      setError(toSafeErrorMessage(insErr));
      return;
    }

    setOrgName('');
    setOrgSlug('');
    setStatus('Organization created.');
    await loadOrgs();
    if (data?.id) setSelectedOrgId(data.id);
  }

  async function handleInvite(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!selectedOrgId) return;
    setError(null);
    setStatus(null);
    const { data, error: fnErr } = await getSupabaseClient().functions.invoke('send-org-invite', {
      body: { organizationId: selectedOrgId, email: inviteEmail, role: inviteRole }
    });
    if (fnErr || data?.error) {
      setError(toSafeErrorMessage(fnErr || data?.error));
      return;
    }
    setInviteEmail('');
    setStatus('Invitation email sent.');
  }

  async function handleCreateChallenge(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!selectedOrgId || !challengeTitle || !challengeEnd) return;
    setError(null);
    const { error: chErr } = await getSupabaseClient().from('org_challenges').insert({
      organization_id: selectedOrgId,
      title: challengeTitle.trim(),
      target_trees: Number(challengeTarget),
      starts_at: new Date().toISOString(),
      ends_at: new Date(challengeEnd).toISOString()
    });
    if (chErr) setError(toSafeErrorMessage(chErr));
    else {
      setChallengeTitle('');
      await loadOrgDetails(selectedOrgId);
    }
  }

  async function handleDownloadBrandedReport() {
    const activeOrg = orgs.find((o) => o.id === selectedOrgId);
    if (!activeOrg || !analytics) return;
    const { generateOrgReportPdfBytes, downloadPdfBytes } = await import('@/lib/pdf');
    const bytes = await generateOrgReportPdfBytes({
      orgName: activeOrg.name,
      brandColorHex: activeOrg.brand_color,
      totalTrees: analytics.totalTrees,
      totalRecords: analytics.totalRecords,
      uniqueSpecies: analytics.uniqueSpecies,
      memberCount: analytics.memberCount,
      topSpecies: analytics.bySpecies,
      challenges: challenges.map((c) => ({
        title: c.title,
        targetTrees: c.target_trees,
        endsAt: c.ends_at
      })),
      estCo2LowKg: analytics.estimatedAnnualCo2KgLow,
      estCo2HighKg: analytics.estimatedAnnualCo2KgHigh
    });
    downloadPdfBytes(`${activeOrg.slug}-impact-report.pdf`, bytes);
  }

  const activeOrg = orgs.find((o) => o.id === selectedOrgId) || null;
  const isOrgAdmin = activeOrg?.myRole === 'owner' || activeOrg?.myRole === 'admin';

  return (
    <div className="space-y-6">
      {error && <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-700 dark:text-red-300">{error}</div>}
      {status && <div role="status" className="rounded-md border border-[#2E6F40]/40 bg-[#2E6F40]/10 px-4 py-3 text-sm text-[#163020] dark:text-[#74C69D]">{status}</div>}

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="font-serif-display text-xl font-bold">Organizations & Teams</h2>
            <p className="text-sm text-[var(--text-secondary)]">
              Collaborate with schools, NGOs, or company groups under role-based access enforced in PostgreSQL.
            </p>
          </div>
          {orgs.length > 0 && (
            <select
              aria-label="Select organization"
              value={selectedOrgId}
              onChange={(e) => setSelectedOrgId(e.target.value)}
              className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm font-medium"
            >
              {orgs.map((o) => (
                <option key={o.id} value={o.id}>
                  {o.name} ({o.myRole})
                </option>
              ))}
            </select>
          )}
        </div>

        {loading ? (
          <p className="mt-4 text-sm text-[var(--text-secondary)]">Loading teams...</p>
        ) : orgs.length === 0 ? (
          <div className="mt-4 rounded-lg border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4 text-sm">
            {plan === 'team' ? (
              <p>You do not belong to any organization yet. Create one below to invite members.</p>
            ) : (
              <p>
                Creating an organization requires the <strong>Team</strong> plan (or accept an invite sent by a Team admin).
              </p>
            )}
          </div>
        ) : null}
      </div>

      {activeOrg && analytics && (
        <div className="space-y-6">
          <div className="grid gap-4 sm:grid-cols-4">
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Team Trees (Photo-Verified)</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{analytics.totalTrees.toLocaleString()}</p>
              {(analytics.unverifiedTrees ?? 0) > 0 && (
                <p className="mt-0.5 text-[11px] text-amber-700 dark:text-amber-300">
                  {analytics.unverifiedTrees} logged without proof photo (showing 0 planted)
                </p>
              )}
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Verified Events</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{analytics.totalRecords}</p>
              {(analytics.unverifiedRecords ?? 0) > 0 && (
                <p className="mt-0.5 text-[11px] text-amber-700 dark:text-amber-300">
                  {analytics.unverifiedRecords} missing proof photo
                </p>
              )}
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Species</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{analytics.uniqueSpecies}</p>
            </div>
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">Members / Seats</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">
                {members.length} / {activeOrg.seat_limit}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              onClick={handleDownloadBrandedReport}
              className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
            >
              Download branded PDF impact report
            </button>
          </div>

          <div className="grid gap-6 lg:grid-cols-2">
            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5 space-y-4">
              <h3 className="font-serif-display text-lg font-bold">Team members</h3>
              <ul className="divide-y divide-[var(--border-color)] text-sm">
                {members.map((m) => (
                  <li key={m.id} className="py-2 flex items-center justify-between">
                    <span>{m.profiles?.display_name || m.profiles?.username || m.user_id.slice(0, 8)}</span>
                    <span className="rounded bg-[var(--bg-subtle)] px-2 py-0.5 text-xs uppercase font-semibold">
                      {m.role}
                    </span>
                  </li>
                ))}
              </ul>

              {isOrgAdmin && (
                <form onSubmit={handleInvite} className="pt-3 border-t border-[var(--border-color)] space-y-3">
                  <p className="text-xs font-semibold uppercase tracking-wider text-[var(--text-secondary)]">
                    Invite member by email
                  </p>
                  <div className="flex flex-wrap gap-2">
                    <input
                      type="email"
                      required
                      placeholder="colleague@school.org"
                      value={inviteEmail}
                      onChange={(e) => setInviteEmail(e.target.value)}
                      className="flex-1 rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-1.5 text-sm"
                    />
                    <select
                      aria-label="Invite role"
                      value={inviteRole}
                      onChange={(e) => setInviteRole(e.target.value as 'member' | 'admin')}
                      className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                    >
                      <option value="member">Member</option>
                      <option value="admin">Admin</option>
                    </select>
                    <button
                      type="submit"
                      className="rounded-md bg-[#2E6F40] px-4 py-1.5 text-sm font-semibold text-white"
                    >
                      Send invite
                    </button>
                  </div>
                </form>
              )}
            </div>

            <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5 space-y-4">
              <h3 className="font-serif-display text-lg font-bold">Team challenges & goals</h3>
              {challenges.length === 0 ? (
                <p className="text-sm text-[var(--text-secondary)]">No active goals yet.</p>
              ) : (
                <ul className="space-y-3">
                  {challenges.map((ch) => {
                    const pct = Math.min(100, Math.round((analytics.totalTrees / ch.target_trees) * 100));
                    return (
                      <li key={ch.id} className="rounded-lg border border-[var(--border-color)] p-3 text-sm">
                        <div className="flex justify-between font-semibold">
                          <span>{ch.title}</span>
                          <span>{pct}%</span>
                        </div>
                        <div className="mt-2 h-2 w-full rounded-full bg-[var(--bg-subtle)] overflow-hidden">
                          <div className="h-full bg-[#2E6F40]" style={{ width: `${pct}%` }} />
                        </div>
                        <p className="mt-1 text-xs text-[var(--text-secondary)]">
                          Goal: {ch.target_trees.toLocaleString()} trees • Ends {new Date(ch.ends_at).toLocaleDateString()}
                        </p>
                      </li>
                    );
                  })}
                </ul>
              )}

              {isOrgAdmin && (
                <form onSubmit={handleCreateChallenge} className="pt-3 border-t border-[var(--border-color)] grid gap-2 sm:grid-cols-3">
                  <input
                    type="text"
                    required
                    placeholder="Monsoon Campus Drive"
                    value={challengeTitle}
                    onChange={(e) => setChallengeTitle(e.target.value)}
                    className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    min={1}
                    required
                    value={challengeTarget}
                    onChange={(e) => setChallengeTarget(e.target.value)}
                    className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                  />
                  <input
                    type="date"
                    required
                    value={challengeEnd}
                    onChange={(e) => setChallengeEnd(e.target.value)}
                    className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-2.5 py-1.5 text-sm"
                  />
                  <button
                    type="submit"
                    className="sm:col-span-3 rounded-md border border-[var(--border-color)] px-3 py-1.5 text-xs font-semibold hover:bg-[var(--bg-subtle)]"
                  >
                    Add challenge
                  </button>
                </form>
              )}
            </div>
          </div>
        </div>
      )}

      {plan === 'team' && (
        <form onSubmit={handleCreateOrg} className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-4">
          <h3 className="font-serif-display text-lg font-bold">Create a new organization</h3>
          <div className="grid gap-4 sm:grid-cols-3">
            <label className="text-xs font-medium">
              Organization name
              <input
                type="text"
                required
                placeholder="Green Valley High School"
                value={orgName}
                onChange={(e) => {
                  setOrgName(e.target.value);
                  if (!orgSlug) {
                    setOrgSlug(e.target.value.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, ''));
                  }
                }}
                className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium">
              URL slug
              <input
                type="text"
                required
                value={orgSlug}
                onChange={(e) => setOrgSlug(e.target.value)}
                className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium">
              Report brand color
              <input
                type="color"
                value={orgColor}
                onChange={(e) => setOrgColor(e.target.value)}
                className="mt-1 h-9 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-1 py-1"
              />
            </label>
          </div>
          <button
            type="submit"
            className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
          >
            Create organization
          </button>
        </form>
      )}
    </div>
  );
}
