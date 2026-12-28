-keepattributes *Annotation*,Signature
-keep class com.example.youtube.AdblockEngine { *; }
-keep class com.example.youtube.BackgroundWebView { *; }
-keep class com.example.youtube.PlaybackService { *; }
-keep class com.example.youtube.PlaybackBus { *; }
-keep class com.example.youtube.MainActivity$AndroidBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class kotlin.** { *; }
