plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.sources"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(projects.core.index)
    implementation(projects.core.database)
    implementation(projects.core.datastore)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.turbine)
}
