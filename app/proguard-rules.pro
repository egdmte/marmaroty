# Standart Android ve Kotlin kuralları
# Line numbers stay for crash reports (decoded with the mapping file); file names don't
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# Our own code is renamed (user, 2026-11-03: "obfuscate the user facing codes"), except what is
# looked up by name at run time:
# - Gson saves automations, saved routes and synced items on the phone and on the server by
#   field name: renaming a field would make existing data unreadable
-keepclassmembers class com.avtgelt.marmaroty.data.** { <fields>; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
# - Gson reads List<…> from these anonymous TypeToken subclasses' generic signatures
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken
# - Enum constants are saved by name (Gson) and read back with valueOf (automation blocks)
-keepclassmembers enum com.avtgelt.marmaroty.** { <fields>; }
# - Firestore writes a station report through its getters
-keep class com.avtgelt.marmaroty.data.StationReport { *; }
# - The login page calls the WebView bridge by its method names
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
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
