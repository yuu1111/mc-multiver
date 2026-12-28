package io.github.yuu1111.mcmultiver.e2e;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.provider.ProviderFactory;
import org.gradle.api.tasks.TaskContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;

public final class E2ePlugin implements Plugin<Project> {
    @Override
    public void apply(Project root) {
        if (root != root.getRootProject()) {
            throw new GradleException("Apply io.github.yuu1111.mcmultiver.e2e to the root project");
        }

        ProviderFactory providers = root.getProviders();
        root.getTasks().register("mcE2e", McE2e.class, task -> {
            task.setGroup("verification");
            task.setDescription("Run a scenario with the selected multiver node jar in mc-e2e.");

            task.getModJar().set(providers.provider(() -> selectArchive(root, task))
                    .flatMap(archive -> archive.flatMap(Jar::getArchiveFile)));
            task.getLoader().set(providers.gradleProperty("mcE2e.node")
                    .map(node -> node.substring(node.lastIndexOf('-') + 1)));

            task.getRepoRoot().set(providers.provider(() -> root.file(required(root, "repoRoot")).getAbsolutePath()));
            task.getRunnerJar().fileProvider(providers.provider(() -> root.file(required(root, "runnerJar"))));
            task.getScenario().fileProvider(providers.provider(() -> root.file(required(root, "scenario"))));
            task.getHeadless().set(providers.provider(() -> flag(root, "headless", true)));
            task.getProductionClient().fileProvider(providers.gradleProperty("mcE2e.productionClient").map(root::file));
        });
    }

    private static TaskProvider<Jar> selectArchive(Project root, McE2e task) {
        String node = required(root, "node");
        boolean fabric = node.endsWith("-fabric");
        if (!fabric && !node.endsWith("-neoforge")) {
            throw new GradleException("Unknown mcE2e node: " + node);
        }

        Project target = root.getChildProjects().get(node);
        TaskContainer tasks = target.getTasks();
        boolean remapped = fabric && tasks.getNames().contains("remapJar");
        boolean devJar = flag(root, "devJar", false);
        if (devJar && (!remapped || task.getProductionClient().isPresent())) {
            throw new GradleException("mcE2e.devJar requires a remapped Fabric node and a named development client");
        }
        String archiveTask = remapped && !devJar ? "remapJar" : "jar";
        return tasks.named(archiveTask, Jar.class);
    }

    private static String required(Project root, String name) {
        String value = root.getProviders().gradleProperty("mcE2e." + name).getOrElse("");
        if (value.isBlank()) {
            throw new GradleException("Pass -PmcE2e." + name + "=<value>");
        }
        return value;
    }

    private static boolean flag(Project root, String name, boolean fallback) {
        String value = root.getProviders().gradleProperty("mcE2e." + name).getOrElse(Boolean.toString(fallback));
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new GradleException("Expected -PmcE2e." + name + "=true or false");
        };
    }
}
