// Standalone GEDCOM importer: pure Kotlin, no platform dependencies.
// All code lives in commonMain so it can later be compiled for other
// targets (e.g. JS/Wasm for Cloudflare, or the KMP app).
plugins {
    kotlin("multiplatform")
}

kotlin {
    jvmToolchain(17)
    jvm()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
