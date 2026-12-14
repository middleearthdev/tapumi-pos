plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "id.tapumi.pos.db"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
}

// exported schemas are checked in; every version needs a numbered Migration, never destructive fallback
room { schemaDirectory("$projectDir/schemas") }

dependencies {
    api(libs.room.runtime)
    api(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
}
