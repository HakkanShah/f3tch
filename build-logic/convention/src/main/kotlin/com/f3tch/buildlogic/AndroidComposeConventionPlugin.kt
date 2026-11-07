package com.f3tch.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

/**
 * Enables Compose for a module that has already applied the application or
 * library convention, and wires the Compose BOM so no module pins Compose
 * artifact versions by hand.
 */
class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        val android = extensions.findByName("android") as? CommonExtension
            ?: error("f3tch.android.compose requires f3tch.android.application or f3tch.android.library")
        android.buildFeatures.compose = true

        /**
         * Compose compiler reports, behind `-PcomposeMetrics`.
         *
         * These are how a Compose performance claim stops being an opinion:
         * the compiler emits, per module, which composables are skippable,
         * which are restartable, and which parameters it considers unstable.
         * An unstable parameter on a row in a list that rebuilds on every
         * keystroke is the difference between recomposing one row and
         * recomposing all of them.
         *
         * Off by default because the reports cost build time and are only
         * useful when someone is reading them.
         *
         *   ./gradlew assembleRelease -PcomposeMetrics
         */
        if (providers.gradleProperty("composeMetrics").isPresent) {
            extensions.configure<ComposeCompilerGradlePluginExtension> {
                val dir = layout.buildDirectory.dir("compose-reports")
                reportsDestination.set(dir)
                metricsDestination.set(dir)
            }
        }

        dependencies {
            val bom = libs.lib("compose-bom")
            add("implementation", platform(bom))
            add("androidTestImplementation", platform(bom))
            add("implementation", libs.lib("compose-runtime"))
            add("implementation", libs.lib("compose-ui"))
            add("implementation", libs.lib("compose-ui-graphics"))
            add("implementation", libs.lib("compose-foundation"))
            add("implementation", libs.lib("compose-animation"))
            add("implementation", libs.lib("compose-material3"))
            add("implementation", libs.lib("compose-ui-tooling-preview"))
            add("debugImplementation", libs.lib("compose-ui-tooling"))
            add("implementation", libs.lib("kotlinx-collections-immutable"))
        }
    }
}
