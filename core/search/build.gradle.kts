plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.core.search"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(projects.core.index)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    api(projects.sources)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.turbine)
}
