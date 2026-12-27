plugins { `java-gradle-plugin` }

group = "dev.mcmultiver"
version = "0.1.0"

repositories {
    maven("https://maven.neoforged.net/releases") { content { includeGroupByRegex("net[.]neoforged.*") } }
    gradlePluginPortal()
    mavenCentral()
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(21))

dependencies {
    implementation("net.neoforged:moddev-gradle:2.0.152")
    implementation("org.ow2.asm:asm-tree:9.8")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

gradlePlugin {
    plugins.create("multiver") {
        id = "dev.mcmultiver"
        implementationClass = "dev.mcmultiver.MultiverPlugin"
    }
}

tasks.test { useJUnitPlatform() }
