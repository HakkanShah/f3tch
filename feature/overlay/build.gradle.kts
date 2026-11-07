plugins {
    id("f3tch.android.library")
    id("f3tch.android.compose")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.feature.overlay"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.search)
    implementation(projects.core.datastore)
    implementation(projects.feature.search)
    implementation(projects.sources)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    api(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.browser)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
