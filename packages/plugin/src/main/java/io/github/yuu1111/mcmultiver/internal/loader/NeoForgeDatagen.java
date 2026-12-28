package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.DatagenMode;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.List;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLauncher;

public final class NeoForgeDatagen {
    private NeoForgeDatagen() {}

    public static void configure(Project project, NodeTarget target, String modId,
                                  NeoForgeExtension neoForge) {
        TaskProvider<Task> datagen = DatagenTasks.register(project, target);
        Provider<JavaLauncher> launcher = DatagenTasks.launcher(project);
        DirectoryProperty build = project.getLayout().getBuildDirectory();

        for (DataRun run : runsFor(target.profile().neoForgeDatagen())) {
            Provider<Directory> output = build.dir("generated/" + run.directory());
            createDataRun(neoForge, run, modId, build.dir("run/" + run.directory()), output);
            configureLauncher(project, run.taskName(), launcher);
            datagen.configure(task -> task.dependsOn(run.taskName()));
            DatagenTasks.include(project, output, run.taskName());
        }
    }

    private record DataRun(String type, String name, String taskName, String directory) {}

    private static List<DataRun> runsFor(DatagenMode mode) {
        return switch (mode) {
            case COMBINED -> List.of(new DataRun("data", "data", "runData", "datagen"));
            case SPLIT -> List.of(
                    new DataRun("clientData", "data", "runData", "datagen"),
                    new DataRun("serverData", "serverData", "runServerData", "serverData"));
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
}
