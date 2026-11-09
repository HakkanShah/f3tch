plugins {
    id("f3tch.android.library")
    id("f3tch.android.compose")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.feature.search"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.search)
    implementation(projects.core.datastore)
    implementation(projects.core.database)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.androidx.browser)

    testImplementation(libs.turbine)
}
