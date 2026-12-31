package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.loader.DatagenTasks;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;

import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.FileCollection;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

final class ForgeDevelopment {
    private ForgeDevelopment() {}

    static boolean supports(NodeTarget target) {
        return target.usesForgeGradle() && List.of("1.10.2", "1.11.2", "1.12.2", "1.13.2", "1.14.4", "1.15.2", "1.16.5").contains(target.minecraft());
    }

    static List<File> direct(Project project, NodeTarget target, Directory output, List<String> mixins) {
        SourceSet main = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets().getByName("main");
        FileCollection roots = roots(project, main);
        TaskProvider<JavaExec> export = project.getTasks().register("exportForgeRuns", JavaExec.class, task -> {
            configure(project, target, task, roots);
            task.args("-PexportRuns=" + output.getAsFile(), "-PmixinConfigs=" + String.join(",", mixins), "exportRuns");
            task.getOutputs().files(output.file("client.args"), output.file("server.args"));
            if (target.minecraft().equals("1.12.2")) {
                task.getOutputs().files(output.file("client.env"), output.file("server.env"));
            }
            task.getOutputs().upToDateWhen(ignored -> false);
        });
        String adapter = target.profile().forgeAdapter();
        if (adapter != null) {
            forgeAdapter(project, export, adapter, !target.profile().launchWrapper());
        }
        for (String side : List.of("Client", "Server")) {
            project.getTasks().register("direct" + side, task -> task.dependsOn(export));
        }
        return List.copyOf(roots.getFiles());
    }

    private static void forgeAdapter(Project project, TaskProvider<JavaExec> export, String module,
                                     boolean userdevJar) {
        File multiver = project.getGradle().includedBuild("mc-multiver").getProjectDir();
        File adapter = new File(multiver, "packages/" + module);
        File libraries = new File(adapter, "build/libs");
        File minecraft = project.getLayout().getBuildDirectory().file("forgegradle/minecraft.jar").get().getAsFile();
        Project owner = userdevJar ? project : project.getRootProject();
        String name = userdevJar ? "prepareForgeModLauncherAdapter" : "prepareForgeLaunchWrapperAdapter";
        if (!owner.getTasks().getNames().contains(name)) {
            JavaToolchainService tools = project.getExtensions().getByType(JavaToolchainService.class);
            registerAdapter(owner, name, multiver, adapter, libraries, tools, userdevJar ? minecraft : null);
        }
        TaskProvider<JavaExec> build = owner.getTasks().named(name, JavaExec.class);
        export.configure(task -> {
            task.dependsOn(build);
            task.getInputs().dir(libraries);
            task.args("-PforgeAdapter=" + libraries);
        });
    }

    private static void registerAdapter(Project project, String name, File multiver, File adapter,
                                        File libraries, JavaToolchainService tools, File minecraft) {
        project.getTasks().register(name, JavaExec.class, task -> {
            task.getJavaLauncher().set(tools.launcherFor(spec -> spec.getLanguageVersion().set(JavaLanguageVersion.of(25))));
            task.setWorkingDir(adapter);
            task.classpath(new File(multiver, "gradle/wrapper/gradle-wrapper.jar"));
            task.getMainClass().set("org.gradle.wrapper.GradleWrapperMain");
            task.args("--no-daemon", "--max-workers=2");
            if (minecraft != null) {
                task.dependsOn("prepareForgeGradle");
                task.args("-PuserdevMinecraft=" + minecraft, "userdevJar");
                task.getInputs().file(minecraft);
            } else {
                task.args("assemble");
            }
            task.getInputs().files(new File(adapter, "src"), new File(adapter, "build.gradle.kts"));
            task.getOutputs().dir(libraries);
        });
    }

    static void datagen(Project project, NodeTarget target, String modId, SourceSet main) {
        if (target.profile().mcpOnly()) {
            return;
        }
        Provider<Directory> output = project.getLayout().getBuildDirectory().dir("generated/datagen");
        FileCollection roots = roots(project, main);
        TaskProvider<JavaExec> run = project.getTasks().register("runData", JavaExec.class, task -> {
            configure(project, target, task, roots);
            task.setGroup("mc-multiver");
            task.args("-PexportRuns=true", "-PdataMod=" + modId,
                    "-PdataOutput=" + output.get().getAsFile(), "runData");
        });
        DatagenTasks.register(project, target).configure(task -> task.dependsOn(run));
        DatagenTasks.include(project, output, run.getName());
    }

    private static FileCollection roots(Project project, SourceSet main) {
        // Classes first would hide mods.toml from Forge 36’s exploded mod locator.
        return project.files(main.getOutput().getResourcesDir(), main.getOutput().getClassesDirs());
    }

    private static void configure(Project project, NodeTarget target, JavaExec task, FileCollection roots) {
        ForgeGradle.launcher(project, target, task);
        task.dependsOn("classes", "prepareForgeGradle");
        if (project.getTasks().getNames().contains("forgeAccessRules")) {
            task.dependsOn("forgeAccessRules");
            File rules = project.getLayout().getBuildDirectory().file("forge-rules/accesstransformer.cfg").get().getAsFile();
            task.getInputs().file(rules);
            task.args("-PaccessFile=" + rules);
        }
        task.getInputs().files(roots);
        task.args("-PmodClasses=" + roots.getAsPath());
        if (target.usesForgeGradle22()) {
            task.args("-PassetIndexSha1=" + target.profile().assetIndexSha1());
            return;
        }
        String script = script();
        task.getInputs().property("developmentScript", script);
        task.doFirst(ignored -> {
            try {
                Files.writeString(task.getWorkingDir().toPath().resolve("development.gradle"), script);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        });
    }

    private static String script() {
        try (InputStream input = ForgeDevelopment.class.getResourceAsStream("forgegradle/development.gradle")) {
            return new String(Objects.requireNonNull(input).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
