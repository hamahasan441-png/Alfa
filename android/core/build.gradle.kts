// Everything that needs no Android API: the message protocol, the job rules,
// the GGUF reader, the verifiers. Plain JVM code, so its tests run in seconds.
plugins { alias(libs.plugins.kotlin.jvm) }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

dependencies { testImplementation(libs.junit) }

tasks.test {
    // -PhostNative=<libalfa_native.so built for this computer> also runs the
    // JNI tests; without it they are reported as skipped, not as passed
    providers.gradleProperty("hostNative").orNull?.let { systemProperty("alfa.native", it) }
    systemProperty("alfa.repo", rootDir.parentFile.absolutePath)
    testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
