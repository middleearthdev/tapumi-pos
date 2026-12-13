plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "id.tapumi.pos.register"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
    buildFeatures { compose = true }
}

// shared register parts only; edition modules depend on this, never on each other (docs/ANDROID.md)
dependencies {
    api(project(":core:designsystem"))
    api(project(":core:money"))
    api(project(":core:db"))
    api(project(":core:sales"))
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
}
