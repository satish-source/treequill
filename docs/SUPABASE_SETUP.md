# Treequill — Beginner Click-by-Click Setup Guide (Phase 0)

This guide covers setting up **Supabase** (your database, login system, and photo storage) and **Cloudflare Pages** (your free static website host) without managing any server.

---

## Part 1: Create Your Free Supabase Project

1. Go to [supabase.com](https://supabase.com) and click **Start your project** (sign in with GitHub).
2. Click **New project**.
3. Choose your organization, then fill in:
   - **Project name:** `treequill`
   - **Database Password:** click **Generate a password** and save it in a password manager (you do not need it for daily coding, only emergencies).
   - **Region:** pick the region closest to most of your users.
4. Click **Create new project** and wait about 1–2 minutes until the dashboard loads.

---

## Part 2: Copy Your Safe Public API Keys

1. In the left sidebar of Supabase, click **Project Settings** (gear icon) → **API**.
2. Find **Project URL** and copy it.
3. Find **Project API keys** → copy the **`anon` `public`** key.
   - **Important:** Do **NOT** copy the `service_role` key into your frontend `.env` file.
4. In your project folder on your computer, copy `.env.example` to `.env`:
   ```powershell
   Copy-Item .env.example .env
   ```
5. Paste the values into `.env`:
   ```ini
   PUBLIC_SITE_URL=http://localhost:4321
   PUBLIC_SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
   PUBLIC_SUPABASE_ANON_KEY=YOUR_ANON_KEY
   ```

---

## Part 3: Create Tables, Row Level Security, and Seed Data

1. In the left sidebar of Supabase, click **SQL Editor** → **New query**.
2. Open `supabase/migrations/0001_initial_schema.sql` from this project, copy all of it, paste it into the SQL Editor, and click **Run** (you should see `Success. No rows returned`).
3. Click **New query**, paste all of `supabase/migrations/0002_rls_and_limits.sql`, and click **Run**.
   - This turns on Row Level Security on every table, sets up the 25-tree Free limit trigger, and creates the `planting-photos`, `org-logos`, and `sponsor-proofs` storage buckets.
4. Click **New query**, paste `supabase/migrations/0003_reminders_cron.sql`, and click **Run**. *(Leave the `cron.schedule` lines commented out until Phase 2 when we deploy Edge Functions.)*
5. Update your database schema and policies:
   - **Shortcut (one paste):** run [supabase/UPGRADE_DATABASE.sql](../supabase/UPGRADE_DATABASE.sql) in a **New query**.
   - **Or run individually** in numerical order (`0004` through `0009`), each in a **New query**:
     - `0004_community_org_admin_rpcs.sql`
     - `0005_org_profile_visibility.sql`
     - `0006_protection_incidents_and_replant.sql`
     - `0007_growth_stages_and_community_feed.sql`
     - `0008_one_year_free_pro_launch.sql` (grants your account and launch-year signups the 1-year Pro pass)
     - `0009_photo_proof_verification.sql` (enables Free-plan proof photo uploads and verified planting counts)
6. Click **New query**, paste `supabase/seed.sql`, and click **Run** to insert the 30 global & regional tree species and milestone badges.
7. Verify in Supabase left sidebar → **Table Editor**: you should see `species` with **30** rows and `badges` with **5** rows.

---

## Part 4: Configure Auth Settings (Email Verification & Google Login)

1. In Supabase left sidebar, go to **Authentication** → **Providers** → **Email**:
   - Make sure **Confirm email** is turned **ON** (so users verify their email before accessing the dashboard).
   - Set **Minimum password length** to **10** and require upper, lower, and numbers under **Authentication → Policies / Password settings** (if shown on your plan).
2. Go to **Authentication** → **URL Configuration**:
   - **Site URL:** `http://localhost:4321` (change to `https://treequill.pages.dev` once live).
   - **Redirect URLs:** add `http://localhost:4321/**`, `https://treequill.pages.dev/**`, and `dev.treequill.app://auth/callback` (for native Android Google Sign-In).
3. *(Optional for Google Login in Phase 1)*: Under **Authentication → Providers → Google**, follow Supabase's instructions to add a Google OAuth Client ID and Secret from Google Cloud Console.

---

## Part 5: Connect Free Hosting on Cloudflare Pages (or Netlify)

### Option A: Cloudflare Pages (Recommended)
1. Push your `treequill` repository to GitHub (make sure `.env` is NOT committed — `.gitignore` excludes it automatically).
2. Log into [dash.cloudflare.com](https://dash.cloudflare.com) → **Workers & Pages** → **Create** → **Pages** → **Connect to Git**.
3. Select your GitHub repository.
4. Set:
   - **Framework preset:** `Astro`
   - **Build command:** `npm run build`
   - **Build output directory:** `dist`
5. Expand **Environment variables** and add:
   - `PUBLIC_SITE_URL` = your pages URL (or `https://treequill.com` once domain is connected)
   - `PUBLIC_SUPABASE_URL` = your Supabase Project URL
   - `PUBLIC_SUPABASE_ANON_KEY` = your Supabase `anon` key
6. Click **Save and Deploy**.

### Option B: Netlify
1. Log into [app.netlify.com](https://app.netlify.com) → **Add new site** → **Import an existing project**.
2. Connect GitHub and choose the repo; `netlify.toml` auto-fills `npm run build` and `dist`.
3. Add the same three `PUBLIC_*` variables under **Site configuration → Environment variables**, then deploy.
