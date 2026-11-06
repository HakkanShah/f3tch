plugins {
    id("f3tch.android.library")
    id("f3tch.android.compose")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.feature.settings"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.auth)
    implementation(projects.core.index)
    implementation(projects.sources)
    implementation(projects.sync)
    implementation(projects.core.search)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.browser)
}
