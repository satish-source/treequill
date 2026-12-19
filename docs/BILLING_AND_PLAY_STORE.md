# Treequill Subscriptions & Play Store Billing Setup

Treequill launches with a **1-Year Free Pro Launch Pass** for every user (no credit card required), and supports **all three** payment channels synced into Supabase `public.subscriptions`:

1. **Google Play Billing** inside the Play Store Android app (`treequill_pro_monthly`, `treequill_pro_yearly`, `treequill_team_monthly`, `treequill_team_yearly`)
2. **Razorpay** (India UPI / Cards / Netbanking) on the website & non-Play APK builds
3. **Stripe** (Global Cards & Customer Portal) on the website & non-Play APK builds

---

## Step 1: Update Supabase Database Enum

Run [supabase/UPGRADE_DATABASE.sql](../supabase/UPGRADE_DATABASE.sql) (or [0010_google_play_billing_provider.sql](../supabase/migrations/0010_google_play_billing_provider.sql)) in **Supabase Dashboard → SQL Editor → New query** so `google_play` is enabled in `public.billing_provider`.

---

## Step 2: Deploy Supabase Billing Edge Functions

From your project folder (with Supabase CLI logged in):

```powershell
supabase functions deploy payment-webhook --no-verify-jwt
supabase functions deploy verify-play-subscription
```

(`payment-webhook` uses Stripe/Razorpay cryptographic HMAC webhook signatures rather than user JWTs; `verify-play-subscription` checks the logged-in user's JWT.)

---

## Step 3: Option A — Google Play Store In-App Subscriptions

1. Build a signed Play Store App Bundle (`.aab`) using `.github/workflows/android-apk.yml` (add `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` in GitHub Secrets).
2. In **Google Play Console → Your App → Monetize → Subscriptions**, create 4 subscriptions matching the exact product IDs expected by `BillingUrlHelper`:
   - `treequill_pro_monthly`
   - `treequill_pro_yearly`
   - `treequill_team_monthly`
   - `treequill_team_yearly`
3. In **Google Cloud Console → IAM & Admin → Service Accounts**, create a Service Account (JSON key), link it in **Play Console → Users & permissions** with **View financial data** + **Manage orders and subscriptions**.
4. Add the secret in **Supabase Dashboard → Edge Functions → Secrets**:
   - `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` = full contents of the JSON key file
   - `ANDROID_PACKAGE_NAME` = `dev.treequill.app`

Once published on Play Store, the in-app **Plans & Subscriptions** sheet automatically displays local Play pricing and **Subscribe via Google Play** buttons.

---

## Step 4: Option B — Razorpay (India UPI / Cards)

1. In **Razorpay Dashboard**, create Payment Links or Subscriptions for Pro and Team plans.
2. Add your webhook URL in **Razorpay Dashboard → Settings → Webhooks**:
   - **URL:** `https://YOUR_PROJECT_REF.supabase.co/functions/v1/payment-webhook`
   - **Events:** `subscription.authenticated`, `subscription.activated`, `subscription.charged`, `payment.captured`, `subscription.halted`, `subscription.cancelled`, `subscription.expired`
3. Add **Supabase Edge Function Secrets**:
   - `RAZORPAY_WEBHOOK_SECRET` = your Razorpay webhook secret
   - *(Optional)* `RAZORPAY_PLAN_TEAM_MONTHLY` / `RAZORPAY_PLAN_TEAM_YEARLY`
4. Add **Public Variables** in Cloudflare Pages + `.env` (and GitHub Repo Variables for Android APK):
   - `PUBLIC_RAZORPAY_ENABLED=true`
   - `PUBLIC_RAZORPAY_PRO_LINK=https://rzp.io/l/...`
   - `PUBLIC_RAZORPAY_TEAM_LINK=https://rzp.io/l/...`

---

## Step 5: Option C — Stripe (Global Cards & Portal)

1. In **Stripe Dashboard**, create recurring Prices & Payment Links for Pro/Team Monthly & Yearly, plus enable the **Customer Portal**.
2. Add Webhook endpoint in **Stripe → Developers → Webhooks**:
   - **URL:** `https://YOUR_PROJECT_REF.supabase.co/functions/v1/payment-webhook`
   - **Events:** `checkout.session.completed`, `customer.subscription.created`, `customer.subscription.updated`, `customer.subscription.deleted`
3. Add **Supabase Edge Function Secrets**:
   - `STRIPE_WEBHOOK_SECRET` = `whsec_...`
   - `STRIPE_PRICE_TEAM_MONTHLY` / `STRIPE_PRICE_TEAM_YEARLY` (optional if using metadata `plan=team`)
4. Add **Public Variables** in Cloudflare Pages + `.env` (and GitHub Repo Variables):
   - `PUBLIC_STRIPE_PRO_MONTHLY_LINK`
   - `PUBLIC_STRIPE_PRO_YEARLY_LINK`
   - `PUBLIC_STRIPE_TEAM_MONTHLY_LINK`
   - `PUBLIC_STRIPE_TEAM_YEARLY_LINK`
   - `PUBLIC_STRIPE_PORTAL_URL`
