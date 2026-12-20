# Keep WebView JavascriptInterface bridges intact under R8 minification
-keepattributes JavascriptInterface
-keepattributes *Annotation*

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class io.github.sudantha1.nexus.core.webview.NexusJsMediaBridge {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class io.github.sudantha1.nexus.core.webview.NexusJsReaderBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.sudantha1.nexus.**$$serializer { *; }
-keepclassmembers class io.github.sudantha1.nexus.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.sudantha1.nexus.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# AndroidX Webkit & MediaSessionCompat
-dontwarn org.chromium.support_lib_boundary.**
-keep class androidx.webkit.** { *; }
