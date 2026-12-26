plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    js {
        nodejs()                                // close to the Workers runtime
        outputModuleName.set("aitona")          // a stable file name for index.js
        binaries.executable()                   // a .js file to run, not a library
    }
    compilerOptions {
        optIn.add("kotlin.js.ExperimentalWasmJsInterop")
    }    
    sourceSets {
        jsMain.dependencies {
            implementation(project(":core"))
            implementation(project(":importer"))
            implementation(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.serialization)
            implementation(libs.wrappers.browser)
        }
        jsTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
