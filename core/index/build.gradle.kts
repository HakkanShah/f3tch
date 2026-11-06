plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.core.index"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)

    api(libs.androidx.appsearch)
    implementation(libs.androidx.appsearch.localstorage)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.turbine)
}
