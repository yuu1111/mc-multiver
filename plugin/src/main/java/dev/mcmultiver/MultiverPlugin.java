package dev.mcmultiver;

import java.io.File;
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
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class MultiverPlugin implements Plugin<Settings> {
    @Override public void apply(Settings settings) {
        var nodes = new Nodes();
        settings.getExtensions().add("nodes", nodes);
        settings.getGradle().settingsEvaluated(s -> generate(s, nodes));
    }

    private void generate(Settings settings, Nodes nodes) {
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

        settings.getGradle().beforeProject(project -> {
            if (project == project.getRootProject()) {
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
            } else if (project.getParent() == project.getRootProject()) {
                var target = nodes.targets.get(project.getName());
                if (target != null) configure(project, target, selected.equals(target.id()));
            }
        });
    }

    private void configure(Project project, Nodes.Target target, boolean active) {
        project.getPluginManager().apply("java");
        project.getPluginManager().apply("net.neoforged.moddev");
        project.getRepositories().mavenCentral();
        var java = project.getExtensions().getByType(JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(target.javaVersion()));
        project.getExtensions().getByType(NeoForgeExtension.class).setVersion(target.dependency());

        var root = project.getRootProject();
        File sources = root.file("src/main/java");
        File resources = root.file("src/main/resources");
        var main = java.getSourceSets().getByName("main");
        main.getJava().setSrcDirs(active ? List.of(sources) : List.of());
        main.getResources().setSrcDirs(active ? List.of(resources) : List.of());
        // IDE importers cannot assign the same source root to multiple modules.
        if (!active) {
            project.getTasks().named("compileJava", JavaCompile.class, task ->
                    task.source(project.fileTree(sources, tree -> tree.include("**/*.java"))));
        }
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            if (!active) task.from(resources);
            task.getInputs().property("minecraft", target.minecraft());
            task.filesMatching("META-INF/neoforge.mods.toml", file ->
                    file.filter(line -> line.replace("${minecraft}", target.minecraft())));
        });
        String archive = root.getName() + "-" + target.id() + ".jar";
        project.getTasks().named("clean", Delete.class, task ->
                task.delete(root.getLayout().getBuildDirectory().file("libs/" + archive)));
        project.getTasks().named("jar", Jar.class, task -> {
            task.getArchiveFileName().set(archive);
            task.getDestinationDirectory().set(root.getLayout().getBuildDirectory().dir("libs"));
        });
    }
}
