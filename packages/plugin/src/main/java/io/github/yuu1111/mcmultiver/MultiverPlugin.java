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
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.Delete;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class MultiverPlugin implements Plugin<Settings> {
    @Override
    public void apply(Settings settings) {
        var nodes = new Nodes();
        settings.getExtensions().add("nodes", nodes);
        var renames = new Renames();
        settings.getExtensions().add("renames", renames);
        settings.getGradle().settingsEvaluated(s -> generate(s, nodes, renames));
    }

    private void generate(Settings settings, Nodes nodes, Renames renames) {
        Path local = settings.getSettingsDir().toPath().resolve(".multiver");
        Path state = local.resolve("active");
        String request = settings.getProviders().gradleProperty("multiver.active").getOrNull();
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

        for (String path : nodes.owners.keySet()) settings.project(path);
        settings.getGradle().projectsLoaded(gradle -> nodes.owners.forEach((path, target) -> {
            var project = gradle.getRootProject().project(path);
            var properties = project.getExtensions().getExtraProperties();
            properties.set("nodeMinecraft", target.minecraft());
            properties.set("nodeDependency", target.dependency());
            project.getPluginManager().withPlugin("java", ignored -> {
                var java = project.getExtensions().getByType(JavaPluginExtension.class);
                java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
                Artifacts.register(project, target, nodes, java.getSourceSets().getByName("main"), "jar");
                project.getPluginManager().withPlugin("net.fabricmc.fabric-loom-remap", plugin ->
                        Artifacts.remapped(project));
            });
            project.afterEvaluate(evaluated -> {
                if (!project.getPluginManager().hasPlugin("java"))
                    throw new GradleException("Node project requires Java: " + path);
                if (path.equals(nodes.sourceProject(target)))
                    sources(project, target, selected.equals(target.id()), nodes,
                            renames.rows(target.minecraft(), nodes.reference(target).minecraft()), false);
            });
        }));
        settings.getGradle().beforeProject(project -> {
            if (project.getPath().equals(":")) {
                Artifacts.registerAll(project, nodes);
                project.getTasks().register("switchNode", task -> task.doLast(t -> {
                    if (request == null) throw new GradleException("Pass -Pmultiver.active=<node>");
                    try {
                        Files.writeString(state, selected + "\n");
                    } catch (IOException ex) {
                        throw new GradleException("Cannot save " + state, ex);
                    }
                    t.getLogger().lifecycle("Active node: {}. Reload the Gradle project.", selected);
                }));
                project.getTasks().register("activeNode", task -> task.doLast(t ->
                        t.getLogger().lifecycle("Active node: {}", selected)));
            } else if (project.getDepth() == 1) {
                var target = nodes.targets.get(project.getName());
                if (target != null && nodes.owners.containsValue(target)) {
                    project.getPluginManager().apply("base");
                    for (String name : List.of("test", "verifyArtifacts")) {
                        if (!project.getTasks().getNames().contains(name)) project.getTasks().register(name);
                    }
                    nodes.owners.forEach((path, owner) -> {
                        if (!owner.equals(target)) return;
                        for (String name : List.of("build", "test", "verifyArtifacts"))
                            project.getTasks().named(name, task -> task.dependsOn(path + ":" + name));
                    });
                    project.getTasks().named("check", task -> task.dependsOn("verifyArtifacts"));
                } else if (target != null) configure(project, target, selected.equals(target.id()), nodes,
                        renames.rows(target.minecraft(), nodes.reference(target).minecraft()));
            }
        });
    }

    private void sources(Project project, NodeTarget target, boolean active, Nodes nodes,
                         List<String> rows, boolean generated) {
        SourcePipeline.configure(project, target, active, nodes.bindings(target.id()),
                nodes.sourceProject(nodes.reference(target)), rows, generated);
    }

    private void configure(Project project, NodeTarget target, boolean active, Nodes nodes,
                           List<String> rows) {
        String modId = nodes.getModId();
        project.getPluginManager().apply("java");
        boolean fabric = target.loader() == Loader.FABRIC;
        if (fabric) FabricAdapter.apply(project, target);
        else project.getPluginManager().apply("net.neoforged.moddev");
        project.getRepositories().mavenCentral();
        var java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        var neo = fabric ? null : project.getExtensions().getByType(NeoForgeExtension.class);
        if (!fabric) neo.setVersion(target.dependency());

        var root = project.getRootProject();
        AccessSetup.configure(project, neo, rows, fabric && !FabricAdapter.remap(target));
        var test = java.getSourceSets().getByName("test");
        test.getJava().setSrcDirs(List.of(root.file("src/test/java"), root.file("src/test/nodes/" + target.id() + "/java")));
        test.getResources().setSrcDirs(List.of(root.file("src/test/resources"), root.file("src/test/nodes/" + target.id() + "/resources")));
        var main = java.getSourceSets().getByName("main");
        if (!fabric) {
            test.setCompileClasspath(test.getCompileClasspath().plus(main.getCompileClasspath()));
            test.setRuntimeClasspath(test.getRuntimeClasspath().plus(main.getCompileClasspath()));
        }
        sources(project, target, active, nodes, rows, true);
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
        String archive = root.getName() + "-" + target.id() + ".jar";
        project.getTasks().named("clean", Delete.class, task ->
                task.delete(root.getLayout().getBuildDirectory().file("libs/" + archive)));
        String artifact = fabric && FabricAdapter.remap(target) ? "remapJar" : "jar";
        project.getTasks().named(artifact, Jar.class, task -> {
            task.getArchiveFileName().set(archive);
            task.getDestinationDirectory().set(root.getLayout().getBuildDirectory().dir("libs"));
        });
        Artifacts.register(project, target, nodes, main, artifact);
    }
}
