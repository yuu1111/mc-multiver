plugins { `java-base` }

repositories {
    maven("https://libraries.minecraft.net") { content { includeModule("net.minecraft", "launchwrapper") } }
    maven("https://maven.minecraftforge.net") { content { includeModule("org.spongepowered", "mixin") } }
    mavenCentral()
}

val launcher = sourceSets.create("launcher")
val engine = sourceSets.create("engine")
val isolatedRuntime = configurations.create("isolatedRuntime") { isTransitive = false }

dependencies {
    add(launcher.compileOnlyConfigurationName, "net.minecraft:launchwrapper:1.12@jar")
    add(engine.compileOnlyConfigurationName, launcher.output)
    add(engine.compileOnlyConfigurationName, files(isolatedRuntime))
    isolatedRuntime("org.spongepowered:mixin:0.8.5@jar")
    isolatedRuntime("com.google.guava:guava:21.0@jar")
    isolatedRuntime("org.ow2.asm:asm-debug-all:5.2@jar")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
    options.compilerArgs.add("-proc:none")
}

fun archive(source: SourceSet) = tasks.register<Jar>(source.jarTaskName) {
    archiveFileName.set("forge-launchwrapper-1.12-${source.name}.jar")
    from(source.output)
}

val launcherJar = archive(launcher)
val engineJar = archive(engine)
val dependenciesForLaunch = tasks.register<Copy>("dependenciesForLaunch") {
    from(isolatedRuntime)
    into(layout.buildDirectory.dir("libs"))
}

tasks.assemble { dependsOn(launcherJar, engineJar, dependenciesForLaunch) }
