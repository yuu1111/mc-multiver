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

repositories { mavenCentral() }

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

gradlePlugin {
    plugins.create("multiverE2e") {
        id = "io.github.yuu1111.mcmultiver.e2e"
        implementationClass = "io.github.yuu1111.mcmultiver.e2e.E2ePlugin"
    }
}

tasks.test { useJUnitPlatform() }
