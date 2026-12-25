# Preserve line numbers & file names for readable Play Console & CrashReporter stack traces
-keepattributes SourceFile,LineNumberTable,*Annotation*,InnerClasses
-renamesourcefileattribute SourceFile

# kotlinx.serialization runtime & generated serializers
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.treequill.app.**$$serializer { *; }
-keepclassmembers class dev.treequill.app.** {
    *** Companion;
}
-keepclasseswithmembers class dev.treequill.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Google Play Billing Library
-keep class com.android.billingclient.api.** { *; }
-dontwarn com.android.billingclient.api.**

# OkHttp & DNS-over-HTTPS platform optional checks
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# OpenStreetMap (osmdroid)
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# CameraX & ExifInterface
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# ZXing QR Encoder
-keep class com.google.zxing.** { *; }
