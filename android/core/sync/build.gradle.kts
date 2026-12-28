plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "id.tapumi.pos.sync"
    compileSdk = 37
    defaultConfig {
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

// support export vector shared with the Go tool lives in /testdata
tasks.withType<Test>().configureEach {
    systemProperty("pos.testdata", rootProject.file("../testdata").absolutePath)
}

dependencies {
    api(project(":core:api"))
    api(project(":core:auth"))
    api(project(":core:db"))
    api(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(project(":core:sales"))
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.junit)
}
