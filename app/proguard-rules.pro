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

-dontwarn javax.annotation.**

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler {
    <init>();
}
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# OkHttp (pulled in transitively by Firebase/gRPC)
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
