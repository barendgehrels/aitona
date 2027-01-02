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
        binaries.executable()   // required by the Compose UI test check (CMP-4906), as in the other modules
    }

    compilerOptions {
        optIn.add("kotlin.js.ExperimentalWasmJsInterop")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }    
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        outputModuleName.set("common")
        binaries.executable()   // same as the js target (CMP-4906)
    }
    android {
        namespace = "org.barend.aitona.common"
        compileSdk {
            val sdkParts = libs.versions.android.compileSdk.get().split(".")
            version = release(sdkParts[0].toInt()) {
                minorApiLevel = sdkParts.getOrElse(1) { "0" }.toInt()
            }            
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true   // the Compose resources (strings) in the Android library
        }
        withHostTest {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true   // android.util.Log in Platform.android.kt is not mocked otherwise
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
            implementation(libs.filekit.core)
            implementation(libs.filekit.dialogs)   // the file picker, on every platform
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
        // Everything but the web: the FileKit save dialog (saveTextFile), for Android, iOS and the desktop
        val nonWebMain = create("nonWebMain") {
            dependsOn(commonMain.get())
        }
        androidMain {
            dependsOn(dataStoreMain)
            dependsOn(nonWebMain)
            dependencies { implementation(libs.ktor.client.okhttp) }
        }
        iosMain {
            dependsOn(dataStoreMain)
            dependsOn(nonWebMain)
            dependencies { implementation(libs.ktor.client.darwin) }
        }
        jvmMain {
            dependsOn(dataStoreMain)
            dependsOn(nonWebMain)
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

// The generated config, known at compile time: the service URL, and whether the tree is public.
// -Pcloud_service_url, -Pviewer_public and -Psite_name win (the site name: the Viewer's title). scripts/deploy.sh passes the tree's WORKER_URL and
// VIEWER_PUBLIC (service/wrangler.toml): the web apps always match their own worker. With -Ptree,
// a tree without its own URL fails: never
// the local one by accident. -Pdeploy (scripts/deploy.sh) fails on a URL that isn't https.
// viewer_public is only for a service with VIEWER_PUBLIC (public data); the Studio ignores it.
// All is read through providers, so the configuration cache notices when it changes (a plain
// File read is not tracked: a cached build would keep an old or missing URL).
val tree: String = providers.gradleProperty("tree").orNull?.trim().orEmpty()
val isDeploy: Boolean = providers.gradleProperty("deploy").isPresent
val keyPrefix = if (tree.isEmpty()) "" else "$tree."

val cloudServiceUrl: Provider<String> = providers.gradleProperty("cloud_service_url")
    .orElse("")

val viewerPublic: Provider<Boolean> = providers.gradleProperty("viewer_public")
    .map { it == "true" }
    .orElse(false)

val siteName: Provider<String> = providers.gradleProperty("site_name")
    .orElse("")

val generatedFolder = "generated/kotlin/config"

val generateConfig = tasks.register("generateConfig") {
    val url = cloudServiceUrl
    val isPublic = viewerPublic
    val site = siteName
    val treeName = tree
    val mustBeHttps = isDeploy
    val file = layout.buildDirectory.file("$generatedFolder/AppConfig.kt")
    inputs.property("url", url)
    inputs.property("viewerPublic", isPublic)
    inputs.property("siteName", site)
    inputs.property("deploy", mustBeHttps)
    outputs.file(file)
    doLast {
        val value = url.get()
        val key = if (treeName.isEmpty()) "cloud_service_url" else "$treeName.cloud_service_url"
        if (value.isBlank()) throw GradleException("$key: -Pcloud_service_url")
        if (mustBeHttps && !value.startsWith("https://")) throw GradleException("$key is not https, for a deploy: $value")
        // A Kotlin string literal: the name may contain quotes, backslashes or $
        val siteLiteral = site.get().replace("\\", "\\\\").replace("\"", "\\\"").replace("\$", "\\\$")
        val content = """
            package generated

            internal object AppConfig {
                const val CLOUD_SERVICE_URL: String = "$value"
                const val VIEWER_PUBLIC: Boolean = ${isPublic.get()}
                const val SITE_NAME: String = "$siteLiteral"
            }
        """.trimIndent()
        file.get().asFile.apply { parentFile.mkdirs(); writeText(content) }
    }
}

kotlin.sourceSets.commonMain { kotlin.srcDir(layout.buildDirectory.dir(generatedFolder)) }
tasks.withType<KotlinCompilationTask<*>>().configureEach { dependsOn(generateConfig) }

// Known failure: the Kotlin/Wasm browser test runner crashes before any test runs
// (ClassCastException in the kotlin.test adapter). Re-enable once that is fixed.
tasks.named("wasmJsBrowserTest") { enabled = false }
