plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

val generatedDir = layout.buildDirectory.dir("generated/openapi")

openApiGenerate {
    generatorName.set("kotlin")
    // OkHttp without Ktor keeps the APK small (docs/ANDROID.md → Stack)
    library.set("jvm-okhttp4")
    inputSpec.set(rootProject.file("../api/openapi.yaml").absolutePath)
    outputDir.set(generatedDir.get().asFile.absolutePath)
    packageName.set("id.tapumi.pos.api.generated")
    configOptions.set(
        mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "dateLibrary" to "string",
            "enumUnknownDefaultCase" to "true",
            "omitGradleWrapper" to "true",
            "sourceFolder" to "src/main/kotlin"
        )
    )
    typeMappings.set(mapOf("UUID" to "kotlin.String", "URI" to "kotlin.String"))
    globalProperties.set(mapOf("apiDocs" to "false", "modelDocs" to "false", "apiTests" to "false", "modelTests" to "false"))
}

android {
    namespace = "id.tapumi.pos.api"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addStaticSourceDirectory(generatedDir.get().dir("src/main/kotlin").asFile.path)
    }
}

tasks.named("preBuild") { dependsOn("openApiGenerate") }

dependencies {
    api(libs.okhttp)
    api(libs.serialization.json)
    api(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
