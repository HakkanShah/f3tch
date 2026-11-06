plugins {
    id("f3tch.android.library")
    id("f3tch.android.compose")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.core.designsystem"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.androidx.core.ktx)
    api(libs.compose.material.icons.extended)
}
