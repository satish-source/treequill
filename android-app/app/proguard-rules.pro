# Keep WebView JS/Bridge interfaces cleanly
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
