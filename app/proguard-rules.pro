# =====================================================================
# DuckBuk Hardened R8 / ProGuard Configuration (Tiny Size + Anti-RE)
# =====================================================================

-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'o'
-overloadaggressively
-mergeinterfacesaggressively

# Strip all logging and Kotlin null-check parameter name strings
# (shrinks DEX, hides variable/method names from decompilers, boosts runtime speed)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int wtf(...);
}

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
}

# Keep ONLY minimal attributes needed by Retrofit & Moshi codegen (NO SourceFile / LineNumberTable!)
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Keep WebRTC native JNI bindings and callbacks intact
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Keep Retrofit service interfaces and generic signatures
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation interface com.duckbuk.app.network.DuckBukApi { *; }

# Keep ONLY Moshi KSP-generated JsonAdapters and @JsonClass models (AppConfig & repos remain obfuscated!)
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keep class **JsonAdapter { *; }
-dontwarn com.squareup.moshi.**

# OkHttp, Okio & Coil
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn coil.**

# Keep Android manifest entrypoints only
-keep public class com.duckbuk.app.DuckBukApplication
-keep public class com.duckbuk.app.MainActivity
-keep public class com.duckbuk.app.service.VoiceCallService
-keep public class com.duckbuk.app.service.ScreenShareService
-keep public class com.duckbuk.app.service.NotificationSyncJobService
-keep public class com.duckbuk.app.service.DuckBukFirebaseMessagingService
