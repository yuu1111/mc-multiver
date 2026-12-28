plugins { id("io.github.yuu1111.mcmultiver.e2e") }

val junit = libs.junit

subprojects {
    pluginManager.withPlugin("java") {
        dependencies {
            add("testImplementation", junit.jupiter)
            add("testRuntimeOnly", junit.launcher)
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
