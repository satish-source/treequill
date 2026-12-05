import { useEffect, useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, isSupabaseConfigured } from '@/lib/supabase';
import { toSafeErrorMessage } from '@/lib/errors';

interface ProjectRow {
  id: string;
  title: string;
  slug: string;
  country: string;
  region: string;
  price_per_tree_cents: number;
  currency: string;
  payment_link_url: string | null;
  target_trees: number;
  funded_trees: number;
  planted_trees: number;
  species_summary: string;
  is_sponsored_listing: boolean;
  affiliate_url: string | null;
  partner_organizations?: { name: string; status: string } | null;
}

export function SponsorMarketplace() {
  const [projects, setProjects] = useState<ProjectRow[]>([]);
  const [userId, setUserId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [showApply, setShowApply] = useState(false);

  const [partnerName, setPartnerName] = useState('');
  const [partnerCountry, setPartnerCountry] = useState('');
  const [partnerDesc, setPartnerDesc] = useState('');
  const [partnerSite, setPartnerSite] = useState('');
  const [msg, setMsg] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isSupabaseConfigured()) {
      setLoading(false);
      return;
    }
    const supabase = getSupabaseClient();
    supabase.auth.getSession().then(({ data }) => {
      setUserId(data.session?.user.id ?? null);
    });
    supabase
      .from('sponsor_projects')
      .select('*, partner_organizations(name, status)')
      .eq('is_active', true)
      .order('created_at', { ascending: false })
      .then(({ data }) => {
        setProjects((data || []) as ProjectRow[]);
        setLoading(false);
      });
  }, []);

  async function handlePartnerApply(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setMsg(null);
    if (!userId) {
      setError('Sign in to your Treequill account first to apply as a planting partner.');
      return;
    }
    const slug = partnerName.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
    const { error: insErr } = await getSupabaseClient().from('partner_organizations').insert({
      owner_user_id: userId,
      name: partnerName.trim(),
      slug,
      country: partnerCountry.trim(),
      description: partnerDesc.trim(),
      website: partnerSite.trim() || null
    });
    if (insErr) setError(toSafeErrorMessage(insErr));
    else {
      setMsg('Partner application submitted. An admin will review and approve your organization.');
      setShowApply(false);
    }
  }

  return (
    <div className="space-y-8">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <p className="text-sm text-[var(--text-secondary)]">
          Verified local NGOs and nurseries publish planting packages here with proof photos uploaded after field planting.
        </p>
        <button
          type="button"
          onClick={() => setShowApply((p) => !p)}
          className="rounded-md border border-[var(--border-color)] bg-[var(--bg-surface)] px-4 py-2 text-xs font-semibold"
        >
          {showApply ? 'Close application' : 'Apply as verified partner'}
        </button>
      </div>

      {msg && <div role="status" className="rounded-md border border-[#2E6F40]/40 bg-[#2E6F40]/10 p-4 text-sm">{msg}</div>}
      {error && <div role="alert" className="rounded-md border border-red-500/40 bg-red-500/10 p-4 text-sm">{error}</div>}

      {showApply && (
        <form onSubmit={handlePartnerApply} className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-4">
          <h2 className="font-serif-display text-xl font-bold">Partner NGO / Nursery Application</h2>
          <div className="grid gap-4 sm:grid-cols-2">
            <input
              type="text"
              required
              placeholder="Organization or nursery name"
              value={partnerName}
              onChange={(e) => setPartnerName(e.target.value)}
              className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
            <input
              type="text"
              required
              placeholder="Country"
              value={partnerCountry}
              onChange={(e) => setPartnerCountry(e.target.value)}
              className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
            />
          </div>
          <input
            type="url"
            placeholder="Website (optional)"
            value={partnerSite}
            onChange={(e) => setPartnerSite(e.target.value)}
            className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
          <textarea
            rows={3}
            required
            placeholder="Describe your planting region, native species, and how you verify survival..."
            value={partnerDesc}
            onChange={(e) => setPartnerDesc(e.target.value)}
            className="w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
          />
          <button
            type="submit"
            className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
          >
            Submit application
          </button>
        </form>
      )}

      {loading ? (
        <p className="text-sm text-[var(--text-secondary)]">Loading verified projects...</p>
      ) : projects.length === 0 ? (
        <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-8 text-center space-y-2">
          <h2 className="font-serif-display text-xl font-bold">No active partner projects published yet</h2>
          <p className="text-sm text-[var(--text-secondary)] max-w-lg mx-auto">
            Treequill lists only real, admin-approved planting partners and clearly labelled nursery listings. Apply above to register your organization.
          </p>
        </div>
      ) : (
        <div className="grid gap-6 md:grid-cols-2">
          {projects.map((p) => {
            const payUrl = p.payment_link_url
              ? `${p.payment_link_url}?client_reference_id=${encodeURIComponent(`sponsor:${p.id}:${userId || 'guest'}`)}`
              : null;

            return (
              <article key={p.id} className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-3">
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="font-semibold text-[var(--accent-secondary)]">
                    {p.partner_organizations?.name} • {p.region}, {p.country}
                  </span>
                  {p.is_sponsored_listing && (
                    <span className="rounded bg-[var(--bg-subtle)] px-2 py-0.5 font-medium text-[var(--text-secondary)]">
                      Sponsored listing
                    </span>
                  )}
                </div>

                <h2 className="font-serif-display text-2xl font-bold">{p.title}</h2>
                <p className="text-sm text-[var(--text-secondary)]">Species: {p.species_summary}</p>
                <p className="text-xs text-[var(--text-secondary)]">
                  Funded: {p.funded_trees} / {p.target_trees} • Verified planted: {p.planted_trees}
                </p>

                <div className="pt-2 flex flex-wrap items-center gap-3">
                  {payUrl && (
                    <a
                      href={payUrl}
                      rel="noopener noreferrer"
                      className="rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
                    >
                      Sponsor ({(p.price_per_tree_cents / 100).toFixed(2)} {p.currency}/tree)
                    </a>
                  )}
                  {p.affiliate_url && (
                    <a
                      href={p.affiliate_url}
                      target="_blank"
                      rel="sponsored noopener noreferrer"
                      className="text-xs font-semibold text-[var(--accent-secondary)] underline"
                    >
                      Visit nursery (sponsored link)
                    </a>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
