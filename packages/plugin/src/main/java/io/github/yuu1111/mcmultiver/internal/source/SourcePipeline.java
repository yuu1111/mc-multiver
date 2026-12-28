package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.bytecode.IdeStubs;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.language.jvm.tasks.ProcessResources;
import org.gradle.plugins.ide.idea.model.IdeaModel;
import org.gradle.plugins.ide.idea.model.IdeaModule;

public record SourcePipeline(NodeTarget target, boolean active, Map<String, String> bindings,
                             String referencePath, List<String> rows) {
    public void configureGenerated(Project project) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        SourceSet main = java.getSourceSets().getByName("main");
        main.getJava().setSrcDirs(List.of());
        main.getResources().setSrcDirs(List.of());
        configure(project, java, main);
    }

    public void configureExisting(Project project) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        configure(project, java, java.getSourceSets().getByName("main"));
    }

    private void configure(Project project, JavaPluginExtension java, SourceSet main) {
        Project root = project.getRootProject();
        Overlay overlay = new Overlay(root.file("src"), target);
        NeoForgeExtension neo = project.getExtensions().findByType(NeoForgeExtension.class);
        SourceSet ide = active && !rows.isEmpty() ? java.getSourceSets().create("multiverIde") : null;
        SourceDirectorySet sources = ide == null
                ? project.getObjects().sourceDirectorySet("overlayJava", "Overlay Java")
                : ide.getJava();
        overlay.apply(sources, "java");
        sources.include("**/*.java");
        if (!bindings.isEmpty()) {
            addBindings(project, sources, neo);
        }
        configureResources(project, main, overlay);
        exportClasspath(project, main);

        if (!rows.isEmpty()) {
            FileCollection classpath = referenceClasspath(project);
            if (ide != null) {
                configureIde(project, main, ide, classpath, neo);
            }
            compileRenamed(project, sources, classpath);
        } else if (active) {
            main.getJava().source(sources);
        } else {
            project.getTasks().named("compileJava", JavaCompile.class, task -> task.source(sources));
        }
    }

    private void addBindings(Project project, SourceDirectorySet sources, NeoForgeExtension neo) {
        Project root = project.getRootProject();
        TaskProvider<GenerateCompat> factory = project.getTasks().register(
                "generateCompat", GenerateCompat.class, task -> {
            task.getBindings().set(bindings);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/compat/java"));
        });
        sources.srcDir(root.file("src/compat/" + target.id() + "/java"));
        sources.srcDir(factory.flatMap(GenerateCompat::getOutput));
        if (active) {
            if (neo != null) {
                neo.ideSyncTask(factory);
            }
            root.getTasks().named("switchNode", task -> task.dependsOn(factory));
        }
    }

    private void configureResources(Project project, SourceSet main, Overlay overlay) {
        SourceDirectorySet resources = project.getObjects()
                .sourceDirectorySet("overlayResources", "Overlay resources");
        overlay.apply(resources, "resources");
        if (active) {
            main.getResources().source(resources);
        } else {
            project.getTasks().named("processResources", ProcessResources.class, task -> task.from(resources));
        }
    }

    private void exportClasspath(Project project, SourceSet main) {
        project.getTasks().register("multiverReference", ReferenceClasspath.class, task -> {
            task.getLibraries().from(main.getCompileClasspath());
            task.getIndex().set(project.getLayout().getBuildDirectory().file("multiver/reference.txt"));
        });
    }

    private FileCollection referenceClasspath(Project project) {
        Project reference = project.getRootProject().project(referencePath);
        ConfigurableFileCollection latestClasspath = project.files();
        project.getGradle().projectsEvaluated(ignored -> {
            TaskProvider<ReferenceClasspath> export = reference.getTasks()
                    .named("multiverReference", ReferenceClasspath.class);
            latestClasspath.from(export.flatMap(ReferenceClasspath::getIndex).map(ReferenceClasspath::entries));
        });
        return latestClasspath;
    }

    private void configureIde(Project project, SourceSet main, SourceSet ide, FileCollection latestClasspath,
                              NeoForgeExtension neo) {
        TaskProvider<IdeStubs> stubs = project.getTasks().register("generateIdeStubs", IdeStubs.class, task -> {
            task.getRows().set(rows);
            task.getLatest().from(latestClasspath);
            task.getTarget().from(main.getCompileClasspath());
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("ide/multiver-stubs"));
        });
        if (neo != null) {
            neo.ideSyncTask(stubs);
        }
        project.getRootProject().getTasks().named("switchNode", task -> task.dependsOn(stubs));
        FileCollection headers = project.files(stubs.flatMap(IdeStubs::getOutput));
        ide.setCompileClasspath(headers.plus(main.getCompileClasspath()));
        project.getDependencies().add(ide.getCompileOnlyConfigurationName(), headers);
        project.getConfigurations().getByName(ide.getCompileClasspathConfigurationName())
                .extendsFrom(project.getConfigurations().getByName(main.getCompileClasspathConfigurationName()));
        configureIdeaModule(project, main, ide, headers);
    }

    private void configureIdeaModule(Project project, SourceSet main, SourceSet ide, FileCollection headers) {
        project.getPluginManager().apply("idea");
        IdeaModule module = project.getExtensions().getByType(IdeaModel.class).getModule();
        module.setSourceDirs(project.files(main.getJava().getSrcDirs(), ide.getJava().getSrcDirs()).getFiles());
        Map<String, Iterable<File>> libraries = new LinkedHashMap<>();
        if (module.getSingleEntryLibraries() != null) {
            libraries.putAll(module.getSingleEntryLibraries());
        }
        libraries.put("PROVIDED", headers.plus(project.files(libraries.getOrDefault("PROVIDED", List.of()))));
        module.setSingleEntryLibraries(libraries);
    }

    private void compileRenamed(Project project, SourceDirectorySet sources, FileCollection latestClasspath) {
        TaskProvider<RenameSources> transform = project.getTasks().register(
                "renameSources", RenameSources.class, task -> {
            task.getSources().from(sources);
            task.getRows().set(rows);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/renames/java"));
            task.getReferenceClasspath().from(latestClasspath);
        });
        project.getTasks().named("compileJava", JavaCompile.class, task ->
                task.source(transform.flatMap(RenameSources::getOutput)));
    }
}
