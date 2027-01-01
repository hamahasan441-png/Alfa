// Adapted from FOT 8b5295ab. Keep the LiteRT Kotlin 2.4 API behind a Java boundary.
plugins { id("com.android.library") }

android {
    namespace = "com.fot.core.phonemodel"
    compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencyLocking { lockAllConfigurations() }
val liteRt = "com.google.ai.edge.litertlm:litertlm-android:0.19.1"
// The library holds code of many others, whose licences ask that their notices go with it. They are a file of the AAR that Android leaves out.
val libraryFile = configurations.create("litertlmFile") { isTransitive = false }
abstract class CopyNotices @Inject constructor(private val archives: ArchiveOperations, private val files: FileSystemOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val library: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty
    @TaskAction fun copy() {
        files.sync {
            from(archives.zipTree(library.singleFile)) { include("THIRD_PARTY_NOTICE.txt", "LICENSE"); rename { if (it == "LICENSE") "LITERT-LM-LICENSE.txt" else "LITERT-LM-NOTICES.txt" } }
            into(output.dir("licenses"))
        }
        check(output.file("licenses/LITERT-LM-NOTICES.txt").get().asFile.length() > 0) { "The library has no notices." }
    }
}
val copyNotices = tasks.register<CopyNotices>("copyLibraryNotices") { library.from(libraryFile) }
androidComponents.onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyNotices::output) }

dependencies {
    libraryFile("$liteRt@aar")
    // This Java bridge uses callbacks, not Flow or reflection-based tools.
    implementation(liteRt) { isTransitive = false }
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.20")
}
