package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.bytecode.IdeStubs;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.language.jvm.tasks.ProcessResources;
import org.gradle.plugins.ide.idea.model.IdeaModel;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SourcePipeline {
    private SourcePipeline() {}

    public static void configure(Project project, NodeTarget target, boolean active, Map<String, String> bindings,
                                 String referencePath, List<String> rows, boolean generated) {
        var java = project.getExtensions().getByType(JavaPluginExtension.class);
        var main = java.getSourceSets().getByName("main");
        var root = project.getRootProject();
        var overlay = new Overlay(root.file("src"), target);
        var neo = project.getExtensions().findByType(NeoForgeExtension.class);
        if (generated) {
            main.getJava().setSrcDirs(List.of());
            main.getResources().setSrcDirs(List.of());
        }
        var ide = active && !rows.isEmpty() ? java.getSourceSets().create("multiverIde") : null;
        var sources = ide != null ? ide.getJava() : project.getObjects().sourceDirectorySet("overlayJava", "Overlay Java");
        overlay.apply(sources, "java");
        sources.include("**/*.java");
        if (!bindings.isEmpty()) {
            var factory = project.getTasks().register("generateCompat", GenerateCompat.class, task -> {
                task.getBindings().set(bindings);
                task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/compat/java"));
            });
            sources.srcDir(root.file("src/compat/" + target.id() + "/java"));
            sources.srcDir(factory.flatMap(GenerateCompat::getOutput));
            if (active) {
                if (neo != null) neo.ideSyncTask(factory);
                root.getTasks().named("switchNode", task -> task.dependsOn(factory));
            }
        }
        var resources = project.getObjects().sourceDirectorySet("overlayResources", "Overlay resources");
        overlay.apply(resources, "resources");
        if (active) main.getResources().source(resources);
        else project.getTasks().named("processResources", ProcessResources.class, task -> task.from(resources));
        project.getTasks().register("multiverReference", ReferenceClasspath.class, task -> {
            task.getLibraries().from(main.getCompileClasspath());
            task.getIndex().set(project.getLayout().getBuildDirectory().file("multiver/reference.txt"));
        });
        if (!rows.isEmpty()) {
            var reference = root.project(referencePath);
            var latestClasspath = project.files();
            project.getGradle().projectsEvaluated(ignored -> {
                var export = reference.getTasks().named("multiverReference", ReferenceClasspath.class);
                latestClasspath.from(export.flatMap(ReferenceClasspath::getIndex).map(ReferenceClasspath::entries));
            });
            if (active) {
                var stubs = project.getTasks().register("generateIdeStubs", IdeStubs.class, task -> {
                    task.getRows().set(rows);
                    task.getLatest().from(latestClasspath);
                    task.getTarget().from(main.getCompileClasspath());
                    task.getOutput().set(project.getLayout().getBuildDirectory().dir("ide/multiver-stubs"));
                });
                if (neo != null) neo.ideSyncTask(stubs);
                root.getTasks().named("switchNode", task -> task.dependsOn(stubs));
                var headers = project.files(stubs.flatMap(IdeStubs::getOutput));
                ide.setCompileClasspath(headers.plus(main.getCompileClasspath()));
                project.getDependencies().add(ide.getCompileOnlyConfigurationName(), headers);
                project.getConfigurations().getByName(ide.getCompileClasspathConfigurationName())
                        .extendsFrom(project.getConfigurations().getByName(main.getCompileClasspathConfigurationName()));
                project.getPluginManager().apply("idea");
                var module = project.getExtensions().getByType(IdeaModel.class).getModule();
                module.setSourceDirs(project.files(main.getJava().getSrcDirs(), sources.getSrcDirs()).getFiles());
                var libraries = new LinkedHashMap<String, Iterable<File>>();
                if (module.getSingleEntryLibraries() != null) libraries.putAll(module.getSingleEntryLibraries());
                libraries.put("PROVIDED", headers.plus(project.files(libraries.getOrDefault("PROVIDED", List.of()))));
                module.setSingleEntryLibraries(libraries);
            }
            var transform = project.getTasks().register("renameSources", RenameSources.class, task -> {
                task.getSources().from(sources);
                task.getRows().set(rows);
                task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/renames/java"));
                task.getReferenceClasspath().from(latestClasspath);
            });
            project.getTasks().named("compileJava", JavaCompile.class, task ->
                    task.source(transform.flatMap(RenameSources::getOutput)));
        } else if (active) {
            main.getJava().source(sources);
        } else {
            project.getTasks().named("compileJava", JavaCompile.class, task -> task.source(sources));
        }
    }
}
