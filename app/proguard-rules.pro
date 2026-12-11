# TeTi — R8 / ProGuard keep rules
# Release builds run with isMinifyEnabled = true and isShrinkResources = true.

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes SourceFile,LineNumberTable

# --- kotlinx.serialization ---
-keep,includedescriptorclasses class com.teti.iptv.**$$serializer { *; }
-keepclassmembers class com.teti.iptv.** {
    *** Companion;
}
-keepclasseswithmembers class com.teti.iptv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class com.teti.iptv.** { *; }
-keep,includedescriptorclasses class <1> implements kotlinx.serialization.Serializable { *; }
-dontwarn kotlinx.serialization.**

# --- Retrofit / OkHttp ---
-keepattributes Signature
-keep class retrofit2.** { *; }
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# --- Room ---
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# --- Hilt / Dagger ---
-keep class dagger.hilt.** { *; }
-keep class com.google.dagger.** { *; }
-keep class * extends dagger.hilt.android.AndroidEntryPoint { *; }
-dontwarn dagger.hilt.**

# --- Media3 ExoPlayer + FFmpeg decoder ---
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class io.put.** { *; }
-dontwarn io.put.**
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- Coil ---
-dontwarn coil3.**
-keep class coil3.** { *; }

# --- Firebase Crashlytics / Billing ---
-dontwarn com.google.firebase.**
-keep class com.google.firebase.crashlytics.** { *; }
-dontwarn com.android.billingclient.**
-keep class com.android.billingclient.** { *; }

# --- WorkManager ---
-keep class * extends androidx.work.ListenableWorker { *; }
-dontwarn androidx.work.**
