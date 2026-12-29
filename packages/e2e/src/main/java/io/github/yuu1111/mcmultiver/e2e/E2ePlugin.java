package io.github.yuu1111.mcmultiver.e2e;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.provider.ProviderFactory;
import org.gradle.api.tasks.TaskContainer;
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

            Provider<Node> node = providers.provider(() -> selectNode(root));
            task.getModJar().set(node.flatMap(selected -> selectArchive(root, selected, task)));
            task.getLoader().set(node.map(Node::loader));
            task.getMinecraft().set(node.map(Node::minecraft));

            task.getRepoRoot().set(providers.provider(() -> root.file(required(root, "repoRoot")).getAbsolutePath()));
            task.getRunnerJar().fileProvider(providers.provider(() -> root.file(required(root, "runnerJar"))));
            task.getScenario().fileProvider(providers.provider(() -> root.file(required(root, "scenario"))));
            task.getHeadless().set(providers.provider(() -> flag(root, "headless", true)));
            task.getProductionClient().fileProvider(providers.gradleProperty("mcE2e.productionClient").map(root::file));
        });
    }

    private record Node(Project project, String minecraft, String loader) {}

    private static Node selectNode(Project root) {
        String id = required(root, "node");
        int separator = id.lastIndexOf('-');
        String loader = id.substring(separator + 1);
        Project project = root.getChildProjects().get(id);
        if (separator < 1 || project == null || !(loader.equals("fabric") || loader.equals("neoforge") || loader.equals("forge"))) {
            throw new GradleException("Unknown mcE2e node: " + id);
        }
        return new Node(project, id.substring(0, separator), loader);
    }

    private static Provider<RegularFile> selectArchive(Project root, Node node, McE2e task) {
        TaskContainer tasks = node.project().getTasks();
        boolean remapped = node.loader().equals("fabric") && tasks.getNames().contains("remapJar");
        boolean devJar = flag(root, "devJar", false);
        if (devJar && (!remapped || task.getProductionClient().isPresent())) {
            throw new GradleException("mcE2e.devJar requires a remapped Fabric node and a named development client");
        }
        String archiveTask = remapped && !devJar ? "remapJar" : "jar";
        if (task.getProductionClient().isPresent() && tasks.getNames().contains("reobfJar")) {
            archiveTask = "reobfJar";
        }
        return tasks.named(archiveTask, Jar.class).flatMap(Jar::getArchiveFile);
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
