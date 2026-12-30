-dontobfuscate
-keepattributes *Annotation*
-keep class kotlin.text.** { *; }
-keep class com.example.youtube.AdblockEngine { *; }
-keep class com.example.youtube.BackgroundWebView { *; }
-keep class com.example.youtube.PlaybackService { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}