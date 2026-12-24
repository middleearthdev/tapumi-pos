plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(21) }

// pure JVM: renderers and the ESC/POS encoder are unit tested without a device (docs/PRINTING.md)
dependencies {
    api(project(":core:money"))
    testImplementation(libs.junit)
}
