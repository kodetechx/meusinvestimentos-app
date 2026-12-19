import java.util.Properties

import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// INV-T-P6-02 / INV-T-62-01: approved references live with the sources; plain test runs compare against them.
roborazzi { outputDir.set(file("src/test/screenshots")) }

/** INV-BR-61: generates the Kotlin color tokens from investimentos-tokens.json. */
abstract class GenerateTokens : DefaultTask() {
    @get:InputFile abstract val tokens: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun run() {
        @Suppress("UNCHECKED_CAST")
        val colors = (JsonSlurper().parse(tokens.get().asFile) as Map<String, Any>)["color"] as Map<String, Map<String, String>>
        val light = colors.getValue("light")
        val dark = colors.getValue("dark")
        require(light.keys == dark.keys) { "light and dark token keys differ: ${(light.keys - dark.keys) + (dark.keys - light.keys)}" }
        fun name(k: String) = k.split("-").mapIndexed { i, p -> if (i == 0) p else p.replaceFirstChar(Char::uppercase) }.joinToString("")
        fun hex(v: String) = "Color(0xFF" + v.removePrefix("#").uppercase() + ")"
        val sb = StringBuilder("// GENERATED from investimentos-tokens.json — do not edit.\npackage com.kodetech.investimentos.ui.theme\n\n")
        sb.append("import androidx.compose.runtime.Immutable\nimport androidx.compose.ui.graphics.Color\n\n@Immutable\ndata class TokenColors(\n")
        light.keys.forEach { sb.append("    val ${name(it)}: Color,\n") }
        sb.append(")\n\n")
        for ((label, map) in listOf("LightTokens" to light, "DarkTokens" to dark)) {
            sb.append("val $label = TokenColors(\n")
            map.forEach { (k, v) -> sb.append("    ${name(k)} = ${hex(v)},\n") }
            sb.append(")\n\n")
        }
        val dir = outputDir.get().asFile.resolve("com/kodetech/investimentos/ui/theme").apply { mkdirs() }
        dir.resolve("Tokens.kt").writeText(sb.toString())
    }
}

val generateTokens = tasks.register<GenerateTokens>("generateTokens") {
    tokens.set(layout.projectDirectory.file("investimentos-tokens.json"))
    outputDir.set(layout.buildDirectory.dir("generated/tokens"))
}

androidComponents {
    onVariants { v -> v.sources.kotlin?.addGeneratedSourceDirectory(generateTokens, GenerateTokens::outputDir) }
}

// Release signing: local.properties (git-ignored) may point to a properties file kept outside the repository with
// storeFile, storePassword, keyAlias and keyPassword. Without it (e.g. in CI) the release APK is built unsigned.
val signing = Properties().also { p ->
    val local = rootProject.file("local.properties")
    if (local.exists()) local.inputStream().use { p.load(it) }
    p.getProperty("release.signing")?.let(::file)?.takeIf { it.exists() }?.inputStream()?.use { p.load(it) }
}

android {
    // PropertyEscape only ever fires on the git-ignored local.properties, which CI does not have
    lint { checkDependencies = true; disable += "PropertyEscape" }
    namespace = "com.kodetech.investimentos"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kodetech.investimentos"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "0.7.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (signing.getProperty("storeFile") != null) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.jvmArgs(
            "--add-opens=java.base/java.io=ALL-UNNAMED",
            "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
            "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
        )
    }
}

dependencies {
    implementation(project(":data"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.biometric)
    implementation(libs.fragment)
    implementation(libs.work.runtime)
    testImplementation(libs.junit4)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
}
