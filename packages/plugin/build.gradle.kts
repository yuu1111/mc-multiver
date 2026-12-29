plugins {
    `java-gradle-plugin`
    checkstyle
}

apply(from = rootProject.file("gradle/plugin-conventions.gradle.kts"))

repositories {
    maven("https://maven.neoforged.net/releases") { content { includeGroupByRegex("net[.]neoforged.*") } }
    maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation("net.neoforged:moddev-gradle:2.0.152")
    implementation("net.neoforged:srgutils:1.0.10")
    implementation("net.fabricmc:fabric-loom:1.20.2")
    implementation("org.ow2.asm:asm-tree:9.8")
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

gradlePlugin {
    plugins.create("multiver") {
        id = "io.github.yuu1111.mcmultiver"
        implementationClass = "io.github.yuu1111.mcmultiver.MultiverPlugin"
    }
}
