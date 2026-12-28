group = "io.github.yuu1111.mcmultiver"
version = "0.1.0"

extensions.configure<JavaPluginExtension> {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

val mainSources = extensions.getByType<SourceSetContainer>().named("main")
extensions.configure<CheckstyleExtension> {
    toolVersion = "10.26.1"
    sourceSets = listOf(mainSources.get())
}

tasks.named<Test>("test") { useJUnitPlatform() }
