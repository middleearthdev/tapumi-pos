plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin { jvmToolchain(21) }

// shared vectors with the Go server live in /testdata
tasks.withType<Test>().configureEach {
    systemProperty("pos.testdata", rootProject.file("../testdata").absolutePath)
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.serialization.json)
}
