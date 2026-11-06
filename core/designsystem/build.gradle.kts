plugins {
    id("f3tch.android.library")
    id("f3tch.android.compose")
}

android {
    namespace = "com.f3tch.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.compose.material.icons.extended)
}
