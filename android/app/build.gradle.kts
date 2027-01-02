import groovy.json.JsonOutput
import groovy.json.JsonSlurper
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
        versionCode = 17
        versionName = "0.14.0-dev"
        ndk { abiFilters += "arm64-v8a"; if (providers.gradleProperty("alfa.emulator").isPresent) abiFilters += "x86_64" }
    }
    flavorDimensions += "access"
    productFlavors {
        // No INTERNET permission: an imported model or the built-in sample.
        create("offline") { dimension = "access" }
        // The app people use. It reaches a provider only after they connect one.
        create("connected") { dimension = "access"; applicationId = "org.alfa.mobile" }
    }
    buildFeatures { compose = true }
    // Packed already.
    androidResources { noCompress += listOf("whl", "zip") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencyLocking { lockAllConfigurations() }
// Python for WebAssembly, its libraries, what turns TypeScript into JavaScript, and what draws. They go into
// the app as files for Lab.kt, never as code of the app itself.
val engine = configurations.create("engine") { isCanBeConsumed = false }
val pyodide = "314.0.8"
val libraries = rootProject.file("python-libraries.txt").readLines().filter { it.isNotBlank() }
val more = rootProject.file("python-extra.json")
dependencies {
    implementation(project(":phonemodel"))
    engine("npm:pyodide:$pyodide@tgz")
    engine("npm:amaro:1.3.0@tgz")
    // Draw diagrams, formulas and candles in a page of Draw.kt that has no network.
    engine("npm:mermaid:13.0.0@tgz")
    engine("npm:katex:0.19.1@tgz")
    engine("npm:lightweight-charts:5.4.0@tgz")
    libraries.forEach { engine("pyodide-library:${it.removeSuffix(".whl")}:$pyodide@whl") }
    @Suppress("UNCHECKED_CAST") (JsonSlurper().parse(more) as Map<String, Map<String, Any>>).forEach { (name, it) -> engine("pypi:${name.replace('-', '_')}:${it["version"]}@whl") }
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

abstract class EngineAssets : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val parts: ConfigurableFileCollection
    @get:Input abstract val version: Property<String>
    /** What the lock of Python must say about libraries that are not its own. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val extra: RegularFileProperty
    @get:OutputDirectory abstract val out: DirectoryProperty
    @get:javax.inject.Inject abstract val archives: ArchiveOperations
    @get:javax.inject.Inject abstract val files: FileSystemOperations

    @TaskAction
    fun run() {
        val python = parts.single { it.name.startsWith("pyodide-") }
        // Gradle adds the version of the release to a library's own file name.
        val tail = "-${version.get()}.whl"
        fun wheel(name: String) = if (name.endsWith(tail)) name.removeSuffix(tail) + ".whl" else name.removeSuffix(".whl") + "-py3-none-any.whl"
        @Suppress("UNCHECKED_CAST") val more = (JsonSlurper().parse(extra.get().asFile) as Map<String, Map<String, Any>>).mapValues { (name, it) ->
            val file = parts.single { f -> f.name == "${name.replace('-', '_')}-${it["version"]}.whl" }
            val sum = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { b -> "%02x".format(b) }
            it + mapOf("name" to name, "file_name" to wheel(file.name), "sha256" to sum, "install_dir" to "site", "package_type" to "package", "unvendored_tests" to false)
        }
        files.sync {
            into(out)
            into("run/py") {
                from(archives.tarTree(python)) {
                    include("package/pyodide.mjs", "package/pyodide.asm.mjs", "package/pyodide.asm.wasm", "package/python_stdlib.zip", "package/pyodide-lock.json")
                    eachFile { path = "run/py/$name" }
                }
                from(parts.filter { it.extension == "whl" }) { rename(::wheel) }
            }
            into("run/ts") { from(archives.tarTree(parts.single { it.name.startsWith("amaro-") })) { include("package/dist/internal.js"); eachFile { path = "run/ts/$name" } } }
            into("draw") {
                fun from(name: String) = archives.tarTree(parts.single { it.name.startsWith("$name-") })
                from(from("mermaid")) { include("package/dist/mermaid.min.js"); eachFile { path = "draw/$name" } }
                from(from("lightweight-charts")) { include("package/dist/lightweight-charts.standalone.production.js"); eachFile { path = "draw/charts.js" } }
                from(from("katex")) { include("package/dist/katex.min.js", "package/dist/katex.min.css", "package/dist/fonts/*.woff2"); eachFile { path = "draw/katex/" + path.substringAfter("package/dist/") } }
            }
            includeEmptyDirs = false
        }
        // The list of libraries names only those that are here.
        val lock = out.file("run/py/pyodide-lock.json").get().asFile
        @Suppress("UNCHECKED_CAST") val all = JsonSlurper().parse(lock) as MutableMap<String, Any>
        @Suppress("UNCHECKED_CAST") val packages = all["packages"] as Map<String, Map<String, Any>>
        val here = parts.filter { it.extension == "whl" }.map { wheel(it.name) }.toSet()
        val kept = (packages + more).filterValues { it["file_name"] in here }
        check(kept.size == here.size) { "A library is not in the lock of this Python." }
        kept.forEach { (name, p) -> (p["depends"] as List<*>).forEach { check(it.toString().lowercase() in kept) { "$name needs $it" } } }
        all["packages"] = kept
        lock.writeText(JsonOutput.toJson(all))
    }
}
val engineAssets = tasks.register<EngineAssets>("engineAssets") { parts.from(engine); version = pyodide; extra = more }
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(engineAssets, EngineAssets::out) }

// Resolve original runtime artifacts, before dexing and resource merging.
tasks.register("pilotInventory") {
    // Include external dependencies of local libraries, excluding their generated classes.
    fun external(c: Configuration) = c.incoming.artifactView {
        componentFilter { it is org.gradle.api.artifacts.component.ModuleComponentIdentifier }
    }.artifacts
    val artifacts = listOf(external(configurations.getByName("offlineDebugRuntimeClasspath")), external(engine))
    val output = layout.buildDirectory.file("reports/pilot-runtime.sha256")
    outputs.file(output)
    inputs.files(artifacts.map { it.artifactFiles })
    doLast {
        val lines = artifacts.flatMap { it.artifacts }.map { item ->
            val module = item.id.componentIdentifier as org.gradle.api.artifacts.component.ModuleComponentIdentifier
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
            "$hash  ${module.displayName}  ${item.file.name}"
        }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.sortedBy { it.substringAfter("  ") }.joinToString("\n", postfix = "\n"))
        }
    }
}
