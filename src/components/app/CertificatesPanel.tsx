import { useEffect, useState, type SyntheticEvent } from 'react';
import { getSupabaseClient, type PlanTier } from '@/lib/supabase';
import { toSafeErrorMessage } from '@/lib/errors';

interface CertificateRow {
  id: string;
  code: string;
  recipient_name: string;
  tree_count_snapshot: number;
  species_count_snapshot: number;
  issued_at: string;
  organization_id: string | null;
}

export function CertificatesPanel({
  userId,
  defaultName,
  plan
}: {
  userId: string;
  defaultName: string;
  plan: PlanTier;
}) {
  const [certs, setCerts] = useState<CertificateRow[]>([]);
  const [recipientName, setRecipientName] = useState(defaultName);
  const [loading, setLoading] = useState(true);
  const [issuing, setIssuing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function loadCerts() {
    setLoading(true);
    const { data, error: loadErr } = await getSupabaseClient()
      .from('certificates')
      .select('*')
      .eq('user_id', userId)
      .order('issued_at', { ascending: false });
    if (loadErr) setError(toSafeErrorMessage(loadErr));
    else setCerts((data || []) as CertificateRow[]);
    setLoading(false);
  }

  useEffect(() => {
    loadCerts();
  }, [userId]);

  async function handleIssue(e: SyntheticEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setIssuing(true);
    try {
      const { data, error: rpcErr } = await getSupabaseClient().rpc('issue_certificate', {
        p_recipient_name: recipientName.trim()
      });
      if (rpcErr) throw rpcErr;
      await loadCerts();
      if (data) {
        const { generateCertificatePdfBytes, downloadPdfBytes } = await import('@/lib/pdf');
        const bytes = await generateCertificatePdfBytes({
          code: data.code,
          recipientName: data.recipient_name,
          treeCount: data.tree_count_snapshot,
          speciesCount: data.species_count_snapshot,
          issuedAt: data.issued_at
        });
        downloadPdfBytes(`treequill-certificate-${data.code}.pdf`, bytes);
      }
    } catch (err) {
      setError(toSafeErrorMessage(err));
    } finally {
      setIssuing(false);
    }
  }

  async function handleDownload(cert: CertificateRow) {
    const { generateCertificatePdfBytes, downloadPdfBytes } = await import('@/lib/pdf');
    const bytes = await generateCertificatePdfBytes({
      code: cert.code,
      recipientName: cert.recipient_name,
      treeCount: cert.tree_count_snapshot,
      speciesCount: cert.species_count_snapshot,
      issuedAt: cert.issued_at
    });
    downloadPdfBytes(`treequill-certificate-${cert.code}.pdf`, bytes);
  }

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <h2 className="font-serif-display text-xl font-bold">Planting certificates</h2>
        <p className="mt-1 text-sm text-[var(--text-secondary)]">
          Generate a downloadable PDF certificate in your browser with a scannable QR verification code.
        </p>

        {plan === 'free' ? (
          <div className="mt-4 rounded-lg border border-amber-500/40 bg-amber-500/10 p-4 text-sm">
            PDF certificates require a Pro or Team plan. Upgrade in Billing to issue verifiable certificates.
          </div>
        ) : (
          <form onSubmit={handleIssue} className="mt-4 flex flex-wrap items-end gap-3">
            <label className="flex-1 min-w-[220px] text-xs font-medium">
              Recipient name on certificate
              <input
                type="text"
                required
                value={recipientName}
                onChange={(e) => setRecipientName(e.target.value)}
                className="mt-1 w-full rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-3 py-2 text-sm"
              />
            </label>
            <button
              type="submit"
              disabled={issuing}
              className="rounded-md bg-[#163020] dark:bg-[#52b788] px-5 py-2 text-sm font-semibold text-white dark:text-[#0f1a13]"
            >
              {issuing ? 'Generating...' : 'Issue & download PDF'}
            </button>
          </form>
        )}
        {error && <p role="alert" className="mt-3 text-sm text-red-700 dark:text-red-300">{error}</p>}
      </div>

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <h3 className="font-semibold text-base mb-4">Issued certificates</h3>
        {loading ? (
          <p className="text-sm text-[var(--text-secondary)]">Loading...</p>
        ) : certs.length === 0 ? (
          <p className="text-sm text-[var(--text-secondary)]">No certificates issued yet.</p>
        ) : (
          <ul className="divide-y divide-[var(--border-color)]">
            {certs.map((c) => (
              <li key={c.id} className="py-3 flex flex-wrap items-center justify-between gap-3 text-sm">
                <div>
                  <p className="font-semibold">{c.recipient_name}</p>
                  <p className="text-xs text-[var(--text-secondary)]">
                    Code: <span className="font-mono">{c.code}</span> • {c.tree_count_snapshot} trees •{' '}
                    {c.species_count_snapshot} species
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  <a
                    href={`/verify/${encodeURIComponent(c.code)}`}
                    className="text-xs font-semibold text-[var(--accent-secondary)] underline"
                  >
                    Verify page
                  </a>
                  <button
                    type="button"
                    onClick={() => handleDownload(c)}
                    className="rounded border border-[var(--border-color)] px-3 py-1.5 text-xs font-semibold"
                  >
                    Download PDF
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
