package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.List;

import net.fabricmc.loom.api.LoomGradleExtensionAPI;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLauncher;

public final class FabricDatagen {
    private FabricDatagen() {}

    public static void configure(Project project, NodeTarget target, String modId) {
        DirectoryProperty build = project.getLayout().getBuildDirectory();
        Provider<Directory> output = build.dir("generated/datagen");
        LoomGradleExtensionAPI loom = project.getExtensions().getByType(LoomGradleExtensionAPI.class);

        createDataRun(loom, target, modId, build.dir("run/datagen"), output);
        Provider<JavaLauncher> launcher = DatagenTasks.launcher(project);
        TaskProvider<JavaExec> runData = project.getTasks().named("runData", JavaExec.class, task ->
                task.getJavaLauncher().set(launcher));
        DatagenTasks.register(project, target).configure(task -> task.dependsOn(runData));
        DatagenTasks.include(project, output, runData.getName());
    }

    private static void createDataRun(LoomGradleExtensionAPI loom, NodeTarget target, String modId,
                                      Provider<Directory> runDirectory, Provider<Directory> output) {
        loom.getRuns().create("data", run -> {
            run.inherit(loom.getRuns().getByName("server"));
            run.getRunDirectory().set(runDirectory);
            MapProperty<String, String> properties = run.getSystemProperties();
            Provider<String> destination = output.map(dir -> dir.getAsFile().getAbsolutePath());
            if (List.of("1.14.4", "1.15.2", "1.16.5").contains(target.minecraft())) {
                properties.put(modId + ".datagen", destination);
                properties.put(modId + ".datagen.only", "true");
            } else {
                properties.put("fabric-api.datagen", "true");
                properties.put("fabric-api.datagen.modid", modId);
                properties.put("fabric-api.datagen.output-dir", destination);
            }
        });
    }
}
