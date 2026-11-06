plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.core.network"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.database)

    api(libs.okhttp)
    debugImplementation(libs.okhttp.logging)
    api(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
}
