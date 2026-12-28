plugins {
    `java-gradle-plugin`
    checkstyle
}

checkstyle {
    toolVersion = "10.26.1"
    sourceSets = listOf(project.sourceSets.main.get())
}

group = "io.github.yuu1111.mcmultiver"
version = "0.1.0"

repositories {
    maven("https://maven.neoforged.net/releases") { content { includeGroupByRegex("net[.]neoforged.*") } }
    maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
    gradlePluginPortal()
    mavenCentral()
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))

dependencies {
    implementation("net.neoforged:moddev-gradle:2.0.152")
    implementation("net.fabricmc:fabric-loom:1.20.2")
    implementation("org.ow2.asm:asm-tree:9.8")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

gradlePlugin {
    plugins.create("multiver") {
        id = "io.github.yuu1111.mcmultiver"
        implementationClass = "io.github.yuu1111.mcmultiver.MultiverPlugin"
    }
}

tasks.test { useJUnitPlatform() }
