# Standart Android ve Kotlin kuralları
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# Gson rules
-keep class com.avtgelt.marmaroty.data.** { *; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Ignore all warnings (helps bypass non-fatal R8 issues with missing optional libraries)
-ignorewarnings

# MongoDB / BSON / Reactor / Micrometer
# These are often used in the MongoDB Kotlin driver and cause R8 errors if not handled
-keep class org.bson.** { *; }
-keep class com.mongodb.** { *; }
-dontwarn org.bson.**
-dontwarn com.mongodb.**
-dontwarn com.mongodb.client.**
-dontwarn javax.annotation.**
-dontwarn com.mongodb.reactivestreams.client.**
-dontwarn io.micrometer.**
-dontwarn reactor.core.publisher.FluxMetrics**
-dontwarn reactor.util.Metrics**
-dontwarn reactor.core.publisher.MonoMetrics**
-dontwarn reactor.core.publisher.ParallelFluxMetrics**
-dontwarn io.micrometer.context.**
-dontwarn reactor.util.context.ReactorContextAccessor
-dontwarn reactor.blockhound.**
-dontwarn reactor.core.scheduler.ReactorBlockHoundIntegration

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler {
    <init>();
}
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Retrofit & OkHttp
-keep class retrofit2.** { *; }
-keep interface retrofit2.** { *; }
-dontwarn retrofit2.**
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Google Play Services & Firebase
-keep class com.google.android.gms.** { *; }
-keep class com.google.firebase.** { *; }
-dontwarn com.google.android.gms.**
-dontwarn com.google.firebase.**

# Data Binding
-keep class androidx.databinding.** { *; }
-dontwarn androidx.databinding.**

# Marmarotay Core Logic & Security
-keep class com.avtgelt.marmaroty.** { *; }

# Enum handling
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.avtgelt.marmaroty.data.ReportType { *; }

# General AndroidX
-keep public class androidx.** { public *; }

# Billing Library R8 Kotlin Metadata workaround
-keep class com.android.billingclient.api.** { *; }
-keep class kotlin.Metadata { *; }
