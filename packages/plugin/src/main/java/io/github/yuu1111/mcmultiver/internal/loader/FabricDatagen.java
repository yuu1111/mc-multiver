package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import net.fabricmc.loom.api.LoomGradleExtensionAPI;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;

public final class FabricDatagen {
    private FabricDatagen() {}

    public static void configure(Project project, NodeTarget target, String modId) {
        DirectoryProperty build = project.getLayout().getBuildDirectory();
        Provider<Directory> output = build.dir("generated/datagen");
        LoomGradleExtensionAPI loom = project.getExtensions().getByType(LoomGradleExtensionAPI.class);

        createDataRun(loom, modId, build.dir("run/datagen"), output);
        TaskProvider<JavaExec> runData = configureLauncher(project);

        project.getTasks().register("datagen", task -> {
            task.setGroup("mc-multiver");
            task.setDescription("Generate resources for " + target.id());
            task.dependsOn(runData);
        });
        includeGeneratedResources(project, output, runData);
    }

    private static void createDataRun(LoomGradleExtensionAPI loom, String modId,
                                      Provider<Directory> runDirectory, Provider<Directory> output) {
        loom.getRuns().create("data", run -> {
            run.inherit(loom.getRuns().getByName("server"));
            run.getRunDirectory().set(runDirectory);
            MapProperty<String, String> properties = run.getSystemProperties();
            properties.put("fabric-api.datagen", "true");
            properties.put("fabric-api.datagen.modid", modId);
            properties.put("fabric-api.datagen.output-dir", output.map(dir -> dir.getAsFile().getAbsolutePath()));
        });
    }

    private static TaskProvider<JavaExec> configureLauncher(Project project) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        Provider<JavaLauncher> launcher = project.getExtensions().getByType(JavaToolchainService.class)
                .launcherFor(java.getToolchain());
        return project.getTasks().named("runData", JavaExec.class, task ->
                task.getJavaLauncher().set(launcher));
    }

    private static void includeGeneratedResources(Project project, Provider<Directory> output,
                                                  TaskProvider<JavaExec> runData) {
        project.getTasks().named("jar", Jar.class, task -> {
            task.mustRunAfter(runData);
            task.from(output, spec -> {
                spec.exclude(".cache/**");
                spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
            });
        });
    }
}
