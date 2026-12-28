package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.JavaExec;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaToolchainService;
import java.util.List;

public final class NeoForgeDatagen {
    private NeoForgeDatagen() {}

    public static void configure(Project project, NodeTarget target, String modId,
                                  NeoForgeExtension neo, JavaPluginExtension java) {
        var data = project.getTasks().register("datagen", task -> {
            task.setGroup("mc-multiver");
            task.setDescription("Generate resources for " + target.id());
        });
        var launcher = project.getExtensions().getByType(JavaToolchainService.class)
                .launcherFor(java.getToolchain());
        var types = target.dataType().equals("clientData") ? List.of("clientData", "serverData")
                : List.of(target.dataType());
        for (String type : types) {
            boolean server = type.equals("serverData");
            String directory = server ? "serverData" : "datagen";
            String taskName = server ? "runServerData" : "runData";
            var output = project.getLayout().getBuildDirectory().dir("generated/" + directory);
            neo.getRuns().create(server ? "serverData" : "data", run -> {
                run.getType().set(type);
                run.getGameDirectory().set(project.getLayout().getBuildDirectory().dir("run/" + directory));
                run.getProgramArguments().addAll("--mod", modId, "--all", "--output",
                        output.get().getAsFile().getAbsolutePath());
            });
            project.getTasks().withType(JavaExec.class).configureEach(task -> {
                if (task.getName().equals(taskName)) task.getJavaLauncher().set(launcher);
            });
            data.configure(task -> task.dependsOn(taskName));
            project.getTasks().named("jar", Jar.class, task -> {
                task.mustRunAfter(taskName);
                task.from(output, spec -> {
                    spec.exclude(".cache/**");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                });
            });
        }
    }
}
