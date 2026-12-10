# Treequill: Tree Planting Tracker

**Tagline:** Record every tree you plant and follow how it grows.

**Live Website:** [https://treequill.pages.dev](https://treequill.pages.dev)

Treequill is a statically generated web application (**Astro + React TypeScript islands + locally built Tailwind CSS**) backed exclusively by **Supabase** (Auth, PostgreSQL with Row Level Security, Storage, and Edge Functions) and hosted free on **Cloudflare Pages** or **Netlify** with zero self-managed servers.

---

## Local Development Setup

### Prerequisites
- Node.js 20 or newer (`node -v`)
- A free [Supabase](https://supabase.com) account & project (no Docker, no VPS, no SSH)

### 1. Install dependencies
```powershell
npm install
```

### 2. Configure environment variables
```powershell
Copy-Item .env.example .env
```
Fill in `PUBLIC_SUPABASE_URL` and `PUBLIC_SUPABASE_ANON_KEY` from **Supabase Dashboard → Project Settings → API**.
Never place `SUPABASE_SERVICE_ROLE_KEY`, `RESEND_API_KEY`, or webhook secrets in `.env`.

### 3. Apply Database Migrations & Seed Data in Supabase
Run these files in order inside **Supabase Dashboard → SQL Editor**:
1. `supabase/migrations/0001_initial_schema.sql`
2. `supabase/migrations/0002_rls_and_limits.sql`
3. `supabase/migrations/0003_reminders_cron.sql`
4. `supabase/migrations/0004_community_org_admin_rpcs.sql`
5. `supabase/migrations/0005_org_profile_visibility.sql`
6. `supabase/seed.sql` (30 regional/global species + 5 milestone badges)

See [docs/SUPABASE_SETUP.md](docs/SUPABASE_SETUP.md) for beginner click-by-click steps, and [docs/SEO_LAUNCH_AND_BACKLINKS.md](docs/SEO_LAUNCH_AND_BACKLINKS.md) for Edge Functions, Resend, Stripe Payment Links, Search Console, and production launch steps.

### 4. Start the local site
```powershell
npm run dev
```
Open `http://localhost:4321`.

### 5. Build, Typecheck & Test
```powershell
npm run build     # astro check + static build into dist/
npm run check     # astro check + tsc --noEmit
npm test          # Vitest unit tests + built HTML SEO & brand audit (+ RLS tests if TEST_SUPABASE_* set)
npm run test:e2e  # Playwright end-to-end tests
```


