plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin { jvmToolchain(21) }

tasks.withType<Test>().configureEach {
    systemProperty("pos.testdata", rootProject.file("../testdata").absolutePath)
}

dependencies {
    api(project(":core:money"))
    testImplementation(libs.junit)
    testImplementation(libs.serialization.json)
}
