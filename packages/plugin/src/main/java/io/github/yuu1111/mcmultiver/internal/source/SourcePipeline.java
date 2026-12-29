package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.List;
import java.util.Map;

import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.language.jvm.tasks.ProcessResources;

public record SourcePipeline(NodeTarget target, boolean active, Map<String, String> bindings,
                             String referencePath, List<String> rows, String group, List<String> roles) {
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
        Overlay overlay = new Overlay(root.file("src"), target, group, roles);
        SourceSet ide = active && !rows.isEmpty() ? java.getSourceSets().create("multiverIde") : null;
        SourceDirectorySet sources = configureJavaSources(project, overlay, ide);
        configureResources(project, main, overlay);
        exportClasspath(project, main);

        if (!rows.isEmpty()) {
            FileCollection classpath = referenceClasspath(project);
            if (ide != null) {
                IdeSources.configure(project, main, ide, classpath, rows, target.profile().classMajor());
            }
            compileRenamed(project, sources, classpath);
        } else if (active) {
            main.getJava().source(sources);
        } else {
            project.getTasks().named("compileJava", JavaCompile.class, task -> task.source(sources));
        }
    }

    private SourceDirectorySet configureJavaSources(Project project, Overlay overlay, SourceSet ide) {
        SourceDirectorySet sources = ide == null
                ? project.getObjects().sourceDirectorySet("overlayJava", "Overlay Java")
                : ide.getJava();
        overlay.apply(sources, "java");
        sources.include("**/*.java");
        if (!bindings.isEmpty()) {
            addBindings(project, sources);
        }
        return sources;
    }

    private void addBindings(Project project, SourceDirectorySet sources) {
        TaskProvider<GenerateCompat> factory = project.getTasks().register(
                "generateCompat", GenerateCompat.class, task -> {
            task.getBindings().set(bindings);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/compat/java"));
        });
        sources.srcDir(factory.flatMap(GenerateCompat::getOutput));
        if (active) {
            IdeSources.sync(project, factory);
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
