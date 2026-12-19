# Treequill Native Android App (Kotlin + Jetpack Compose)

Native offline-first Android application (`dev.treequill.app`) built with **Kotlin, Jetpack Compose (Material 3), SQLite offline queue, WorkManager background sync, CameraX, GPS LocationManager, ZXing QR Codes, and native PDF generation** backed directly by your **Supabase** project.

## Highlights
- **Offline-First Field Engine:** Plantings and compressed proof photos (EXIF GPS stripped, max 1600px / <= 5 MB) are saved locally in SQLite + `filesDir/proof_photos/` whenever signal drops, then automatically uploaded in the background via `SyncWorker` (`WorkManager`) as soon as connectivity returns.
- **In-App CameraX + Phone Camera + Gallery:** Capture site proof photos right inside the app without background Activity loss, plus full portrait EXIF orientation normalization.
- **AndroidKeyStore Encrypted Sessions & Google OAuth:** Supabase tokens are encrypted in `AES-256-GCM` backed by `AndroidKeyStore`. Google login opens Chrome Custom Tabs and returns cleanly via `dev.treequill.app://auth/callback` PKCE exchange.
- **Native PDF Certificates, QR Stake Tags & Local Notifications:** Generate printable A4 Certificate PDFs and QR stake tags offline via Android `PdfDocument` (`Downloads/Treequill/` + Share Sheet) and schedule local care reminder notifications via `ReminderNotificationWorker`.

## Supabase Setup Checklist
1. Ensure [../supabase/UPGRADE_DATABASE.sql](../supabase/UPGRADE_DATABASE.sql) has been executed in Supabase SQL Editor.
2. In **Supabase Dashboard → Authentication → URL Configuration → Redirect URLs**, add:
   - `dev.treequill.app://auth/callback`
   - `https://treequill.pages.dev/**`

## Building the APK / Play Store `.aab`

### Option 1: GitHub Actions (No local Android SDK needed)
1. In **GitHub → Settings → Secrets and variables → Actions**, add:
   - `PUBLIC_SUPABASE_URL`
   - `PUBLIC_SUPABASE_ANON_KEY`
   - *(Optional for signed release APK / Play Store `.aab`)* `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`
2. Push to `main`, then open **GitHub → Actions → Treequill Android APK** and download **`Treequill-Android-APK`** (or **`Treequill-Android-Release`**).

### Option 2: Open locally in Android Studio
1. Ensure `.env` exists in the repo root (copied from `.env.example` with `PUBLIC_SUPABASE_URL` and `PUBLIC_SUPABASE_ANON_KEY`).
2. Open `android-app/` in **Android Studio** (JDK 17, `compileSdk 35`) and click **Run** or **Build → Build APK(s)**.
