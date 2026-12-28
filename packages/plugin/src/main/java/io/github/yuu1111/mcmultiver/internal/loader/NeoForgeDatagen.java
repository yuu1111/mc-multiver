package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.List;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;

public final class NeoForgeDatagen {
    private NeoForgeDatagen() {}

    public static void configure(Project project, NodeTarget target, String modId,
                                  NeoForgeExtension neoForge, JavaPluginExtension java) {
        TaskProvider<Task> datagen = project.getTasks().register("datagen", task -> {
            task.setGroup("mc-multiver");
            task.setDescription("Generate resources for " + target.id());
        });
        Provider<JavaLauncher> launcher = project.getExtensions().getByType(JavaToolchainService.class)
                .launcherFor(java.getToolchain());
        DirectoryProperty build = project.getLayout().getBuildDirectory();

        for (DataRun run : runsFor(target.dataType())) {
            Provider<Directory> output = build.dir("generated/" + run.directory());
            createDataRun(neoForge, run, modId, build.dir("run/" + run.directory()), output);
            configureLauncher(project, run.taskName(), launcher);
            datagen.configure(task -> task.dependsOn(run.taskName()));
            includeGeneratedResources(project, output, run.taskName());
        }
    }

    private record DataRun(String type, String name, String taskName, String directory) {}

    private static List<DataRun> runsFor(String type) {
        DataRun server = new DataRun("serverData", "serverData", "runServerData", "serverData");
        DataRun primary = new DataRun(type, "data", "runData", "datagen");
        return switch (type) {
            case "clientData" -> List.of(primary, server);
            case "serverData" -> List.of(server);
            default -> List.of(primary);
        };
    }

    private static void createDataRun(NeoForgeExtension neoForge, DataRun run, String modId,
                                      Provider<Directory> gameDirectory, Provider<Directory> output) {
        neoForge.getRuns().create(run.name(), config -> {
            config.getType().set(run.type());
            config.getGameDirectory().set(gameDirectory);
            config.getProgramArguments().addAll("--mod", modId, "--all", "--output",
                    output.get().getAsFile().getAbsolutePath());
        });
    }

    private static void configureLauncher(Project project, String taskName, Provider<JavaLauncher> launcher) {
        project.getTasks().withType(JavaExec.class).configureEach(task -> {
            if (task.getName().equals(taskName)) {
                task.getJavaLauncher().set(launcher);
            }
        });
    }

    private static void includeGeneratedResources(Project project, Provider<Directory> output, String taskName) {
        project.getTasks().named("jar", Jar.class, task -> {
            task.mustRunAfter(taskName);
            task.from(output, spec -> {
                spec.exclude(".cache/**");
                spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
            });
        });
    }
}
