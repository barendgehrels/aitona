import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import java.util.Properties

// Shared by the viewer and the studio: the foundation (network, messages) and the tree view
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    applyDefaultHierarchyTemplate()   // explicitly, because we add a source set of our own (dataStoreMain)

    iosArm64()
    iosSimulatorArm64()
    jvm()
    js {
        browser()
        outputModuleName.set("common")
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        outputModuleName.set("common")
    }
    android {
        namespace = "org.barend.aitona.common"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true   // the Compose resources (strings) in the Android library
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.components.resources)   // decodeToImageBitmap
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.coroutines)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.contentNegotiation)
            implementation(libs.ktor.serialization.json)
            implementation(libs.kotlinx.serialization)
        }
        // Local storage: DataStore once, for Android, iOS and the desktop; the web has localStorage.
        // create(), because 'val x by creating' is deprecated since Gradle 9.6
        val dataStoreMain = create("dataStoreMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.androidx.datastore.preferences)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain {
            dependsOn(dataStoreMain)
            dependencies { implementation(libs.ktor.client.okhttp) }
        }
        iosMain {
            dependsOn(dataStoreMain)
            dependencies { implementation(libs.ktor.client.darwin) }
        }
        jvmMain {
            dependsOn(dataStoreMain)
            dependencies { implementation(libs.ktor.client.java) }
        }
        webMain.dependencies {
            implementation(libs.ktor.client.js)
            implementation(libs.wrappers.browser)
        }
    }
}

// The texts of both apps, in composeResources/values* (English, Dutch, German, French, Italian)
compose.resources {
    packageOfResClass = "org.barend.aitona.resources"
}

// The generated config: the service URL, known at compile time.
// secret.properties, in the root, in .gitignore: cloud_service_url=http://localhost:8787
// -P wins; a missing URL fails only this task.
// Both are read through providers, so the configuration cache notices when they change
// (a plain File read is not tracked: a cached build would keep an old or missing URL).
val secretFile = rootProject.layout.projectDirectory.file("secret.properties")
val cloudServiceUrl: Provider<String> = providers.gradleProperty("cloud_service_url")
    .orElse(
        providers.fileContents(secretFile).asText.map { text ->
            Properties().apply { load(text.reader()) }.getProperty("cloud_service_url").orEmpty().trim()
        },
    )
    .orElse("")

val generatedFolder = "generated/kotlin/config"

val generateConfig = tasks.register("generateConfig") {
    val url = cloudServiceUrl
    val file = layout.buildDirectory.file("$generatedFolder/AppConfig.kt")
    inputs.property("url", url)
    outputs.file(file)
    doLast {
        val value = url.get()
        if (value.isBlank()) throw GradleException("cloud_service_url: not in secret.properties, and no -P")
        val content = """
            package generated

            internal object AppConfig {
                const val CLOUD_SERVICE_URL: String = "$value"
            }
        """.trimIndent()
        file.get().asFile.apply { parentFile.mkdirs(); writeText(content) }
    }
}

kotlin.sourceSets.commonMain { kotlin.srcDir(layout.buildDirectory.dir(generatedFolder)) }
tasks.withType<KotlinCompilationTask<*>>().configureEach { dependsOn(generateConfig) }
