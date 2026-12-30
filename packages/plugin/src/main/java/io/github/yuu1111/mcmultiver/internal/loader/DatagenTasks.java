package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;

public final class DatagenTasks {
    private DatagenTasks() {}

    public static TaskProvider<Task> register(Project project, NodeTarget target) {
        return project.getTasks().register("datagen", task -> {
            task.setGroup("mc-multiver");
            task.setDescription("Generate resources for " + target.id());
        });
    }

    static Provider<JavaLauncher> launcher(Project project) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        return project.getExtensions().getByType(JavaToolchainService.class).launcherFor(java.getToolchain());
    }

    public static void include(Project project, Provider<Directory> output, String runTask) {
        project.getTasks().named("jar", Jar.class, task -> {
            task.mustRunAfter(runTask);
            task.from(output, spec -> {
                spec.exclude(".cache/**");
                spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
            });
        });
    }
}
