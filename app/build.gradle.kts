import java.util.Properties

plugins {
    id("f3tch.android.application")
    id("f3tch.android.compose")
    id("f3tch.android.hilt")
}

/**
 * OAuth client id is build configuration, not a secret (f3tch is a public
 * client using PKCE), but it is still per-developer, so it is read from an
 * untracked `secrets.properties` and falls back to a placeholder so that a
 * fresh clone builds without any setup.
 */
val secrets = Properties().apply {
    val f = rootProject.file("secrets.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val googleClientId: String = secrets.getProperty("GOOGLE_OAUTH_CLIENT_ID")
    ?: System.getenv("GOOGLE_OAUTH_CLIENT_ID")
    ?: ""

/**
 * Google's installed-app OAuth flow expects the redirect scheme to be the
 * reversed client id. With no client id configured we fall back to a private
 * scheme so the manifest merger still has a value.
 */
val redirectScheme: String = googleClientId
    .removeSuffix(".apps.googleusercontent.com")
    .takeIf { it.isNotBlank() }
    ?.let { "com.googleusercontent.apps.$it" }
    ?: "f3tch.oauth.unconfigured"

android {
    namespace = "com.f3tch"

    defaultConfig {
        applicationId = "com.f3tch"
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Consumed by net.openid:appauth's manifest.
        manifestPlaceholders["appAuthRedirectScheme"] = redirectScheme

        buildConfigField("String", "GOOGLE_OAUTH_CLIENT_ID", "\"$googleClientId\"")
        buildConfigField("String", "OAUTH_REDIRECT_SCHEME", "\"$redirectScheme\"")
        buildConfigField("boolean", "IS_DISTRIBUTABLE", "false")

    }

    /**
     * Release signing comes from an untracked `keystore.properties`. When it is
     * absent we deliberately fall back to the debug key instead of producing an
     * unsigned APK: a release build is the only one with R8 and resource
     * shrinking applied, and it needs to be installable for anyone to measure
     * whether the overlay actually hits its frame budget. Such a build is
     * obviously not distributable, and `isDistributable` records that.
     */
    val releaseKeystore = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val hasReleaseKeystore = releaseKeystore.isNotEmpty()

    signingConfigs {
        if (hasReleaseKeystore) {
            create("upload") {
                storeFile = file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            // Side-by-side with a release build, so both can be installed.
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName(
                if (hasReleaseKeystore) "upload" else "debug",
            )
            isDebuggable = false
            buildConfigField("boolean", "IS_DISTRIBUTABLE", hasReleaseKeystore.toString())
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        // Keep the APK free of the ~70 locales pulled in by AndroidX until
        // f3tch is actually translated.
        localeFilters += listOf("en")
    }

    /**
     * Per-ABI APKs.
     *
     * ### Why this is the single biggest size win available
     *
     * f3tch measures ~16MB as a universal APK, and **85% of that is native
     * code** — almost entirely `libicing.so`, the search engine behind
     * AppSearch's local storage, shipped once per ABI. The DEX is only ~1.9MB
     * compressed, and R8 already strips it well (material-icons-extended, for
     * instance, contributes zero retained classes).
     *
     * A real device needs exactly one ABI. Splitting takes the arm64 APK —
     * which is every modern phone — from ~16MB to ~6MB, without removing a
     * single feature.
     *
     * `isUniversalApk` stays on because a universal APK is still the
     * convenient thing to hand someone for sideloading when you do not know
     * their device, and emulators need x86_64.
     *
     * For Play, `bundleRelease` makes this moot: an App Bundle does the same
     * split server-side and is the required format anyway. This block exists
     * for direct distribution.
     */
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.index)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.network)
    implementation(projects.core.auth)
    implementation(projects.core.search)
    implementation(projects.sources)
    implementation(projects.sync)
    implementation(projects.feature.overlay)
    implementation(projects.feature.search)
    implementation(projects.feature.settings)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.startup)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.work.runtime)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.ext.compiler)

    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    // Robolectric runs the real Android framework on the JVM, with the real
    // Hilt graph. Without a device or KVM this is the only way to catch a
    // startup crash before shipping it.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    // Renders Compose under Robolectric so the design can be looked at, not
    // just compiled. Shipping a UI nobody has seen is how the first build
    // went out with broken insets.
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
}
