package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.access.AccessSetup;
import io.github.yuu1111.mcmultiver.internal.loader.FabricAdapter;
import io.github.yuu1111.mcmultiver.internal.loader.FabricDatagen;
import io.github.yuu1111.mcmultiver.internal.loader.NeoForgeDatagen;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.initialization.Settings;
import org.gradle.api.invocation.Gradle;
import org.gradle.api.plugins.ExtraPropertiesExtension;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.Delete;
import org.gradle.api.tasks.SourceSet;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.language.jvm.tasks.ProcessResources;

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
        gradle.projectsLoaded(build -> nodes.owners.forEach((path, target) ->
                configureExisting(build.getRootProject().project(path), target, nodes, renames, selected)));
        gradle.beforeProject(project -> {
            if (project.getPath().equals(":")) {
                Artifacts.registerAll(project, nodes);
                registerNodeTasks(project, state, request, selected);
            } else if (project.getDepth() == 1) {
                configureNode(project, nodes, renames, selected);
            }
        });
    }

    private String includeNodes(Settings settings, Nodes nodes, Path local, Path state, String request) {
        String selected;
        try {
            String saved = request == null && Files.exists(state) ? Files.readString(state).strip() : request;
            selected = nodes.select(saved);
            for (String id : nodes.targets.keySet()) {
                Path directory = Files.createDirectories(local.resolve("nodes").resolve(id));
                settings.include(":" + id);
                settings.project(":" + id).setProjectDir(directory.toFile());
            }
        } catch (IOException ex) {
            throw new GradleException("Cannot prepare " + local, ex);
        }

        for (String path : nodes.owners.keySet()) {
            settings.project(path);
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

    private void configureExisting(Project project, NodeTarget target, Nodes nodes, Renames renames, String selected) {
        ExtraPropertiesExtension properties = project.getExtensions().getExtraProperties();
        properties.set("nodeMinecraft", target.minecraft());
        properties.set("nodeDependency", target.dependency());
        project.getPluginManager().withPlugin("java", ignored -> {
            JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
            java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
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
                SourcePipeline sources = sourcePipeline(target, nodes, renames, selected);
                sources.configureExisting(evaluated);
            }
        });
    }

    private void configureNode(Project project, Nodes nodes, Renames renames, String selected) {
        NodeTarget target = nodes.targets.get(project.getName());
        if (target == null) {
            return;
        }

        if (nodes.owners.containsValue(target)) {
            aggregateProjects(project, target, nodes);
        } else {
            SourcePipeline sources = sourcePipeline(target, nodes, renames, selected);
            configureGenerated(project, target, nodes, sources);
        }
    }

    private void aggregateProjects(Project project, NodeTarget target, Nodes nodes) {
        project.getPluginManager().apply("base");
        for (String name : List.of("test", "verifyArtifacts")) {
            if (!project.getTasks().getNames().contains(name)) {
                project.getTasks().register(name);
            }
        }
        nodes.owners.forEach((path, owner) -> {
            if (!owner.equals(target)) {
                return;
            }
            for (String name : List.of("build", "test", "verifyArtifacts")) {
                project.getTasks().named(name, task -> task.dependsOn(path + ":" + name));
            }
        });
        project.getTasks().named("check", task -> task.dependsOn("verifyArtifacts"));
    }

    private SourcePipeline sourcePipeline(NodeTarget target, Nodes nodes, Renames renames, String selected) {
        NodeTarget reference = nodes.reference(target);
        List<String> rows = renames.rows(target.minecraft(), reference.minecraft());
        return new SourcePipeline(target, target.id().equals(selected), nodes.bindings(target.id()),
                nodes.sourceProject(reference), rows);
    }

    private void configureGenerated(Project project, NodeTarget target, Nodes nodes, SourcePipeline sources) {
        String modId = nodes.getModId();
        project.getPluginManager().apply("java");
        boolean fabric = target.loader() == Loader.FABRIC;
        if (fabric) {
            FabricAdapter.apply(project, target);
        } else {
            project.getPluginManager().apply("net.neoforged.moddev");
        }
        project.getRepositories().mavenCentral();
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        NeoForgeExtension neo = fabric ? null : project.getExtensions().getByType(NeoForgeExtension.class);
        if (!fabric) {
            neo.setVersion(target.dependency());
        }

        AccessSetup.configure(project, neo, sources.rows(), fabric && !FabricAdapter.remap(target));
        SourceSet main = java.getSourceSets().getByName("main");
        configureTests(project.getRootProject(), target, java, main);
        sources.configureGenerated(project);

        if (fabric && modId != null) {
            FabricAdapter.metadata(project, target, modId);
            FabricDatagen.configure(project, target, modId);
        }
        if (!fabric && modId != null) {
            neo.getMods().create(modId, mod -> mod.sourceSet(main));
            NeoForgeDatagen.configure(project, target, modId, neo, java);
        }
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().property("minecraft", target.minecraft());
            task.filesMatching("META-INF/neoforge.mods.toml", file ->
                    file.filter(line -> line.replace("${minecraft}", target.minecraft())));
        });
        configureArchive(project, target, nodes, main);
    }

    private void configureTests(Project root, NodeTarget target, JavaPluginExtension java, SourceSet main) {
        String nodeTests = "src/test/nodes/" + target.id();
        SourceSet test = java.getSourceSets().getByName("test");
        test.getJava().setSrcDirs(List.of(root.file("src/test/java"), root.file(nodeTests + "/java")));
        test.getResources().setSrcDirs(List.of(root.file("src/test/resources"), root.file(nodeTests + "/resources")));
        if (target.loader() != Loader.FABRIC) {
            test.setCompileClasspath(test.getCompileClasspath().plus(main.getCompileClasspath()));
            test.setRuntimeClasspath(test.getRuntimeClasspath().plus(main.getCompileClasspath()));
        }
    }

    private void configureArchive(Project project, NodeTarget target, Nodes nodes, SourceSet main) {
        Project root = project.getRootProject();
        String archive = root.getName() + "-" + target.id() + ".jar";
        project.getTasks().named("clean", Delete.class, task ->
                task.delete(root.getLayout().getBuildDirectory().file("libs/" + archive)));
        boolean remap = target.loader() == Loader.FABRIC && FabricAdapter.remap(target);
        String artifact = remap ? "remapJar" : "jar";
        project.getTasks().named(artifact, Jar.class, task -> {
            task.getArchiveFileName().set(archive);
            task.getDestinationDirectory().set(root.getLayout().getBuildDirectory().dir("libs"));
        });
        Artifacts.register(project, target, nodes, main, artifact);
    }
}
