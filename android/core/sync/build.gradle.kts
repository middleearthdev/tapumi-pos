plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "id.tapumi.pos.sync"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
}

dependencies {
    api(project(":core:api"))
    api(project(":core:auth"))
    api(project(":core:db"))
    api(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
}
