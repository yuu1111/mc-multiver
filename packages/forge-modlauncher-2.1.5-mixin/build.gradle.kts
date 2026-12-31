plugins { `java-base` }

repositories {
    maven("https://maven.minecraftforge.net")
    mavenCentral()
}

val launcher = sourceSets.create("launcher")
val engine = sourceSets.create("engine")
val userdev = sourceSets.create("userdev")
val isolatedRuntime = configurations.create("isolatedRuntime") { isTransitive = false }
val mixin = "org.spongepowered:mixin:0.8.5@jar"

dependencies {
    add(launcher.compileOnlyConfigurationName, "net.minecraftforge:forge:1.13.2-25.0.223:launcher@jar")
    add(launcher.compileOnlyConfigurationName, "cpw.mods:modlauncher:2.1.5@jar")
    add(launcher.compileOnlyConfigurationName, "org.ow2.asm:asm-tree:6.2")
    add(launcher.compileOnlyConfigurationName, "net.minecraftforge:forgespi:0.13.0@jar")
    add(engine.compileOnlyConfigurationName, launcher.output)
    add(engine.compileOnlyConfigurationName, files(launcher.compileClasspath))
    add(engine.compileOnlyConfigurationName, mixin)
    add(userdev.compileOnlyConfigurationName, launcher.output)
    add(userdev.compileOnlyConfigurationName, files(launcher.compileClasspath))
    add(userdev.compileOnlyConfigurationName, files(providers.gradleProperty("userdevMinecraft")))
    isolatedRuntime(mixin)
    isolatedRuntime("org.ow2.asm:asm-util:6.2")
    isolatedRuntime("org.ow2.asm:asm-analysis:6.2")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
    options.compilerArgs.add("-proc:none")
}

fun archive(source: SourceSet) = tasks.register<Jar>(source.jarTaskName) {
    archiveFileName.set("forge-modlauncher-2.1.5-${source.name}.jar")
    from(source.output)
}

val launcherJar = archive(launcher)
val engineJar = archive(engine)
val dependenciesForLaunch = tasks.register<Copy>("dependenciesForLaunch") {
    from(isolatedRuntime)
    into(layout.buildDirectory.dir("libs"))
}

tasks.assemble { dependsOn(launcherJar, engineJar, dependenciesForLaunch) }
archive(userdev).configure { dependsOn(tasks.assemble) }
