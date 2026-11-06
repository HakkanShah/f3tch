plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.core.common"
}

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.turbine)
}
