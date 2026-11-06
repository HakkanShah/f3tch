plugins {
    id("f3tch.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.core.model"
}

dependencies {
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.collections.immutable)
}
