package io.github.yuu1111.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.initialization.Settings;
import org.gradle.api.invocation.Gradle;

public final class MultiverPlugin implements Plugin<Settings> {
    @Override
    public void apply(Settings settings) {
        Nodes nodes = new Nodes();
        settings.getExtensions().add("nodes", nodes);
        Renames renames = new Renames();
        settings.getExtensions().add("renames", renames);
        settings.getGradle().settingsEvaluated(s -> configureBuild(s, nodes, renames));
    }

    private void configureBuild(Settings settings, Nodes nodes, Renames renames) {
        Path local = settings.getSettingsDir().toPath().resolve(".multiver");
        Path state = local.resolve("active");
        String request = settings.getProviders().gradleProperty("multiver.active").getOrNull();
        String selected = includeNodes(settings, nodes, local, state, request);
        Gradle gradle = settings.getGradle();
        NodeProjects projects = new NodeProjects(nodes, renames, selected);
        gradle.projectsLoaded(build -> {
            Project root = build.getRootProject();
            for (Project project : root.getSubprojects()) {
                String path = project.getPath().substring(1).replace(':', '/');
                project.getLayout().getBuildDirectory().set(root.getLayout().getBuildDirectory().dir(path));
            }
            projects.configureExisting(root);
        });
        gradle.beforeProject(project -> {
            if (project.getPath().equals(":")) {
                Artifacts.registerAll(project, nodes);
                registerNodeTasks(project, state, request, selected);
            } else if (project.getDepth() == 1) {
                projects.configureNode(project);
            }
        });
    }

    private String includeNodes(Settings settings, Nodes nodes, Path local, Path state, String request) {
        String selected;
        try {
            String saved = request == null && Files.exists(state) ? Files.readString(state).strip() : request;
            selected = nodes.select(saved);
            nodes.validateRoleSources(settings.getRootDir().toPath());
            for (Nodes.Registration node : nodes.registrations()) {
                String id = node.target().id();
                Path directory = Files.createDirectories(local.resolve("nodes").resolve(id));
                settings.include(":" + id);
                settings.project(":" + id).setProjectDir(directory.toFile());
            }
        } catch (IOException ex) {
            throw new GradleException("Cannot prepare " + local, ex);
        }

        for (Nodes.Registration node : nodes.registrations()) {
            for (String path : node.projects()) {
                settings.project(path);
            }
        }
        return selected;
    }

    private void registerNodeTasks(Project project, Path state, String request, String selected) {
        project.getTasks().register("switchNode", task -> task.doLast(action -> {
            if (request == null) {
                throw new GradleException("Pass -Pmultiver.active=<node>");
            }
            try {
                Files.writeString(state, selected + "\n");
            } catch (IOException ex) {
                throw new GradleException("Cannot save " + state, ex);
            }
            action.getLogger().lifecycle("Active node: {}. Reload the Gradle project.", selected);
        }));
        project.getTasks().register("activeNode", task -> task.doLast(action ->
                action.getLogger().lifecycle("Active node: {}", selected)));
    }
}
