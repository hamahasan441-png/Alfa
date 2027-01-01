import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "org.alfa.mobile"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "org.alfa.mobile.pilot"
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    flavorDimensions += "access"
    productFlavors {
        // No INTERNET permission: only the sample answers.
        create("offline") { dimension = "access" }
        // The app people use. It reaches a provider only after they connect one.
        create("connected") { dimension = "access"; applicationId = "org.alfa.mobile" }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencyLocking { lockAllConfigurations() }
dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.compose.ui:ui:1.7.8")
    implementation("com.google.code.gson:gson:2.11.0")
    // Only the @Preview annotation, for the editor. Nothing of it goes into the app.
    compileOnly("androidx.compose.ui:ui-tooling-preview:1.7.8")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.7.8")
}

// Resolve original runtime artifacts, before dexing and resource merging.
tasks.register("pilotInventory") {
    val runtime = configurations.named("offlineDebugRuntimeClasspath")
    val output = layout.buildDirectory.file("reports/pilot-runtime.sha256")
    outputs.file(output)
    inputs.files(runtime)
    doLast {
        val lines = runtime.get().resolvedConfiguration.resolvedArtifacts.map { item ->
            val digest = MessageDigest.getInstance("SHA-256")
            item.file.inputStream().buffered().use { source ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            "$hash  ${item.moduleVersion.id}  ${item.file.name}"
        }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.sortedBy { it.substringAfter("  ") }.joinToString("\n", postfix = "\n"))
        }
    }
}
