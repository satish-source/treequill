import { useEffect, useState } from 'react';
import { getSupabaseClient } from '@/lib/supabase';
import { toSafeErrorMessage } from '@/lib/errors';

interface AdminStats {
  totalUsers: number;
  proSubscriptions: number;
  teamSubscriptions: number;
  totalTrees: number;
  openReports: number;
  pendingPartners: number;
}

interface ReportRow {
  id: string;
  target_type: string;
  target_id: string;
  reason: string;
  status: string;
  created_at: string;
}

interface PartnerRow {
  id: string;
  name: string;
  country: string;
  status: string;
  website: string | null;
}

export function AdminPanel({ isAdmin }: { isAdmin: boolean }) {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [reports, setReports] = useState<ReportRow[]>([]);
  const [partners, setPartners] = useState<PartnerRow[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function loadAdminData() {
    const supabase = getSupabaseClient();
    const [statsRes, repRes, partRes] = await Promise.all([
      supabase.rpc('admin_platform_overview'),
      supabase.from('content_reports').select('*').order('created_at', { ascending: false }).limit(25),
      supabase.from('partner_organizations').select('id, name, country, status, website').order('created_at', { ascending: false }).limit(25)
    ]);

    if (statsRes.error) setError(toSafeErrorMessage(statsRes.error));
    else setStats(statsRes.data as AdminStats);

    if (!repRes.error) setReports((repRes.data || []) as ReportRow[]);
    if (!partRes.error) setPartners((partRes.data || []) as PartnerRow[]);
  }

  useEffect(() => {
    if (isAdmin) loadAdminData();
  }, [isAdmin]);

  if (!isAdmin) {
    return (
      <div className="rounded-xl border border-red-500/40 bg-red-500/10 p-6 text-sm">
        <h2 className="font-serif-display text-xl font-bold">Admin access restricted</h2>
        <p className="mt-1 text-[var(--text-secondary)]">
          This area is protected by PostgreSQL Row Level Security and requires the <code className="font-mono">admin</code> role.
        </p>
      </div>
    );
  }

  async function resolveReport(id: string, status: 'reviewed' | 'dismissed' | 'actioned') {
    const { error: err } = await getSupabaseClient().rpc('admin_resolve_report', {
      p_report_id: id,
      p_status: status
    });
    if (err) setError(toSafeErrorMessage(err));
    else await loadAdminData();
  }

  async function updatePartner(id: string, status: 'approved' | 'suspended') {
    const { error: err } = await getSupabaseClient().rpc('admin_update_partner_status', {
      p_partner_id: id,
      p_status: status
    });
    if (err) setError(toSafeErrorMessage(err));
    else await loadAdminData();
  }

  return (
    <div className="space-y-6">
      {error && <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm">{error}</div>}

      {stats && (
        <div className="grid gap-4 sm:grid-cols-3 lg:grid-cols-6">
          {[
            ['Users', stats.totalUsers],
            ['Pro Plans', stats.proSubscriptions],
            ['Team Plans', stats.teamSubscriptions],
            ['Total Trees', stats.totalTrees],
            ['Open Reports', stats.openReports],
            ['Pending Partners', stats.pendingPartners]
          ].map(([label, val]) => (
            <div key={String(label)} className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4">
              <p className="text-xs text-[var(--text-secondary)]">{label}</p>
              <p className="mt-1 font-serif-display text-2xl font-bold">{Number(val).toLocaleString()}</p>
            </div>
          ))}
        </div>
      )}

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <h2 className="font-serif-display text-xl font-bold mb-4">Content moderation queue</h2>
        {reports.length === 0 ? (
          <p className="text-sm text-[var(--text-secondary)]">No content reports.</p>
        ) : (
          <ul className="divide-y divide-[var(--border-color)] text-sm">
            {reports.map((r) => (
              <li key={r.id} className="py-3 flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p className="font-semibold">
                    [{r.target_type}] {r.target_id} — <span className="uppercase text-xs">{r.status}</span>
                  </p>
                  <p className="text-xs text-[var(--text-secondary)]">{r.reason}</p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => resolveReport(r.id, 'actioned')}
                    className="rounded border border-[var(--border-color)] px-2.5 py-1 text-xs font-semibold"
                  >
                    Action
                  </button>
                  <button
                    type="button"
                    onClick={() => resolveReport(r.id, 'dismissed')}
                    className="rounded border border-[var(--border-color)] px-2.5 py-1 text-xs"
                  >
                    Dismiss
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <h2 className="font-serif-display text-xl font-bold mb-4">Sponsor partner verification</h2>
        {partners.length === 0 ? (
          <p className="text-sm text-[var(--text-secondary)]">No partner applications yet.</p>
        ) : (
          <ul className="divide-y divide-[var(--border-color)] text-sm">
            {partners.map((p) => (
              <li key={p.id} className="py-3 flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p className="font-semibold">{p.name} ({p.country})</p>
                  <p className="text-xs text-[var(--text-secondary)]">Status: {p.status}</p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => updatePartner(p.id, 'approved')}
                    className="rounded bg-[#2E6F40] px-3 py-1 text-xs font-semibold text-white"
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    onClick={() => updatePartner(p.id, 'suspended')}
                    className="rounded border border-[var(--border-color)] px-3 py-1 text-xs"
                  >
                    Suspend
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
