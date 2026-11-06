plugins {
    `kotlin-dsl`
}

group = "com.f3tch.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.compose.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    implementation(libs.room.gradlePlugin)
    implementation(libs.hilt.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "f3tch.android.application"
            implementationClass = "com.f3tch.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "f3tch.android.library"
            implementationClass = "com.f3tch.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = "f3tch.android.compose"
            implementationClass = "com.f3tch.buildlogic.AndroidComposeConventionPlugin"
        }
        register("androidHilt") {
            id = "f3tch.android.hilt"
            implementationClass = "com.f3tch.buildlogic.AndroidHiltConventionPlugin"
        }
        register("androidRoom") {
            id = "f3tch.android.room"
            implementationClass = "com.f3tch.buildlogic.AndroidRoomConventionPlugin"
        }
    }
}
