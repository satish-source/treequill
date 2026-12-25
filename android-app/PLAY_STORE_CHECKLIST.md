# Treequill Android Google Play Release Checklist (`dev.treequill.app`)

Follow these exact steps to produce your signed release `.aab` and publish safely on Google Play Console.

---

## 1. Create Your Release Signing Keystore (One-Time Setup)
Never lose this keystore file — Google Play requires the same upload key for every future update.
1. Open terminal on your computer (with JDK installed) and run:
   ```bash
   keytool -genkeypair -v -keystore treequill-upload.jks -alias treequill-upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Back up `treequill-upload.jks` in a password manager or encrypted drive. **Never commit `.jks` to GitHub.**
3. Convert it to base64 and add these **GitHub Repository Secrets** (`Settings -> Secrets and variables -> Actions`):
   - `ANDROID_KEYSTORE_BASE64`: base64 text of `treequill-upload.jks`
   - `ANDROID_KEYSTORE_PASSWORD`: your keystore password
   - `ANDROID_KEY_ALIAS`: `treequill-upload`
   - `ANDROID_KEY_PASSWORD`: your key password
   - `PUBLIC_SUPABASE_URL` & `PUBLIC_SUPABASE_ANON_KEY`: your Supabase project credentials
   - *(Optional)* `SENTRY_DSN`: Sentry project DSN if you want automated remote crash uploads alongside Play Vitals

When you push to `main` (or trigger **Treequill Android APK** in GitHub Actions), the **`Treequill-Android-Release`** artifact will automatically include:
- `app-release.aab` (shrunk, R8-obfuscated Play Store bundle)
- `mapping.txt` (ProGuard/R8 deobfuscation file — upload inside Play Console -> App Bundle Explorer -> ReTrace!)

---

## 2. Deploy Backend Edge Functions & Database Migrations
1. Run `supabase/UPGRADE_DATABASE.sql` (including migrations `0009` and `0010`) in your Supabase SQL Editor.
2. Deploy updated Edge Functions via Supabase CLI:
   - `delete-account` (recursively deletes user photos across `${uid}/${plantingId}/...`)
   - `verify-play-subscription` (validates Google Play subscription state & account ownership)
   - `send-reminders` & `send-org-invite`
3. Set Edge Function Secrets in **Supabase Dashboard -> Edge Functions -> Secrets**:
   - `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` (Service Account with **View financial data** + **Manage orders and subscriptions** access in Play Console)
   - `ANDROID_PACKAGE_NAME` = `dev.treequill.app`
   - `PUBLIC_SITE_URL` = `https://treequill.pages.dev`
4. Add `dev.treequill.app://auth/callback` under **Supabase Authentication -> URL Configuration -> Redirect URLs**.

---

## 3. Configure Google Play Console Subscriptions
Create matching Subscription IDs under **Play Console -> Monetize -> Subscriptions**:
- `treequill_pro_monthly`
- `treequill_pro_yearly`
- `treequill_team_monthly`
- `treequill_team_yearly`

---

## 4. Play Console Store Listing, Permissions & Data Safety Forms
- **Privacy Policy URL:** `https://treequill.pages.dev/privacy`
- **Account Deletion URL (for Play Store Form):** `https://treequill.pages.dev/app/settings` (and in-app under **Profile -> Settings -> Delete account permanently**)
- **Permissions Declaration:**
  - `CAMERA`: Optional, requested on demand only when taking planting proof or check-in photos.
  - `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`: Optional, requested on demand only when tagging planting coordinates.
  - `POST_NOTIFICATIONS`: Optional, requested only if scheduling care reminders.
- **Data Safety Answers:**
  - Email address & User ID (Account management & App functionality — Encrypted in transit + AES-256-GCM at rest).
  - Photos & Videos (App functionality — User-initiated uploads only, EXIF stripped before upload).
  - Precise/Approximate Location (App functionality — Used only when user logs planting site coordinates; hidden from public feeds; not shared with ad networks).
  - Purchase History (Play Billing subscription state verified via server).
  - **Data is encrypted in transit** = Yes; **Users can request data deletion** = Yes; **No ads / No data sold** = Yes.

---

## 5. Pre-Launch Testing Track
1. Upload `app-release.aab` + `mapping.txt` to **Internal Testing** first.
2. Verify on a physical device:
   - Onboarding completes cleanly without upfront permission popups.
   - Email + Google OAuth login redirects smoothly back into the app.
   - Airplane Mode planting + photo saves, survives force-stop/reboot, and auto-uploads when back online with zero duplicates.
   - Care check-in timeline shows photos, status, and next reminder.
   - Account deletion purges auth + storage objects.
3. Promote to **Closed Testing** (or Production once Play review completes).
