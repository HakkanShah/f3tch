plugins {
    id("f3tch.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.f3tch.core.model"
}

dependencies {
    /**
     * Compose *runtime* only, for `@Immutable`. Not compose-ui: the domain
     * model must not be able to reach a UI type. The annotation lives here
     * rather than on wrapper types in the UI layer because stability is a
     * property of the data, and duplicating every model into a UI mirror to
     * express it would be worse.
     */
    api(platform(libs.compose.bom))
    api(libs.compose.runtime)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.collections.immutable)
}
