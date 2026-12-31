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

final class ForgeDevelopment {
    private ForgeDevelopment() {}

    static boolean supports(NodeTarget target) {
        return target.usesForgeGradle() && List.of("1.14.4", "1.15.2", "1.16.5").contains(target.minecraft());
    }

    static List<File> direct(Project project, NodeTarget target, Directory output, List<String> mixins) {
        SourceSet main = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets().getByName("main");
        FileCollection roots = roots(project, main);
        TaskProvider<JavaExec> export = project.getTasks().register("exportForgeRuns", JavaExec.class, task -> {
            configure(project, target, task, roots);
            task.args("-PexportRuns=" + output.getAsFile(), "-PmixinConfigs=" + String.join(",", mixins), "exportRuns");
            task.getOutputs().files(output.file("client.args"), output.file("server.args"));
            task.getOutputs().upToDateWhen(ignored -> false);
        });
        for (String side : List.of("Client", "Server")) {
            project.getTasks().register("direct" + side, task -> task.dependsOn(export));
        }
        return List.copyOf(roots.getFiles());
    }

    static void datagen(Project project, NodeTarget target, String modId, SourceSet main) {
        Provider<Directory> output = project.getLayout().getBuildDirectory().dir("generated/datagen");
        FileCollection roots = roots(project, main);
        TaskProvider<JavaExec> run = project.getTasks().register("runData", JavaExec.class, task -> {
            configure(project, target, task, roots);
            task.setGroup("mc-multiver");
            if (project.getTasks().getNames().contains("forgeAccessRules")) {
                task.dependsOn("forgeAccessRules");
                File rules = project.getLayout().getBuildDirectory().file("forge-rules/accesstransformer.cfg").get().getAsFile();
                task.getInputs().file(rules);
                task.args("-PaccessFile=" + rules);
            }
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
        task.getInputs().files(roots);
        task.args("-PmodClasses=" + roots.getAsPath());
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
