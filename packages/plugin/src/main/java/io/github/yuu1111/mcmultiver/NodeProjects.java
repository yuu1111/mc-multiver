package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.util.List;
import java.util.Map;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.plugins.ExtraPropertiesExtension;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;

record NodeProjects(Nodes nodes, Renames renames, String selected) {
    void configureExisting(Project root) {
        for (Nodes.Registration node : nodes.registrations()) {
            for (String path : node.projects()) {
                configureExisting(root.project(path), node);
            }
        }
    }

    private void configureExisting(Project project, Nodes.Registration node) {
        NodeTarget target = node.target();
        ExtraPropertiesExtension properties = project.getExtensions().getExtraProperties();
        properties.set("nodeMinecraft", target.minecraft());
        properties.set("nodeDependency", target.dependency());
        project.getPluginManager().withPlugin("java", ignored -> {
            JavaPluginExtension java = configureToolchain(project, target);
            Artifacts.register(project, target, nodes, java.getSourceSets().getByName("main"), "jar");
            project.getPluginManager().withPlugin("net.fabricmc.fabric-loom-remap", plugin ->
                    Artifacts.remapped(project, "remapJar"));
        });
        project.afterEvaluate(evaluated -> {
            String path = evaluated.getPath();
            if (!evaluated.getPluginManager().hasPlugin("java")) {
                throw new GradleException("Node project requires Java: " + path);
            }
            if (target.legacyNeoForge() && evaluated.getPlugins().hasPlugin("net.neoforged.moddev.legacyforge")) {
                Artifacts.remapped(evaluated, "reobfJar");
            }
            if (path.equals(node.sourceProject()) || node.roles().containsKey(path)) {
                sourcePipeline(node, path).configureExisting(evaluated);
            }
        });
    }

    void configureNode(Project project) {
        Nodes.Registration node = nodes.registration(project.getName());
        if (node == null) {
            return;
        }

        if (node.projects().isEmpty()) {
            NodeTarget target = node.target();
            new GeneratedNode(project, target, nodes).configure(sourcePipeline(node, project.getPath()));
        } else {
            aggregateProjects(project, node.projects());
        }
    }

    static JavaPluginExtension configureToolchain(Project project, NodeTarget target) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        return java;
    }

    private void aggregateProjects(Project project, List<String> projects) {
        project.getPluginManager().apply("base");
        for (String name : List.of("test", "verifyArtifacts")) {
            if (!project.getTasks().getNames().contains(name)) {
                project.getTasks().register(name);
            }
        }
        for (String path : projects) {
            for (String name : List.of("build", "test", "verifyArtifacts")) {
                project.getTasks().named(name, task -> task.dependsOn(path + ":" + name));
            }
        }
        project.getTasks().named("check", task -> task.dependsOn("verifyArtifacts"));
    }

    private SourcePipeline sourcePipeline(Nodes.Registration node, String path) {
        NodeTarget target = node.target();
        List<String> roles = node.roles().getOrDefault(path, List.of());
        Nodes.Registration reference = nodes.reference(target);
        Nodes.Registration latest = nodes.latest(target, null);
        List<String> rows = renames.rows(target.minecraft(), latest.target().minecraft());
        Map<String, String> bindings = path.equals(node.sourceProject()) ? nodes.bindings(target.id()) : Map.of();
        return new SourcePipeline(target, target.id().equals(selected), bindings,
                latest.referenceProject(roles), rows, nodes.versionGroupFor(target.minecraft()), roles,
                reference == latest ? null : reference.referenceProject(roles),
                renames.rows(target.minecraft(), reference.target().minecraft()));
    }
}
