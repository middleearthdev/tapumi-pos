plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "id.tapumi.pos.auth"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
}

// shared PIN vectors with the Go server live in /testdata
tasks.withType<Test>().configureEach {
    systemProperty("pos.testdata", rootProject.file("../testdata").absolutePath)
}

dependencies {
    implementation(libs.argon2kt)
    api(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.bouncycastle)
    testImplementation(libs.serialization.json)
}
