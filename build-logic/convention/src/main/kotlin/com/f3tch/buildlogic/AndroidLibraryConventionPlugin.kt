package com.f3tch.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        extensions.configure<LibraryExtension> {
            configureAndroidKotlin(this)
            buildFeatures {
                buildConfig = false
            }
            defaultConfig {
                /**
                 * net.openid:appauth declares a `<data android:scheme="${appAuthRedirectScheme}">`
                 * in its own manifest, and a placeholder has to be resolvable in
                 * *every* module whose manifest merge includes it — which is any
                 * module that transitively depends on :core:auth, including their
                 * unit-test manifests. The real redirect scheme is set in :app from
                 * the OAuth client id; this placeholder exists only so library
                 * merges succeed, and is never used to receive a redirect.
                 */
                manifestPlaceholders["appAuthRedirectScheme"] = "f3tch.library.placeholder"
            }
        }
    }
}
