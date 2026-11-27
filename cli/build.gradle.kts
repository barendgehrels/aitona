import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

// Runs on any JDK from 11 on, not only on the one Gradle uses
kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
java {
    targetCompatibility = JavaVersion.VERSION_11
}

dependencies {
    implementation(project(":importer"))
    implementation(project(":core"))   // the service's media interface
    implementation(libs.sqlite.jdbc)
    testImplementation(libs.kotlin.test)
}

application {
    mainClass.set("org.barend.aitona.cli.MainKt")
    applicationName = "gedcom-import"
}

tasks.test {
    useJUnitPlatform()
}
