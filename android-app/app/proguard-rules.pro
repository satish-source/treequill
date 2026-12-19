# Keep kotlinx.serialization serializers & R8 cleanly configured
-keepattributes *Annotation*, InnerClasses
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
