package com.f3tch.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/**
 * Shared Android + Kotlin configuration applied by every f3tch module.
 *
 * Two AGP 9 details worth knowing when reading this:
 *
 *  1. AGP 9 provides built-in Kotlin support, so the standalone
 *     `org.jetbrains.kotlin.android` plugin must never be applied — AGP fails
 *     the build if it is. The `kotlin { }` extension configured below is the
 *     one AGP itself contributes.
 *  2. `CommonExtension` is no longer generic and exposes plain properties
 *     rather than the `foo { }` lambda overloads that only the concrete
 *     `ApplicationExtension` / `LibraryExtension` types carry, hence the
 *     property-access style here.
 */
internal fun Project.configureAndroidKotlin(android: CommonExtension) {
    android.compileSdk = libs.int("compileSdk")
    android.defaultConfig.minSdk = libs.int("minSdk")

    android.compileOptions.sourceCompatibility = JavaVersion.VERSION_17
    android.compileOptions.targetCompatibility = JavaVersion.VERSION_17

    android.packaging.resources.excludes.addAll(
        listOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
            // AndroidX ships per-artifact licences at META-INF/androidx/*/LICENSE.txt,
            // which the rooted patterns above do not match.
            "META-INF/**/LICENSE.txt",
            "META-INF/**/NOTICE.txt",
            "META-INF/versions/**",
            "META-INF/*.kotlin_module",
            "DebugProbesKt.bin",
        ),
    )

    android.testOptions.unitTests.isIncludeAndroidResources = true
    android.testOptions.unitTests.isReturnDefaultValues = true

    android.testOptions.unitTests.all { test ->
        /**
         * Gradle 9 fails a test task that discovers nothing. Several f3tch
         * modules are intentionally test-free — pure DI wiring, Compose-only
         * UI, and `:core:model`, which is data classes and enums — and failing
         * the whole build because they have no JVM tests would be noise rather
         * than signal. The algorithmic cores (matching, ranking, merging,
         * redaction, sync policy, rate limiting) are where the tests are, and
         * CI asserts the total count so a silently-vanishing suite is still
         * caught.
         */
        test.failOnNoDiscoveredTests.set(false)
        test.testLogging {
            events("failed")
            showStackTraces = true
        }
        // Tests are pure JVM and parallel-safe; one fork per core cuts the
        // whole-suite time roughly in half on CI.
        test.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)

        /**
         * Robolectric reaches into JDK internals to emulate the Android
         * runtime (`ApplicationSharedMemory` on API 36 needs raw
         * `FileDescriptor` access). Since JDK 17 the module system blocks
         * that unless the packages are explicitly opened, and the failure is
         * an opaque "perhaps JRE has changed?" rather than anything that
         * points at the cause.
         */
        test.jvmArgs(
            "--add-opens=java.base/java.lang=ALL-UNNAMED",
            "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
            "--add-opens=java.base/java.io=ALL-UNNAMED",
            "--add-opens=java.base/java.util=ALL-UNNAMED",
            "--add-opens=java.base/java.net=ALL-UNNAMED",
            "--add-opens=java.base/java.security=ALL-UNNAMED",
            "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
            "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED",
        )
    }

    extensions.configure<KotlinAndroidProjectExtension> {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.addAll("-Xjsr305=strict")
        }
    }

    dependencies {
        add("testImplementation", libs.lib("junit"))
        add("testImplementation", libs.lib("truth"))
        add("testImplementation", libs.lib("kotlinx-coroutines-test"))
    }
}
