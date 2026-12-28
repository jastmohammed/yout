-keep class com.example.youtube.AdblockEngine { *; }
-keep class com.example.youtube.MainActivity$AndroidBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}