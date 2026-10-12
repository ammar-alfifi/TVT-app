# Retrofit
-keepattributes Signature
-keepattributes *Annotation*

# kotlinx-serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.alfifi.tvtracker.core.**$$serializer { *; }
-keepclassmembers class com.alfifi.tvtracker.core.** {
    *** Companion;
}
-keepclasseswithmembers class com.alfifi.tvtracker.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}
