import { useState } from 'react';
import { siteConfig } from '@/config/site';
import { buildRazorpayCheckoutUrl, buildStripeCheckoutUrl } from '@/lib/billing';
import { getEffectivePlan, type SubscriptionRow } from '@/lib/supabase';

export function BillingPanel({
  userId,
  userEmail,
  subscription
}: {
  userId: string;
  userEmail: string;
  subscription: SubscriptionRow | null;
}) {
  const [yearly, setYearly] = useState(true);

  const proMonthly = import.meta.env.PUBLIC_STRIPE_PRO_MONTHLY_LINK as string | undefined;
  const proYearly = import.meta.env.PUBLIC_STRIPE_PRO_YEARLY_LINK as string | undefined;
  const teamMonthly = import.meta.env.PUBLIC_STRIPE_TEAM_MONTHLY_LINK as string | undefined;
  const teamYearly = import.meta.env.PUBLIC_STRIPE_TEAM_YEARLY_LINK as string | undefined;
  const portalUrl = import.meta.env.PUBLIC_STRIPE_PORTAL_URL as string | undefined;
  const razorpayEnabled = import.meta.env.PUBLIC_RAZORPAY_ENABLED === 'true';
  const razorpayPro = import.meta.env.PUBLIC_RAZORPAY_PRO_LINK as string | undefined;
  const razorpayTeam = import.meta.env.PUBLIC_RAZORPAY_TEAM_LINK as string | undefined;

  const proLink = buildStripeCheckoutUrl(yearly ? proYearly : proMonthly, userId, userEmail);
  const teamLink = buildStripeCheckoutUrl(yearly ? teamYearly : teamMonthly, userId, userEmail);
  const rzpProLink = buildRazorpayCheckoutUrl(razorpayPro, userId, userEmail, 'pro');
  const rzpTeamLink = buildRazorpayCheckoutUrl(razorpayTeam, userId, userEmail, 'team');
  const activePlan = getEffectivePlan(subscription);
  const isLaunchPass =
    activePlan === 'pro' &&
    subscription?.status === 'trialing' &&
    Boolean(subscription?.current_period_end);

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-[var(--accent-secondary)]">
              Current Plan
            </p>
            <h2 className="font-serif-display text-2xl font-bold capitalize mt-1">
              {activePlan}{' '}
              {isLaunchPass
                ? '(1-Year Free Launch Pass)'
                : `(${subscription?.status ?? 'active'})`}
            </h2>
            {isLaunchPass && (
              <p className="text-xs text-[var(--text-secondary)] mt-1">
                Includes unlimited trees, field photo uploads, custom species, email reminders, CSV exports, and PDF certificates free until{' '}
                <strong>{new Date(subscription!.current_period_end!).toLocaleDateString()}</strong>. No card required — automatically returns to Free afterward unless you upgrade.
              </p>
            )}
            {!isLaunchPass && subscription?.current_period_end && (
              <p className="text-xs text-[var(--text-secondary)] mt-1">
                {subscription.cancel_at_period_end ? 'Ends on ' : 'Renews on '}
                {new Date(subscription.current_period_end).toLocaleDateString()}
              </p>
            )}
          </div>
          {portalUrl ? (
            <a
              href={portalUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="rounded-md border border-[var(--border-color)] bg-[var(--bg-page)] px-4 py-2 text-sm font-semibold hover:bg-[var(--bg-subtle)]"
            >
              Manage or cancel in Stripe Portal
            </a>
          ) : (
            <span className="text-xs text-[var(--text-secondary)]">
              Configure <code className="font-mono">PUBLIC_STRIPE_PORTAL_URL</code> for self-serve portal access.
            </span>
          )}
        </div>
      </div>

      <div className="flex items-center justify-between">
        <h3 className="font-serif-display text-xl font-bold">Upgrade or switch plan</h3>
        <div className="inline-flex rounded-md border border-[var(--border-color)] bg-[var(--bg-surface)] p-1 text-xs font-semibold">
          <button
            type="button"
            onClick={() => setYearly(false)}
            className={`rounded px-3 py-1.5 ${!yearly ? 'bg-[#163020] text-white' : 'text-[var(--text-secondary)]'}`}
          >
            Monthly
          </button>
          <button
            type="button"
            onClick={() => setYearly(true)}
            className={`rounded px-3 py-1.5 ${yearly ? 'bg-[#163020] text-white' : 'text-[var(--text-secondary)]'}`}
          >
            Yearly (save ~27%)
          </button>
        </div>
      </div>

      <div className="grid gap-6 md:grid-cols-2">
        <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-6 space-y-4">
          <div className="flex items-baseline justify-between">
            <h4 className="font-serif-display text-xl font-bold">Pro</h4>
            <p className="text-2xl font-bold">
              ${yearly ? siteConfig.plans.pro.yearlyUsd : siteConfig.plans.pro.monthlyUsd}
              <span className="text-xs font-normal text-[var(--text-secondary)]">
                /{yearly ? 'year' : 'month'}
              </span>
            </p>
          </div>
          <p className="text-sm text-[var(--text-secondary)]">{siteConfig.plans.pro.summary}</p>
          <ul className="space-y-1.5 text-sm text-[var(--text-secondary)]">
            <li>• Unlimited trees & custom species</li>
            <li>• 5 photos per planting + growth check-ins</li>
            <li>• Automated email reminders & PDF certificates</li>
            <li>• 14-day free trial included</li>
          </ul>
          {proLink ? (
            <a
              href={proLink}
              className="block w-full text-center rounded-md bg-[#163020] dark:bg-[#52b788] px-4 py-2.5 text-sm font-semibold text-white dark:text-[#0f1a13]"
            >
              Start Pro trial via Stripe
            </a>
          ) : (
            <p className="text-xs text-[var(--text-secondary)]">
              Add Stripe Payment Link URL in <code className="font-mono">.env</code> to enable checkout.
            </p>
          )}
          {razorpayEnabled && rzpProLink && (
            <a
              href={rzpProLink}
              target="_blank"
              rel="noopener noreferrer"
              className="block w-full text-center rounded-md border border-[var(--border-color)] px-4 py-2 text-xs font-semibold"
            >
              Pay in INR with Razorpay
            </a>
          )}
        </div>

        <div className="rounded-xl border border-[#2E6F40] bg-[var(--bg-surface)] p-6 space-y-4">
          <div className="flex items-baseline justify-between">
            <h4 className="font-serif-display text-xl font-bold">Team</h4>
            <p className="text-2xl font-bold">
              ${yearly ? siteConfig.plans.team.yearlyUsd : siteConfig.plans.team.monthlyUsd}
              <span className="text-xs font-normal text-[var(--text-secondary)]">
                /{yearly ? 'year' : 'month'}
              </span>
            </p>
          </div>
          <p className="text-sm text-[var(--text-secondary)]">{siteConfig.plans.team.summary}</p>
          <ul className="space-y-1.5 text-sm text-[var(--text-secondary)]">
            <li>• Everything in Pro + 5 seats included</li>
            <li>• Organizations with owner/admin/member roles</li>
            <li>• Team challenges & branded PDF impact reports</li>
            <li>• 14-day free trial included</li>
          </ul>
          {teamLink ? (
            <a
              href={teamLink}
              className="block w-full text-center rounded-md bg-[#2E6F40] px-4 py-2.5 text-sm font-semibold text-white"
            >
              Start Team trial via Stripe
            </a>
          ) : (
            <p className="text-xs text-[var(--text-secondary)]">
              Add Team Stripe Payment Link URL in <code className="font-mono">.env</code> to enable checkout.
            </p>
          )}
          {razorpayEnabled && rzpTeamLink && (
            <a
              href={rzpTeamLink}
              target="_blank"
              rel="noopener noreferrer"
              className="block w-full text-center rounded-md border border-[var(--border-color)] px-4 py-2 text-xs font-semibold"
            >
              Pay in INR with Razorpay
            </a>
          )}
        </div>
      </div>
    </div>
  );
}
