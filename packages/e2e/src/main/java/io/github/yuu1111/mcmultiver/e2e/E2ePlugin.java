package io.github.yuu1111.mcmultiver.e2e;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.jvm.tasks.Jar;

public final class E2ePlugin implements Plugin<Project> {
    private static String required(Project root, String name) {
        String value = root.getProviders().gradleProperty("mcE2e." + name).getOrElse("");
        if (value.isBlank()) throw new GradleException("Pass -PmcE2e." + name + "=<value>");
        return value;
    }

    private static boolean flag(Project root, String name, boolean fallback) {
        return switch (root.getProviders().gradleProperty("mcE2e." + name).getOrElse(Boolean.toString(fallback))) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new GradleException("Expected -PmcE2e." + name + "=true or false");
        };
    }

    @Override
    public void apply(Project root) {
        if (root != root.getRootProject()) throw new GradleException("Apply io.github.yuu1111.mcmultiver.e2e to the root project");
        var props = root.getProviders();
        root.getTasks().register("mcE2e", McE2e.class, task -> {
            task.setGroup("verification");
            task.setDescription("Run a scenario with the selected multiver node jar in mc-e2e.");
            task.getModJar().set(props.provider(() -> {
                String node = required(root, "node");
                var target = root.getChildProjects().get(node);
                if (!(node.endsWith("-fabric") || node.endsWith("-neoforge")))
                    throw new GradleException("Unknown mcE2e node: " + node);
                var tasks = target.getTasks();
                boolean remap = node.endsWith("-fabric") && tasks.getNames().contains("remapJar");
                boolean dev = flag(root, "devJar", false);
                if (dev && (!remap || task.getProductionClient().isPresent()))
                    throw new GradleException("mcE2e.devJar requires a remapped Fabric node and a named development client");
                return tasks.named(remap && !dev ? "remapJar" : "jar", Jar.class);
            }).flatMap(archive -> archive.flatMap(Jar::getArchiveFile)));
            task.getLoader().set(props.gradleProperty("mcE2e.node").map(node -> node.substring(node.lastIndexOf('-') + 1)));
            task.getRepoRoot().set(props.provider(() -> root.file(required(root, "repoRoot")).getAbsolutePath()));
            task.getRunnerJar().fileProvider(props.provider(() -> root.file(required(root, "runnerJar"))));
            task.getScenario().fileProvider(props.provider(() -> root.file(required(root, "scenario"))));
            task.getHeadless().set(props.provider(() -> flag(root, "headless", true)));
            task.getProductionClient().fileProvider(props.gradleProperty("mcE2e.productionClient").map(root::file));
        });
    }
}
