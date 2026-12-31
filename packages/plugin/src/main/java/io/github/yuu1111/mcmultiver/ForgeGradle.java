package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.wrapper.Wrapper;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

final class ForgeGradle {
    private static final String PREPARE = "prepareForgeGradle";
    private static final String WRAPPER = "forgeGradleWrapper";
    private static final String GRADLE_2_14_SHA = "993b4f33b652c689e9721917d8e021cab6bbd3eae81b39ab2fd46fdb19a928d5";
    private static final String GRADLE_4_9_SHA = "e66e69dce8173dd2004b39ba93586a184628bc6c28461bc771d6835f7f9b0d28";
    private static final String GRADLE_4_10_SHA = "8626cbf206b4e201ade7b87779090690447054bc93f052954c78480fa6ed186e";
    private static final String GRADLE_7_SHA = "b586e04868a22fd817c8971330fec37e298f3242eb85c374181b12d637f80302";

    private ForgeGradle() {}

    static void configure(Project project, NodeTarget target) {
        Directory backend = project.getLayout().getBuildDirectory().dir("forge-backend").get();
        Directory export = project.getLayout().getBuildDirectory().dir("forgegradle").get();
        boolean snapshot = target.usesSnapshotMappings();
        project.getTasks().register(WRAPPER, Wrapper.class, task -> {
            if (target.minecraft().equals("1.11.2")) {
                task.setGradleVersion("2.14");
                task.setDistributionSha256Sum(GRADLE_2_14_SHA);
            } else if (List.of("1.12.2", "1.13.2", "1.14.4").contains(target.minecraft())) {
                task.setGradleVersion("4.9");
                task.setDistributionSha256Sum(GRADLE_4_9_SHA);
            } else {
                task.setGradleVersion(snapshot ? "4.10.3" : "7.3.3");
                task.setDistributionSha256Sum(snapshot ? GRADLE_4_10_SHA : GRADLE_7_SHA);
            }
            task.getValidateDistributionUrl().set(false);
            task.setScriptFile(backend.file("gradlew").getAsFile());
            task.setJarFile(backend.file("gradle-wrapper.jar").getAsFile());
        });
        TaskProvider<JavaExec> prepare = project.getTasks().register(PREPARE, JavaExec.class, task -> {
            launcher(project, target, task);
            task.args("exportClasspath");
            task.getOutputs().dir(export);
            task.getOutputs().files(backend.file("build.gradle"), backend.file("settings.gradle"));
            task.doFirst(ignored -> materialize(backend.getAsFile().toPath(), target));
        });
        org.gradle.api.file.ConfigurableFileCollection files = project.files(export.file("minecraft.jar"), export.dir("libraries").getAsFileTree());
        project.getDependencies().add("implementation", files.builtBy(prepare));
        reobfuscate(project, target);
    }

    static void compileWithAccess(Project project, NodeTarget target) {
        if (!project.getTasks().getNames().contains("forgeAccessRules")) {
            return;
        }
        Directory build = project.getLayout().getBuildDirectory().get();
        RegularFile rules = build.file("forge-rules/accesstransformer.cfg");
        Directory output = build.dir("forge-access");
        TaskProvider<JavaExec> transform = project.getTasks().register("forgeAccess", JavaExec.class, task -> {
            launcher(project, target, task);
            task.dependsOn("forgeAccessRules");
            task.getInputs().file(rules);
            task.getOutputs().dir(output);
            task.args("exportClasspath", "-PaccessFile=" + rules.getAsFile());
        });
        project.getTasks().named("compileJava", JavaCompile.class, task -> {
            task.setClasspath(project.files(output.file("minecraft.jar"))
                    .builtBy(transform).plus(task.getClasspath().minus(project.files(build.file("forgegradle/minecraft.jar")))));
        });
    }

    private static String script(NodeTarget target) {
        String resource = target.minecraft().equals("1.11.2") ? "forgegradle/forge2.gradle"
                : target.usesSnapshotMappings() ? "forgegradle/snapshot.gradle" : "forgegradle/build.gradle";
        try (InputStream script = ForgeGradle.class.getResourceAsStream(resource)) {
            return new String(Objects.requireNonNull(script).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static void materialize(Path backend, NodeTarget target) {
        try {
            Files.writeString(backend.resolve("build.gradle"), script(target));
            Files.writeString(backend.resolve("settings.gradle"), "rootProject.name = 'forge-backend'\n");
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    static void launcher(Project project, NodeTarget target, JavaExec task) {
        JavaToolchainService tools = project.getExtensions().getByType(JavaToolchainService.class);
        String snapshot = target.profile().mcpSnapshot();
        JavaLanguageVersion runtime = JavaLanguageVersion.of(snapshot == null ? 17 : 8);
        task.getJavaLauncher().set(tools.launcherFor(spec -> spec.getLanguageVersion().set(runtime)));
        Provider<String> javaHome = tools.launcherFor(spec -> spec.getLanguageVersion().set(JavaLanguageVersion.of(8)))
                .map(java -> java.getMetadata().getInstallationPath().getAsFile().getAbsolutePath());
        Directory backend = project.getLayout().getBuildDirectory().dir("forge-backend").get();
        task.dependsOn(WRAPPER);
        task.setWorkingDir(backend);
        task.getMainClass().set("org.gradle.wrapper.GradleWrapperMain");
        task.classpath(backend.file("gradle-wrapper.jar"));
        task.getInputs().property("forgeGradleBuild", script(target));
        if (snapshot != null) {
            task.args("-PmcpSnapshot=" + snapshot);
        }
        if (target.profile().mcpOnly()) {
            task.args("-PmcpOnly");
        }
        if (target.profile().forgeMixin() != null) {
            task.args("-PmixinVersion=" + target.profile().forgeMixin());
        }
        task.getInputs().file(backend.file("gradle-wrapper.properties"));
        Path home = project.getGradle().getGradleUserHomeDir().toPath();
        if (target.minecraft().equals("1.11.2")) {
            home = home.resolve("fg2-1112");
            task.setMaxHeapSize("2g");
        } else if (target.minecraft().equals("1.12.2")) {
            // FG3 keys the mapped JAR by Forge and snapshot, not the joined input.
            home = home.resolve("mcp-112-fixed");
        }
        task.args("--no-daemon", "--max-workers=2", "--console=plain",
                "--gradle-user-home", home.toFile(),
                "-Porg.gradle.java.installations.auto-download=false",
                "-Porg.gradle.java.installations.paths=" + javaHome.get(),
                "-PmcVersion=" + target.minecraft(), "-PforgeVersion=" + target.dependency(),
                "-PfgVersion=" + target.profile().forgeGradle());
        if (target.profile().launchWrapper()) {
            task.args("-PlaunchWrapper");
        } else {
            task.args("-PinstallerVersion=" + target.profile().installerTools().getFirst(),
                    "-Ppatcher=" + target.profile().binaryPatcher());
        }
        if (project.getGradle().getStartParameter().isOffline()) {
            task.args("--offline");
        }
    }

    static void mixin(Project project, NodeTarget target, String refmap) {
        String external = target.profile().forgeMixin();
        String processor = external == null ? "0.8.5" : external;
        project.getDependencies().add("annotationProcessor", "org.spongepowered:mixin:" + processor + ":processor");
        project.getRepositories().maven(repo -> {
            repo.setUrl(external == null ? "https://maven.neoforged.net/releases/" : "https://maven.minecraftforge.net/");
            repo.content(content -> content.includeModule("org.spongepowered", "mixin"));
        });
        Directory export = project.getLayout().getBuildDirectory().dir("forgegradle").get();
        Directory ap = project.getLayout().getBuildDirectory().dir("forge-mixin").get();
        TaskProvider<JavaCompile> compile = project.getTasks().named("compileJava", JavaCompile.class);
        compile.configure(task -> {
            task.getInputs().file(export.file("named.srg"));
            task.getOutputs().dir(ap);
            task.getOptions().getCompilerArgs().addAll(List.of(
                    "-AreobfSrgFile=" + export.file("named.srg").getAsFile(),
                    "-AoutSrgFile=" + ap.file("mixin.srg").getAsFile(),
                    "-AoutRefMapFile=" + ap.file(refmap).getAsFile()));
        });
        project.getTasks().named("jar", Jar.class, task -> task.from(compile.map(t -> ap.file(refmap))));
        project.getTasks().named("forgeReobfuscate", JavaExec.class, task -> {
            task.getInputs().file(ap.file("mixin.srg"));
            task.args("-PmixinSrg=" + ap.file("mixin.srg").getAsFile());
        });
    }

    private static void reobfuscate(Project project, NodeTarget target) {
        TaskProvider<Jar> dev = project.getTasks().named("jar", Jar.class);
        dev.configure(task -> task.getDestinationDirectory().set(project.getLayout().getBuildDirectory().dir("forge-dev")));
        Provider<RegularFile> input = dev.flatMap(Jar::getArchiveFile);
        Provider<RegularFile> output = project.getLayout().getBuildDirectory().file("forge-reobf/mod.jar");
        TaskProvider<JavaExec> remap = project.getTasks().register("forgeReobfuscate", JavaExec.class, task -> {
            launcher(project, target, task);
            task.dependsOn(PREPARE);
            task.getInputs().file(input);
            task.getInputs().file(project.getLayout().getBuildDirectory().file("forgegradle/named.srg"));
            task.getOutputs().file(output);
            task.args("reobfuscate", "-PinputMod=" + input.get().getAsFile(), "-PoutputMod=" + output.get().getAsFile());
        });
        project.getTasks().register("reobfJar", Jar.class, task -> {
            task.dependsOn(remap);
            task.getArchiveFileName().set(dev.flatMap(Jar::getArchiveFileName));
            task.getManifest().from(dev.get().getManifest());
            task.from(project.zipTree(output), spec -> spec.exclude("META-INF/MANIFEST.MF"));
        });
        project.getTasks().named("assemble", task -> task.dependsOn("reobfJar"));
    }
}
