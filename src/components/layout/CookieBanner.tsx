import { useEffect, useState } from 'react';

const CONSENT_KEY = 'treequill-cookie-consent';

function loadConfiguredAnalytics() {
  const provider = import.meta.env.PUBLIC_ANALYTICS_PROVIDER as string | undefined;
  if (!provider || provider === 'none') return;

  if (provider === 'plausible') {
    const domain = import.meta.env.PUBLIC_PLAUSIBLE_DOMAIN as string | undefined;
    if (!domain || document.getElementById('treequill-plausible')) return;
    const s = document.createElement('script');
    s.id = 'treequill-plausible';
    s.defer = true;
    s.setAttribute('data-domain', domain);
    s.src = 'https://plausible.io/js/script.js';
    document.head.appendChild(s);
  } else if (provider === 'ga4') {
    const gaId = import.meta.env.PUBLIC_GA4_ID as string | undefined;
    if (!gaId || document.getElementById('treequill-ga4')) return;
    const s = document.createElement('script');
    s.id = 'treequill-ga4';
    s.async = true;
    s.src = `https://www.googletagmanager.com/gtag/js?id=${encodeURIComponent(gaId)}`;
    document.head.appendChild(s);
    const w = window as unknown as { dataLayer?: unknown[]; gtag?: (...args: unknown[]) => void };
    w.dataLayer = w.dataLayer || [];
    w.gtag = function (...args: unknown[]) {
      w.dataLayer?.push(args);
    };
    w.gtag('js', new Date());
    w.gtag('config', gaId, { anonymize_ip: true });
  }
}

export function CookieBanner() {
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    try {
      const saved = localStorage.getItem(CONSENT_KEY);
      if (!saved) {
        setVisible(true);
      } else if (saved === 'accepted') {
        loadConfiguredAnalytics();
      }
    } catch {
      setVisible(false);
    }
  }, []);

  if (!visible) return null;

  function choose(value: 'accepted' | 'essential') {
    try {
      localStorage.setItem(CONSENT_KEY, value);
    } catch {}
    if (value === 'accepted') loadConfiguredAnalytics();
    setVisible(false);
  }

  return (
    <aside
      aria-label="Cookie preference banner"
      className="fixed bottom-4 left-4 right-4 z-[1100] mx-auto max-w-2xl rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4 shadow-lg text-xs"
    >
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <p className="text-[var(--text-secondary)] leading-relaxed">
          Treequill uses essential cookies for sign-in sessions and optional privacy-friendly analytics if accepted. Read our{' '}
          <a href="/cookies" className="underline text-[var(--text-primary)]">
            Cookie Notice
          </a>
          .
        </p>
        <div className="flex shrink-0 gap-2">
          <button
            type="button"
            onClick={() => choose('essential')}
            className="rounded border border-[var(--border-color)] px-3 py-1.5 font-semibold hover:bg-[var(--bg-subtle)]"
          >
            Essential only
          </button>
          <button
            type="button"
            onClick={() => choose('accepted')}
            className="rounded bg-[#163020] dark:bg-[#52b788] px-3 py-1.5 font-semibold text-white dark:text-[#0f1a13]"
          >
            Accept analytics
          </button>
        </div>
      </div>
    </aside>
  );
}
