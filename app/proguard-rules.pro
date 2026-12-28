# Preserve line numbers for crash diagnostics while obscuring original filenames.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve native JNI bindings and event callbacks used by libmpv.
-keep class dev.jdtech.mpv.** { *; }
-keepclassmembers class dev.jdtech.mpv.** {
    native <methods>;
    public *;
}

# Keep our MPV observer implementation callbacks intact across R8 obfuscation.
-keep class com.example.player.MpvController {
    public void eventProperty(...);
    public void event(...);
    public void logMessage(...);
}

# Silence optional JVM-only annotations/references from networking libraries.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Strip verbose debug/verbose logs in release builds while keeping warn/error logs.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
