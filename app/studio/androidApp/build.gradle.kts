import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

val keyStore = providers.gradleProperty("org.barend.key.store").orNull
if (keyStore == null) {
    logger.warn("No org.barend.key.store in ~/.gradle/gradle.properties: the release APK is unsigned")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":app:studio:shared"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.filekit.dialogs)   // FileKit.init(activity) in MainActivity

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "org.barend.aitona.studio"
    compileSdk {
        val sdkParts = libs.versions.android.compileSdk.get().split(".")
        version = release(sdkParts[0].toInt()) {
            minorApiLevel = sdkParts.getOrElse(1) { "0" }.toInt()
        }            
    }

    defaultConfig {
        applicationId = "org.barend.aitona.studio"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        if (keyStore != null) {
            create("release") {
                storeFile = file(keyStore)
                storePassword = providers.gradleProperty("org.barend.store.password").get()
                keyAlias = providers.gradleProperty("org.barend.key.alias").get()
                keyPassword = providers.gradleProperty("org.barend.key.password").get()
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
