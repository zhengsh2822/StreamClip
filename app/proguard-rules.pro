# ProGuard rules for StreamClip

# FFmpeg Kit (arthenica v8.1)
-keep class com.arthenica.ffmpegkit.** { *; }
-dontwarn com.arthenica.ffmpegkit.**

# Media3
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# AndroidX：不能整体 -keep，否则 R8 无法移除未使用的 AndroidX 类（dex 体积膨胀）。
# AndroidX 自身已带 consumer rules，R8 会正确处理；这里只做缺引用静音。
-dontwarn androidx.**

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Keep ViewBinding classes
-keep class * implements androidx.viewbinding.ViewBinding {
    public static *** bind(android.view.View);
    public static *** inflate(android.view.LayoutInflater);
}

# Keep classes with JNI / reflection
-keepclassmembers class * {
    native <methods>;
}

# Keep exceptions for crash reporting
-keep public class * extends java.lang.Exception
