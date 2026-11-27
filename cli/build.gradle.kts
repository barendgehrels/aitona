plugins {
    kotlin("jvm")
    application
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":importer"))
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    testImplementation(kotlin("test"))
}

application {
    mainClass.set("aitona.cli.MainKt")
    applicationName = "gedcom-import"
}

tasks.test {
    useJUnitPlatform()
}
