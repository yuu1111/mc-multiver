plugins {
    `java-gradle-plugin`
    checkstyle
}

apply(from = rootProject.file("gradle/plugin-conventions.gradle.kts"))

repositories { mavenCentral() }

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

gradlePlugin {
    plugins.create("multiverE2e") {
        id = "io.github.yuu1111.mcmultiver.e2e"
        implementationClass = "io.github.yuu1111.mcmultiver.e2e.E2ePlugin"
    }
}
