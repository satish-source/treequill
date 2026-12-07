# Treequill Android App

Android wrapper application (`dev.treequill.app`) for [https://treequill.pages.dev](https://treequill.pages.dev), supporting:
- Fullscreen Treequill workspace (`/app`)
- Camera proof capture (both in-app WebRTC camera view and native Android rear camera `ACTION_IMAGE_CAPTURE`)
- GPS site coordinates (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`)
- Offline fallback screen and pull-to-refresh

## Building the APK

### Option 1: Automatic APK build on GitHub Actions (No Android Studio needed)
1. Push to `main`.
2. Open **GitHub -> Actions -> Treequill Android APK**.
3. Click **Run workflow** (or open the latest completed run) and download **`Treequill-Android-APK`** (`app-debug.apk`).

### Option 2: Open locally in Android Studio
1. Open the `android-app/` folder in **Android Studio**.
2. Wait for Gradle Sync (`JDK 17`, `compileSdk 35`), then choose **Build -> Build Bundle(s) / APK(s) -> Build APK(s)** (or **Generate Signed App Bundle / APK** for Google Play Store `.aab`).
