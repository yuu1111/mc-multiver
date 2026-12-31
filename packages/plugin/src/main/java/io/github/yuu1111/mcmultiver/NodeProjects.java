package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.access.AccessSetup;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.util.List;
import java.util.Map;

import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeModdingSettings;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import org.gradle.api.Action;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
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
        properties.set("nodeLoader", target.loader().id());
        properties.set("nodeForgeGradle", target.usesForgeGradle());
        if (target.loader() != Loader.FABRIC) {
            String version = target.dependency();
            String prefix = target.minecraft() + "-";
            if (version.startsWith(prefix)) {
                version = version.substring(prefix.length());
            }
            properties.set("nodeLoaderMajor", version.split("[.-]", 2)[0]);
        }
        if (target.usesForgeToolchain() && !target.usesForgeGradle()) {
            properties.set("nodeForgeToolchain", forgeSettings(target));
        }
        properties.set("nodeKnot", Knot.class);
        properties.set("nodeJavaSources", project.files());
        project.getPluginManager().withPlugin("java", ignored -> {
            JavaPluginExtension java = configureToolchain(project, target);
            org.gradle.api.tasks.SourceSet main = java.getSourceSets().getByName("main");
            if (nodes.sourceRoots(node.roles().getOrDefault(project.getPath(), List.of())).stream()
                    .map(project.getRootDir().toPath()::resolve).anyMatch(project.file("src").toPath()::equals)) {
                main.getJava().setSrcDirs(List.of());
                main.getResources().setSrcDirs(List.of());
            }
            if (target.usesForgeGradle()) {
                AccessSetup.configureForgeGradle(project, target, renames.rows(target.minecraft(), nodes.getBaseVersion()),
                        nodes.modules(target));
                ForgeGradle.compileWithAccess(project, target);
            }
            Artifacts.register(project, target, this, main, target.usesForgeGradle() ? "reobfJar" : "jar");
            project.getPluginManager().withPlugin("net.fabricmc.fabric-loom-remap", plugin ->
                    Artifacts.remapped(project, "remapJar"));
        });
        project.afterEvaluate(evaluated -> {
            String path = evaluated.getPath();
            if (!evaluated.getPluginManager().hasPlugin("java")) {
                throw new GradleException("Node project requires Java: " + path);
            }
            if (target.usesForgeToolchain() && evaluated.getPlugins().hasPlugin("net.neoforged.moddev.legacyforge")) {
                Artifacts.remapped(evaluated, "reobfJar");
            }
            if (path.equals(node.sourceProject()) || node.roles().containsKey(path)) {
                sourcePipeline(node, path).configureExisting(evaluated);
            }
        });
    }

    static Action<LegacyForgeModdingSettings> forgeSettings(NodeTarget target) {
        return settings -> {
            if (target.loader() == Loader.FORGE) {
                settings.setForgeVersion(target.dependency());
            } else {
                settings.setNeoForgeVersion(target.dependency());
            }
        };
    }

    void configureNode(Project project) {
        Nodes.Registration node = nodes.registration(project.getName());
        if (node == null) {
            return;
        }

        if (node.projects().isEmpty()) {
            NodeTarget target = node.target();
            new GeneratedNode(project, target, this).configure(sourcePipeline(node, project.getPath()));
        } else {
            aggregateProjects(project, node.projects());
        }
    }

    static JavaPluginExtension configureToolchain(Project project, NodeTarget target) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        if (target.usesForgeGradle()) {
            ForgeGradle.configure(project, target);
        } else if (target.loader() != Loader.FABRIC) {
            registerTool(project, target.profile().binaryPatcher());
            for (String version : target.profile().installerTools()) {
                registerTool(project, "net.minecraftforge:installertools:" + version);
            }
        }
        return java;
    }

    private static void registerTool(Project project, String module) {
        // A single configuration would evict the older tool still required by mergeMappings.
        Dependency tool = project.getDependencies().create(module + ":fatjar@jar");
        Configuration files = project.getConfigurations().detachedConfiguration(tool);
        files.setTransitive(false);
        project.getTasks().withType(CreateMinecraftArtifacts.class).configureEach(task -> task.addArtifactsToManifest(files));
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
        List<String> roles = node.roles().getOrDefault(path, List.of());
        return pipeline(node, roles, nodes.modules(node.target()), path.equals(node.sourceProject()));
    }

    SourcePipeline additional(NodeTarget target, String role) {
        return pipeline(nodes.registration(target.id()), List.of(role), nodes.modules(target, role), false);
    }

    private SourcePipeline pipeline(Nodes.Registration node, List<String> roles, List<String> names, boolean primary) {
        NodeTarget target = node.target();
        Nodes.Registration reference = nodes.reference(target);
        List<SourcePipeline.Module> modules = names.stream()
                .map(name -> new SourcePipeline.Module(name,
                        nodes.reference(target, SourceLayout.version(name)).referenceProject(roles),
                        renames.rows(target.minecraft(), SourceLayout.version(name)))).toList();
        Map<String, String> bindings = primary ? nodes.bindings(target.id()) : Map.of();
        SourcePipeline.Module mcpMembers = target.minecraft().equals("1.10.2")
                ? new SourcePipeline.Module("v1_11_2", nodes.reference(target, "1.11.2").referenceProject(roles),
                        renames.rows(target.minecraft(), "1.11.2")) : null;
        return new SourcePipeline(nodes.layout(), target, target.id().equals(selected), bindings, reference.referenceProject(roles),
                renames.rows(target.minecraft(), nodes.getBaseVersion()), modules, nodes.sourceRoots(roles), mcpMembers,
                snapshotReference(target, roles), target.profile().mcpOnly()
                        ? nodes.reference(target, "1.14.4").referenceProject(roles) : null);
    }

    private String snapshotReference(NodeTarget target, List<String> roles) {
        if (!target.usesSnapshotMappings()) {
            return null;
        }
        String named = NodeTarget.id(target.profile().mcpOnly() ? "1.14.4" : target.minecraft(), Loader.FABRIC);
        Nodes.Registration reference = nodes.registration(named);
        if (reference == null) {
            throw new GradleException(target.id() + " requires " + named
                    + " as the official-name reference for MCP snapshot mappings");
        }
        return reference.referenceProject(roles);
    }
}
