plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.core.datastore"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)

    api(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.turbine)
}
