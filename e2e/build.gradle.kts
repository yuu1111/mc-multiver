plugins { `java-gradle-plugin` }

group = "dev.mcmultiver"
version = "0.1.0"

repositories { mavenCentral() }

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

gradlePlugin {
    plugins.create("multiverE2e") {
        id = "dev.mcmultiver.e2e"
        implementationClass = "dev.mcmultiver.e2e.E2ePlugin"
    }
}

tasks.test { useJUnitPlatform() }
