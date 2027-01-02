// Adapted from FOT 8b5295ab. Keep the LiteRT Kotlin 2.4 API behind a Java boundary.
plugins { id("com.android.library") }

// llama.cpp, which runs GGUF files. It is built here from its released source, which gradle/verification-metadata.xml pins.
val llama = "1.3.0"
val llamaFile = configurations.create("llamaSource") { isTransitive = false }
val llamaHome = layout.buildDirectory.dir("llama")

android {
    namespace = "com.fot.core.phonemodel"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    defaultConfig {
        minSdk = 29
        // A phone needs the one, the emulator of the tests the other.
        val emulator = providers.gradleProperty("alfa.emulator").isPresent
        ndk { abiFilters += if (emulator) "x86_64" else "arm64-v8a" }
        externalNativeBuild { cmake {
            targets += "alfa-gguf"
            // Opened by name while the app runs, so nothing that is built asks for them.
            if (!emulator) targets += listOf("8.0_1", "8.2_1", "8.2_2", "8.6_1", "9.0_1", "9.2_1", "9.2_2").map { "ggml-cpu-android_armv$it" }
            // Without the optimiser a model would be many times slower, so a development build has it too.
            arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_shared", "-DLLAMA_DIR=${llamaHome.get().asFile.path}/llama.cpp-$llama")
        } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencyLocking { lockAllConfigurations() }
val liteRt = "com.google.ai.edge.litertlm:litertlm-android:0.19.1"
// The library for .litertlm files holds code of many others, whose licences ask that their notices go with it. They are a file of the AAR that Android leaves out.
val libraryFile = configurations.create("litertlmFile") { isTransitive = false }
abstract class CopyNotices @Inject constructor(private val archives: ArchiveOperations, private val files: FileSystemOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val library: ConfigurableFileCollection
    /** The source of llama.cpp, unpacked. It also holds the JSON library of Niels Lohmann. */
    @get:Internal abstract val source: DirectoryProperty
    @get:OutputDirectory abstract val output: DirectoryProperty
    @TaskAction fun copy() {
        files.sync {
            from(archives.zipTree(library.singleFile)) { include("THIRD_PARTY_NOTICE.txt", "LICENSE"); rename { if (it == "LICENSE") "LITERT-LM-LICENSE.txt" else "LITERT-LM-NOTICES.txt" } }
            from(source.dir("LICENSE")) { rename { "LLAMA-CPP-MIT.txt" } }
            from(source.dir("licenses/LICENSE-jsonhpp")) { rename { "NLOHMANN-JSON-MIT.txt" } }
            into(output.dir("licenses"))
        }
        check(output.file("licenses/LITERT-LM-NOTICES.txt").get().asFile.length() > 0) { "The library has no notices." }
    }
}
val unpackLlama = tasks.register<Sync>("unpackLlama") {
    from(llamaFile.elements.map { tarTree(it.single()) })
    // Only what the library is built from. Gradle does not see by itself when this list changes.
    val parts = listOf("CMakeLists.txt", "LICENSE", "licenses/**", "cmake/**", "include/**", "src/**", "ggml/**", "common/**", "vendor/**").map { "*/$it" }
    include(parts)
    inputs.property("parts", parts)
    includeEmptyDirs = false
    into(llamaHome)
}
tasks.configureEach { if (name.startsWith("configureCMake") || name.startsWith("buildCMake") || name.startsWith("generateJsonModel")) dependsOn(unpackLlama) }
val copyNotices = tasks.register<CopyNotices>("copyLibraryNotices") { dependsOn(unpackLlama); library.from(libraryFile); source = llamaHome.map { it.dir("llama.cpp-$llama") } }
androidComponents.onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyNotices::output) }

dependencies {
    libraryFile("$liteRt@aar")
    llamaFile("ggml-org:llama.cpp:$llama@tar.gz")
    // This Java bridge uses callbacks, not Flow or reflection-based tools.
    implementation(liteRt) { isTransitive = false }
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.20")
}
