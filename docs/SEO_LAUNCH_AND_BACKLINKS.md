# Treequill — SEO Setup, Backlinks & Production Launch Guide

## Part 1: Click-by-Click Edge Functions, Resend, Stripe & Cron Setup

### A. Resend (Transactional & Reminder Emails)
1. Create a free account at [resend.com](https://resend.com).
2. Go to **Domains → Add Domain**, enter `treequill.com`, and copy the DNS `TXT` / `MX` records into Cloudflare DNS. Wait for **Verified**.
3. Go to **API Keys → Create API Key** (Sending access) and copy the key (`re_...`).

### B. Deploy Supabase Edge Functions & Secrets
1. Install Supabase CLI locally (`npm install -g supabase` or run via `npx supabase`):
   ```powershell
   npx supabase login
   npx supabase link --project-ref YOUR_PROJECT_REF
   ```
2. Set private secrets in Supabase (never put these in `.env`):
   ```powershell
   npx supabase secrets set RESEND_API_KEY=re_... EMAIL_FROM="Treequill <noreply@treequill.com>" SUPPORT_EMAIL=support@treequill.com PUBLIC_SITE_URL=https://treequill.com CRON_SECRET=replace-with-random-secret STRIPE_WEBHOOK_SECRET=whsec_...
   ```
3. Deploy all 5 Edge Functions:
   ```powershell
   npx supabase functions deploy delete-account contact-form send-reminders payment-webhook send-org-invite
   ```
4. Activate automated hourly reminder emails:
   - In **Supabase Dashboard → Database → Extensions**, enable `pg_cron` and `pg_net`.
   - Open **SQL Editor**, uncomment the `cron.schedule(...)` block in `supabase/migrations/0003_reminders_cron.sql`, fill in your project ref and `CRON_SECRET`, and click **Run**.

### C. Stripe Payment Links, Customer Portal & Webhook
1. Open [dashboard.stripe.com](https://dashboard.stripe.com) (start in **Test Mode**, then repeat in **Live Mode**).
2. Create Products & Prices for **Treequill Pro** (Monthly `$9`, Yearly `$79`, 14-day trial) and **Treequill Team** (Monthly `$29`, Yearly `$249`, 14-day trial), setting `metadata.plan` = `pro` or `team` on each Price/Payment Link.
3. Under **Payment Links**, create one link per price, set the redirect confirmation URL to `https://treequill.com/app/checkout-result`, and paste each URL into `PUBLIC_STRIPE_*_LINK` in Cloudflare Pages / `.env`.
4. Under **Settings → Billing → Customer Portal**, activate the self-serve portal link and copy it into `PUBLIC_STRIPE_PORTAL_URL`.
5. Under **Developers → Webhooks → Add endpoint**:
   - Endpoint URL: `https://YOUR_PROJECT_REF.supabase.co/functions/v1/payment-webhook`
   - Events: `checkout.session.completed`, `customer.subscription.updated`, `customer.subscription.deleted`.
   - Copy the Signing Secret (`whsec_...`) into Supabase secret `STRIPE_WEBHOOK_SECRET`.

---

## Part 2: Domain, SSL & Search Engine Setup (Click-by-Click)

### A. Custom Domain & Canonical Redirects
1. In **Cloudflare Pages → Custom domains**, add `treequill.com` (and `www.treequill.com`). Cloudflare issues free SSL automatically (`Full (strict)`).
2. Edit `public/_redirects`, uncomment `# https://www.treequill.com/* https://treequill.com/:splat 301!`, and redeploy so `www` permanently redirects to `treequill.com`.

### B. Google Search Console
1. Open [search.google.com/search-console](https://search.google.com/search-console) → **Add property → Domain** → enter `treequill.com`.
2. Click **Continue** and use automatic Cloudflare DNS verification (or copy the `google-site-verification=...` TXT record into Cloudflare DNS).
3. Once verified, open **Sitemaps** in the left menu, enter `sitemap-index.xml`, and click **Submit**.
4. Open **URL Inspection** at the top, inspect `/`, `/trees/neem-tree-planting-guide`, `/guides/school-tree-planting-guide`, and `/blog`, and click **Request Indexing** for your top priority pages.

### C. Bing Webmaster Tools
1. Open [bing.com/webmasters](https://www.bing.com/webmasters) → **Import from Google Search Console** (one click) or verify via DNS.
2. Under **Sitemaps**, submit `https://treequill.com/sitemap-index.xml`.

### D. Privacy-Friendly Analytics
- **Recommended:** Create a site on [plausible.io](https://plausible.io), set `PUBLIC_ANALYTICS_PROVIDER=plausible` and `PUBLIC_PLAUSIBLE_DOMAIN=treequill.com`.
- **Alternative (GA4):** Create a GA4 property, set `PUBLIC_ANALYTICS_PROVIDER=ga4` and `PUBLIC_GA4_ID=G-XXXXXXXXXX`. Treequill's cookie banner loads analytics only after visitor consent.

---

## Part 3: Post-Launch SEO Checklist & Monthly Routine

### Launch Week Checks
- [ ] Confirm `https://treequill.com/sitemap-index.xml` and `https://treequill.com/robots.txt` load with `200 OK`.
- [ ] Run Google's [Rich Results Test](https://search.google.com/test/rich-results) on `/`, `/pricing`, `/trees/neem-tree-planting-guide`, and a `/blog/*` post.
- [ ] Run Lighthouse on `/` and `/trees/neem-tree-planting-guide` (target `>= 95` SEO, Accessibility, Best Practices; LCP `< 2.5s`, CLS `< 0.1`).
- [ ] Check broken links across `dist/` and verify `/app/*`, `/login`, `/u/*`, `/verify/*` return `noindex` and are absent from the sitemap.

### Monthly SEO Routine
1. Open **Google Search Console → Performance → Search results** (last 28 days).
2. Sort queries by **High Impressions + Low CTR** (positions 6–20). Improve those pages' `<title>`, meta description, and opening paragraph to match the exact query better.
3. Publish 2–4 new articles from `docs/BLOG_CONTENT_CALENDAR.md` and expand verified regional species guides after reviewing `docs/CONTENT_REVIEW_CHECKLIST.md`.

---

## Part 4: Honest Backlink Earning Plan (Zero Spam)

1. **School & Eco-Club Resource Outreach:** Share `/guides/school-tree-planting-guide` and printable checklists with school science coordinators, university sustainability offices, and Scout/eco-club chapters.
2. **Local Nurseries & Municipal Tree Programs:** Offer verified local planting organizations a free Team trial or listing in `/sponsor` in exchange for linking to their public planting verification pages.
3. **Shareable Verification Links & Certificates:** Every public profile (`/u/<handle>`) and verification page (`/verify/<code>`) carries a natural **"Powered by Treequill"** link back to `treequill.com` when individuals, schools, and NGOs share their certificates.
4. **Original Survival Data Summaries:** Once real opted-in platform data grows, publish annual regional survival summaries (strictly from verified real data, never fabricated) that local journalists and environmental newsletters can cite.

---

## Part 5: Final Production Launch Checklist

- [ ] Replace `[REPLACE: ...]` founder bio/photo in `src/config/site.ts`, `/public/images/original/`, and legal contact info in `/privacy` and `/terms`.
- [ ] Review all `VERIFY` items in `docs/CONTENT_REVIEW_CHECKLIST.md`.
- [ ] Enable automated daily database backups in Supabase Dashboard (**Database → Backups**).
- [ ] Test Stripe Live Mode with a real $1/coupon test payment, verify `subscriptions` updates in Supabase, and confirm Customer Portal cancellation works.
- [ ] Re-run RLS integration tests (`npm run test:rls`) against production-parity Supabase rules and verify `profiles.role` cannot be escalated.
- [ ] Verify no secrets (`SUPABASE_SERVICE_ROLE_KEY`, `RESEND_API_KEY`, `STRIPE_WEBHOOK_SECRET`) exist in git history or frontend `dist/`.
- [ ] Confirm brand audit (`npm test`) passes with zero standalone `"Tree Planting Tracker"` occurrences.
