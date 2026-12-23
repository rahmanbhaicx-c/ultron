# Keep OkHttp and Kotlin metadata intact if minification is enabled later
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep WebView JavascriptInterface bridge methods intact under R8/ProGuard
-keepattributes JavascriptInterface
-keepattributes *Annotation*
-keepclassmembers class com.ultron.assistant.ui.components.UltronBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep optional AccessibilityService entry point intact
-keep class com.ultron.assistant.accessibility.UltronAccessibilityService { *; }
