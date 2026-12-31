import groovy.json.JsonSlurper
import io.github.yuu1111.mcmultiver.Artifacts
import io.github.yuu1111.mcmultiver.internal.bytecode.VerifyArtifacts
import java.util.Properties
import org.gradle.api.attributes.java.TargetJvmVersion
import java.util.jar.JarFile
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts
import net.neoforged.moddevgradle.legacyforge.dsl.MixinExtension
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.MethodInsnNode

plugins { id("io.github.yuu1111.mcmultiver.e2e") }

val junit = libs.junit

fun JarFile.text(path: String) = getInputStream(checkNotNull(getEntry(path)) { "$name: missing $path" })
    .bufferedReader().use { it.readText() }

fun JarFile.readClass(path: String) = ClassNode().also { node ->
    getInputStream(checkNotNull(getEntry(path)) { "$name: missing $path" }).use { ClassReader(it).accept(node, 0) }
}

fun AnnotationNode.argument(key: String) = values.chunked(2).single { it.first() == key }.last()

fun String.usesMcpResourcePath() = this == "1.10.2-forge" || this == "1.11.2-forge"

fun String.isLaunchWrapperNode() = usesMcpResourcePath() || this == "1.12.2-forge"

fun JarFile.verifyResourceAccess(node: String) {
    val fabric = node.endsWith("-fabric")
    val location = node.substringBefore('-') in setOf("1.10.2", "1.11.2", "1.12.2", "1.13.2", "1.14.4", "1.15.2")
    val (owner, id, field, method) = when {
        location && fabric -> listOf("net/minecraft/class_2960", "Ljava/lang/String;", "field_13355", "method_12832")
        location -> listOf("net/minecraft/util/ResourceLocation", "Ljava/lang/String;",
                "field_110625_b", "func_110623_a")
        fabric -> listOf("net/minecraft/class_5321", "Lnet/minecraft/class_2960;", "field_25138", "method_29177")
        node == "1.16.5-forge" -> listOf("net/minecraft/util/RegistryKey", "Lnet/minecraft/util/ResourceLocation;",
                "field_240900_c_", "func_240901_a_")
        else -> listOf("net/minecraft/resources/ResourceKey", "Lnet/minecraft/resources/ResourceLocation;",
                "f_135777_", "m_135782_")
    }
    val entry = readClass("example/HelloMultiver.class")
    val instructions = entry.methods.flatMap { it.instructions.toList() }
    check(instructions.filterIsInstance<MethodInsnNode>().any {
        it.owner == owner && it.name == method && it.desc == "()$id"
    }) { "$name: missing $owner.$method()$id" }
    if (fabric || location) {
        check(instructions.filterIsInstance<FieldInsnNode>().any {
            it.owner == owner && it.name == field && it.desc == id
        }) { "$name: missing $owner.$field" }
    }
    if (fabric) {
        val rules = text("mod.accesswidener").lines().map { it.split(Regex("\\s+")) }
        check(listOf("accessWidener", "v2", "intermediary") in rules)
        check(listOf("accessible", "field", owner, field, id) in rules)
        check(listOf("accessible", "method", owner, method, "()$id") in rules)
        val inject = readClass("example/mixin/ResourceKeyMixin.class").methods
            .flatMap { it.visibleAnnotations.orEmpty() }
            .single { it.desc == "Lorg/spongepowered/asm/mixin/injection/Inject;" }
        check(inject.argument("method") == listOf("$method()$id"))
        val at = (inject.argument("at") as List<*>).single() as AnnotationNode
        check(at.argument("target") == "L$owner;$field:$id")
    } else {
        check(entries().asSequence().none { it.name.endsWith(".accesswidener") }) { "$name: unexpected Fabric access widener" }
        val rules = text("META-INF/accesstransformer.cfg").lines().map { it.substringBefore("#").trim() }
        val prefix = "public ${owner.replace('/', '.')} "
        check("$prefix$field" in rules && "$prefix$method()$id" in rules) { "$name: invalid SRG access rules" }
        val config = "hello_multiver.mixins.json"
        check(manifest.mainAttributes.getValue("MixinConfigs") == config)
        if (node.usesMcpResourcePath()) {
            val mod = entry.visibleAnnotations.single { it.desc == "Lnet/minecraftforge/fml/common/Mod;" }
            check(mod.argument("acceptedMinecraftVersions") == "[${node.substringBefore('-')}]")
            val injection = readClass("example/mixin/ResourceKeyMixin.class").methods
                .flatMap { it.visibleAnnotations.orEmpty() }
                .single { it.desc == "Lorg/spongepowered/asm/mixin/injection/Inject;" }
            check(injection.argument("require") == 1) { "$name: expected one required injection" }
        }
        if (node.isLaunchWrapperNode()) {
            check(manifest.mainAttributes.getValue("FMLAT") == "accesstransformer.cfg")
            val (language, japanese) = if (node == "1.10.2-forge") "en_US" to "ja_JP" else "en_us" to "ja_jp"
            check("hello_multiver.greeting=こんにちは、Minecraft！" in text("assets/hello_multiver/lang/$japanese.lang").lines())
            check("hello_multiver.greeting=Hello from Minecraft %s!" in text("assets/hello_multiver/lang/$language.lang").lines())
        }
        val refmap = (JsonSlurper().parseText(text(config)) as Map<*, *>)["refmap"] as String
        val mappings = (JsonSlurper().parseText(text(refmap)) as Map<*, *>)["mappings"] as Map<*, *>
        val mixin = mappings["example/mixin/ResourceKeyMixin"] as Map<*, *>
        val (namedMethod, namedField) = when {
            node.usesMcpResourcePath() -> "getResourcePath" to "resourcePath"
            location -> "getPath" to "path"
            else -> "location" to "location"
        }
        check(mixin["$namedMethod()$id"] == "L$owner;$method()$id")
        check(mixin["L$owner;$namedField:$id"] == "L$owner;$field:$id")
    }
}

subprojects {
    if (name.substringBefore('-') in setOf("1.10.2", "1.11.2", "1.12.2", "1.13.2", "1.14.4", "1.15.2", "1.16.5", "1.17.1", "1.18.2", "1.19.2", "1.20.1")) {
        val node = name
        tasks.withType<VerifyArtifacts>().configureEach {
            doLast { JarFile(archive.get().asFile).use { it.verifyResourceAccess(node) } }
        }
    }
    if (name.isLaunchWrapperNode() || name in setOf("1.13.2-forge", "1.14.4-forge", "1.15.2-forge", "1.16.5-forge")) {
        afterEvaluate {
            extensions.getByType<Artifacts>().forgeMixin("hello_multiver.refmap.json")
            val launchWrapper = name.isLaunchWrapperNode()
            tasks.named<Jar>("jar") {
                manifest.attributes("MixinConfigs" to "hello_multiver.mixins.json")
                if (launchWrapper) manifest.attributes("FMLAT" to "accesstransformer.cfg")
            }
        }
    } else if (!name.endsWith("-fabric")) {
        val mc = name.substringBefore('-')
        val tools = when (mc) {
            "1.17.1" -> listOf("1.2.0")
            "1.18.2" -> listOf("1.2.0", "1.2.10")
            "1.19.2" -> listOf("1.2.0", "1.3.0")
            "1.20.1" -> listOf("1.2.0", "1.3.2")
            else -> emptyList()
        }
        val patcher = when (mc) {
            "1.17.1", "1.18.2" -> "net.minecraftforge:binarypatcher:1.0.12"
            "1.19.2", "1.20.1" -> "net.minecraftforge:binarypatcher:1.1.1"
            "1.21.1" -> "net.neoforged.installertools:binarypatcher:2.1.2"
            "26.4.1" -> "net.neoforged.installertools:binarypatcher:4.0.17"
            else -> error("Unknown patcher for $mc")
        }
        val modules = tools.map { "net.minecraftforge:installertools:$it" } + patcher
        tasks.withType<CreateMinecraftArtifacts>().configureEach {
            doLast {
                val manifest = Properties()
                temporaryDir.resolve("nfrt_artifact_manifest.properties").inputStream().use { manifest.load(it) }
                for (module in modules) {
                    val key = "$module:fatjar"
                    val jar = File(checkNotNull(manifest.getProperty(key)) { "$path: missing $key" })
                    val (_, artifact, version) = module.split(':')
                    check(jar.isFile && jar.name == "$artifact-$version-fatjar.jar") { "$path: invalid $key: $jar" }
                }
            }
        }
    }
    pluginManager.withPlugin("net.neoforged.moddev.legacyforge") {
        val config = "hello_multiver.mixins.json"
        val mixin = extensions.getByType<MixinExtension>()
        mixin.config(config)
        mixin.add(extensions.getByType<SourceSetContainer>()["main"], "hello_multiver.refmap.json")
        dependencies.add("annotationProcessor", "org.spongepowered:mixin:0.8.5:processor")
        tasks.named<Jar>("jar") { manifest.attributes("MixinConfigs" to config) }
    }
    pluginManager.withPlugin("java") {
        val javaVersion = extensions.getByType<JavaPluginExtension>().toolchain.languageVersion
        val launchWrapper = project.name.isLaunchWrapperNode()
        val mixedCaseLocales = project.name == "1.10.2-forge"
        tasks.named<ProcessResources>("processResources") {
            if (launchWrapper) {
                exclude("assets/hello_multiver/lang/*.json")
            }
            if (mixedCaseLocales) {
                rename("en_us\\.lang", "en_US.lang")
                rename("ja_jp\\.lang", "ja_JP.lang")
            }
            inputs.property("mixinJava", javaVersion.map { it.asInt() })
            filesMatching("hello_multiver.mixins.json") {
                expand("mixinJava" to javaVersion.get().asInt())
            }
        }
        val tools = extensions.getByType<JavaToolchainService>()
        val testVersion = javaVersion.map { JavaLanguageVersion.of(maxOf(17, it.asInt())) }
        tasks.named<JavaCompile>("compileTestJava") {
            javaCompiler.set(tools.compilerFor { languageVersion.set(testVersion) })
        }
        tasks.named<Test>("test") {
            javaLauncher.set(tools.launcherFor { languageVersion.set(testVersion) })
            useJUnitPlatform()
            systemProperty("node", project.name)
        }
        for (name in listOf("testCompileClasspath", "testRuntimeClasspath")) {
            configurations.named(name) {
                attributes.attributeProvider(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, testVersion.map { it.asInt() })
            }
        }
        dependencies {
            add("testImplementation", junit.jupiter)
            add("testRuntimeOnly", junit.launcher)
        }

    }
}

tasks.named("verifyAll") {
    val implementation = gradle.includedBuild("mc-multiver")
    dependsOn(implementation.task(":packages:plugin:build"), implementation.task(":packages:e2e:build"))
}
