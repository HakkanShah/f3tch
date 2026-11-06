plugins {
    id("f3tch.android.library")
    id("f3tch.android.hilt")
    id("f3tch.android.room")
}

android {
    namespace = "com.f3tch.core.database"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.androidx.core.ktx)
}
