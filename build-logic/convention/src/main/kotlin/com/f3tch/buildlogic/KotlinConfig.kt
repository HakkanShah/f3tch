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
            "META-INF/*.kotlin_module",
            "DebugProbesKt.bin",
        ),
    )

    android.testOptions.unitTests.isIncludeAndroidResources = true
    android.testOptions.unitTests.isReturnDefaultValues = true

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
