import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    js {
        browser()
        outputModuleName.set("viewer")
        binaries.executable()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        outputModuleName.set("viewer")
        binaries.executable()
    }

    sourceSets {
        webMain.dependencies {
            implementation(libs.wrappers.browser)
        }

        commonMain.dependencies {
            implementation(project(":app:viewer:shared"))

            implementation(libs.compose.ui)
        }
    }
}