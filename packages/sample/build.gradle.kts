plugins { id("io.github.yuu1111.mcmultiver.e2e") }

subprojects {
    pluginManager.withPlugin("java") {
        dependencies {
            add("testImplementation", "org.junit.jupiter:junit-jupiter:6.1.3")
            add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher:6.1.3")
        }
        tasks.named<Test>("test") {
            useJUnitPlatform()
            systemProperty("node", project.name)
        }
    }
}

tasks.named("verifyAll") {
    val implementation = gradle.includedBuild("mc-multiver")
    dependsOn(implementation.task(":packages:plugin:build"), implementation.task(":packages:e2e:build"))
}
