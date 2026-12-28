package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.util.List;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.plugins.ExtraPropertiesExtension;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;

record NodeProjects(Nodes nodes, Renames renames, String selected) {
    void configureExisting(Project root) {
        nodes.projectOwners().forEach((path, target) -> configureExisting(root.project(path), target));
    }

    private void configureExisting(Project project, NodeTarget target) {
        ExtraPropertiesExtension properties = project.getExtensions().getExtraProperties();
        properties.set("nodeMinecraft", target.minecraft());
        properties.set("nodeDependency", target.dependency());
        project.getPluginManager().withPlugin("java", ignored -> {
            JavaPluginExtension java = configureToolchain(project, target);
            Artifacts.register(project, target, nodes, java.getSourceSets().getByName("main"), "jar");
            project.getPluginManager().withPlugin("net.fabricmc.fabric-loom-remap", plugin ->
                    Artifacts.remapped(project));
        });
        project.afterEvaluate(evaluated -> {
            String path = evaluated.getPath();
            if (!evaluated.getPluginManager().hasPlugin("java")) {
                throw new GradleException("Node project requires Java: " + path);
            }
            if (path.equals(nodes.sourceProject(target))) {
                sourcePipeline(target).configureExisting(evaluated);
            }
        });
    }

    void configureNode(Project project) {
        NodeTarget target = nodes.target(project.getName());
        if (target == null) {
            return;
        }

        if (nodes.projectOwners().containsValue(target)) {
            aggregateProjects(project, target);
        } else {
            new GeneratedNode(project, target, nodes).configure(sourcePipeline(target));
        }
    }

    static JavaPluginExtension configureToolchain(Project project, NodeTarget target) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        return java;
    }

    private void aggregateProjects(Project project, NodeTarget target) {
        project.getPluginManager().apply("base");
        for (String name : List.of("test", "verifyArtifacts")) {
            if (!project.getTasks().getNames().contains(name)) {
                project.getTasks().register(name);
            }
        }
        nodes.projectOwners().forEach((path, owner) -> {
            if (!owner.equals(target)) {
                return;
            }
            for (String name : List.of("build", "test", "verifyArtifacts")) {
                project.getTasks().named(name, task -> task.dependsOn(path + ":" + name));
            }
        });
        project.getTasks().named("check", task -> task.dependsOn("verifyArtifacts"));
    }

    private SourcePipeline sourcePipeline(NodeTarget target) {
        NodeTarget reference = nodes.reference(target);
        List<String> rows = renames.rows(target.minecraft(), reference.minecraft());
        return new SourcePipeline(target, target.id().equals(selected), nodes.bindings(target.id()),
                nodes.sourceProject(reference), rows);
    }
}
