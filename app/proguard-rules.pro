# ---------------------------------------------------------------------------
# f3tch R8 rules
#
# R8 full mode is on (AGP default). Only genuinely reflective or
# externally-referenced things are kept; everything else should shrink.
# ---------------------------------------------------------------------------

# --- kotlinx.serialization -------------------------------------------------
# Serializers are generated as nested classes and looked up reflectively by
# the plugin-generated `serializer()` accessor. Without these, LaunchAction /
# IconRef round-tripping through the index silently fails at runtime — the
# exact kind of bug that only appears in a release build.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
# f3tch's own serializable models, including the sealed subclasses that are
# only ever referenced through polymorphic deserialization.
-keep,includedescriptorclasses class com.f3tch.core.model.** { *; }

# --- AppSearch -------------------------------------------------------------
# AppSearch parcels documents through SafeParcelable, which resolves CREATOR
# fields by name.
-keepclassmembers class androidx.appsearch.** {
    public static final *** CREATOR;
}
-keep class androidx.appsearch.safeparcel.** { *; }

# --- Room ------------------------------------------------------------------
# The generated implementation is instantiated by name from Room.databaseBuilder.
-keep class com.f3tch.core.database.F3tchDatabase_Impl { <init>(); }

# --- WorkManager -----------------------------------------------------------
# Workers are instantiated reflectively by class name from the enqueued
# WorkRequest, so neither the class nor its constructor may be renamed.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(...);
}

# --- Entry points referenced only from the manifest ------------------------
# R8 keeps manifest-referenced classes, but their constructors and the
# AndroidEntryPoint-generated superclasses need to survive too.
-keep class com.f3tch.F3tchApplication { *; }
-keep class com.f3tch.ui.MainActivity { *; }
-keep class com.f3tch.feature.overlay.OverlayService { *; }
-keep class com.f3tch.feature.overlay.F3tchTileService { *; }
-keep class com.f3tch.feature.overlay.OverlayTrampolineActivity { *; }
-keep class com.f3tch.sources.apps.PackageChangeReceiver { *; }
-keep class com.f3tch.sync.BootCompletedReceiver { *; }

# --- AppAuth ---------------------------------------------------------------
# Reads its own configuration out of JSON by field name.
-keep class net.openid.appauth.** { *; }

# --- OkHttp ----------------------------------------------------------------
# OkHttp 5 references optional platform APIs that are absent on Android.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- Keep line numbers for readable crash reports --------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
