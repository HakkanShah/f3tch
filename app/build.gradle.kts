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

        resourceConfigurations += listOf("en")
    }

    signingConfigs {
        // Release signing is supplied by CI / the developer via keystore.properties.
        val ksProps = Properties().apply {
            val f = rootProject.file("keystore.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        if (ksProps.isNotEmpty()) {
            create("release") {
                storeFile = file(ksProps.getProperty("storeFile"))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
            // Overlay latency is measured on release builds only.
            isDebuggable = false
        }
    }

    buildFeatures {
        buildConfig = true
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
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
}
