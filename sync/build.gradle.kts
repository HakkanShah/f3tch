plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
}

android {
    namespace = "com.f3tch.sync"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.index)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.sources)

    api(libs.androidx.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.ext.compiler)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.turbine)
}
