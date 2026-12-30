package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.nio.file.Path;
import java.util.ArrayList;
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
                             String referencePath, List<String> rows, List<Boundary> boundaries,
                             List<Path> sourceRoots) {
    public record Boundary(String path, String reference, List<String> rows) {}

    private record Scope(SourceDirectorySet inputs, FileCollection libraries, List<String> rows) {}

    public static void attach(Project project, SourceSet set, NodeTarget target, List<Path> roots, List<String> boundaries) {
        Path root = project.getRootDir().toPath();
        Overlay overlay = new Overlay(roots.stream().map(root::resolve).map(Path::toFile).toList(), target, boundaries);
        if (overlay.hasMethods()) {
            throw new org.gradle.api.GradleException("Additional source sets need complete implementations: " + set.getName());
        }
        overlay.apply(set.getJava(), "java");
        overlay.apply(set.getResources(), "resources");
    }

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
        Path root = project.getRootDir().toPath();
        Overlay overlay = new Overlay(sourceRoots.stream().map(root::resolve).map(Path::toFile).toList(), target,
                boundaries.stream().map(Boundary::path).toList());
        SourceSet ide = active && !rows.isEmpty() ? java.getSourceSets().create("multiverIde") : null;
        SourceDirectorySet sources = configureJavaSources(project, overlay, ide);
        configureResources(project, main, overlay);
        exportClasspath(project, main);

        if (!rows.isEmpty()) {
            FileCollection classpath = referenceClasspath(project, referencePath);
            List<Scope> scopes = new ArrayList<>();
            FileCollection ideClasspath = classpath;
            for (int i = 0; i < boundaries.size(); i++) {
                Boundary boundary = boundaries.get(i);
                if (!overlay.hasJava(i)) {
                    continue;
                }
                SourceDirectorySet inputs = project.getObjects().sourceDirectorySet("boundary" + i, boundary.path());
                overlay.scopedSources(inputs, i);
                FileCollection libraries = boundary.rows().isEmpty() ? project.files()
                        : referenceClasspath(project, boundary.reference());
                scopes.add(new Scope(inputs, libraries, boundary.rows()));
                ideClasspath = ideClasspath.plus(libraries);
            }
            if (ide != null) {
                IdeSources.configure(project, main, ide, ideClasspath, rows, target.profile().classMajor());
            }
            compileRenamed(project, sources, classpath, scopes);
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
        if (overlay.hasMethods()) {
            compose(project, overlay, sources);
        } else {
            overlay.apply(sources, "java");
        }
        sources.include("**/*.java");
        if (!bindings.isEmpty()) {
            addBindings(project, sources);
        }
        return sources;
    }

    private void compose(Project project, Overlay overlay, SourceDirectorySet sources) {
        SourceDirectorySet base = project.getObjects().sourceDirectorySet("baseJava", "Base Java");
        SourceDirectorySet methods = project.getObjects().sourceDirectorySet("methods", "Method overlays");
        List<SourceDirectorySet> inherited = new ArrayList<>();
        for (int depth = overlay.layerCount() - 1; depth > 0; depth--) {
            SourceDirectorySet layer = project.getObjects().sourceDirectorySet("inherited" + depth, "Inherited layer " + depth);
            overlay.inheritedMethods(layer, depth);
            layer.include("**/*.java");
            inherited.add(layer);
        }
        overlay.apply(base, "java");
        overlay.apply(methods, "methods");
        TaskProvider<ComposeSources> generator = project.getTasks().register("composeSources", ComposeSources.class, task -> {
            task.getSources().from(base.include("**/*.java"));
            inherited.forEach(task::inherit);
            task.getMethods().from(methods.include("**/*.java"));
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/composed/java"));
        });
        sources.srcDir(generator.flatMap(ComposeSources::getOutput));
        if (active) {
            IdeSources.sync(project, generator);
        }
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

    private FileCollection referenceClasspath(Project project, String referencePath) {
        Project reference = project.getRootProject().project(referencePath);
        ConfigurableFileCollection baseClasspath = project.files();
        project.getGradle().projectsEvaluated(ignored -> {
            TaskProvider<ReferenceClasspath> export = reference.getTasks()
                    .named("multiverReference", ReferenceClasspath.class);
            baseClasspath.from(export.flatMap(ReferenceClasspath::getIndex).map(ReferenceClasspath::entries));
        });
        return baseClasspath;
    }

    private void compileRenamed(Project project, SourceDirectorySet sources, FileCollection baseClasspath,
                                List<Scope> scopes) {
        TaskProvider<RenameSources> transform = project.getTasks().register(
                "renameSources", RenameSources.class, task -> {
            task.getSources().from(sources);
            scopes.forEach(scope -> task.addScope(scope.inputs(), scope.libraries(), scope.rows()));
            task.getRows().set(rows);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/renames/java"));
            task.getReferenceClasspath().from(baseClasspath);
        });
        project.getTasks().named("compileJava", JavaCompile.class, task ->
                task.source(transform.flatMap(RenameSources::getOutput)));
    }
}
