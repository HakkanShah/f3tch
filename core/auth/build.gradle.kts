plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.core.auth"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.datastore)
    implementation(projects.core.network)
    implementation(libs.okhttp)

    api(libs.appauth)
    implementation(libs.androidx.browser)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
}
