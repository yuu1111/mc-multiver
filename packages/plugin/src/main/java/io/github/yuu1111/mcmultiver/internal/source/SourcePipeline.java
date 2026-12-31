package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.SourceLayout;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.Directory;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;

public record SourcePipeline(SourceLayout.Layout layout, NodeTarget target, boolean active, Map<String, String> bindings,
                             String referencePath, List<String> rows, List<Module> modules,
                             List<Path> sourceRoots, Module mcpMembers, String snapshotReference, String mcpReference) {
    public record Module(String name, String reference, List<String> rows) {}

    private record Scope(List<String> inputs, FileCollection libraries, List<String> rows) {}

    public void attach(Project project, SourceSet set) {
        Overlay overlay = select(project);
        TaskProvider<ComposeSources> task = compose(project, set.getName(), overlay);
        Provider<Directory> java = task.flatMap(t -> t.getOutput().dir("java"));
        if (!rows.isEmpty() && target.javaVersion() > 8) {
            List<Scope> scopes = scopes(project, overlay);
            String name = set.getName();
            String transform = "rename" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Sources";
            java = rename(project, transform, java, referenceClasspath(project, referencePath), scopes,
                    "generated/renames/" + name + "/java").flatMap(RenameSources::getOutput);
        }
        set.getJava().setSrcDirs(List.of(java));
        set.getResources().setSrcDirs(List.of(task.flatMap(t -> t.getOutput().dir("resources"))));
    }

    private Overlay select(Project project) {
        List<String> names = modules.stream().map(Module::name).toList();
        Path root = project.getRootDir().toPath();
        return new Overlay(layout, sourceRoots.stream().map(root::resolve).toList(), names, java.util.Set.copyOf(bindings.values()));
    }

    private static TaskProvider<ComposeSources> compose(Project project, String name, Overlay overlay) {
        String taskName = name.equals("main") ? "composeSources" : "compose" + Character.toUpperCase(name.charAt(0))
                + name.substring(1) + "Sources";
        return project.getTasks().register(taskName, ComposeSources.class, task -> {
            task.select(overlay);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/composed/" + name));
        });
    }

    public static Provider<Directory> mappingDirectory(Project project, NodeTarget target) {
        return project.getLayout().getBuildDirectory().dir(target.profile().mcpOnly() ? "mcp-bridge" : "forgegradle");
    }

    private void configureMcpBridge(Project project) {
        Project adjacent = project.project(mcpReference);
        Provider<Directory> names = adjacent.getLayout().getBuildDirectory().dir("forgegradle");
        Provider<Directory> snapshot = project.getLayout().getBuildDirectory().dir("forgegradle");
        Provider<Directory> output = mappingDirectory(project, target);
        project.getTasks().register("prepareMcpBridge", org.gradle.api.tasks.Sync.class, task -> {
            task.dependsOn("prepareForgeGradle", mcpReference + ":prepareForgeGradle");
            task.from(names, files -> files.include("joined.tsrg", "*_mappings.txt"));
            task.from(snapshot, files -> files.include("fields.csv", "methods.csv"));
            task.into(output);
        });
    }

    public void configureGenerated(Project project) {
        configureExisting(project);
    }

    public void configureExisting(Project project) {
        if (mcpReference != null) {
            configureMcpBridge(project);
        }
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        SourceSet main = java.getSourceSets().getByName("main");
        Overlay overlay = select(project);
        TaskProvider<ComposeSources> generator = compose(project, "main", overlay);
        SourceSet ide = active && !rows.isEmpty() ? java.getSourceSets().create("multiverIde") : null;
        SourceDirectorySet sources = ide == null ? project.getObjects().sourceDirectorySet("overlayJava", "Overlay Java")
                : ide.getJava();
        sources.srcDir(generator.flatMap(task -> task.getOutput().dir("java")));
        if (active) {
            IdeSources.sync(project, generator);
        }
        if (!bindings.isEmpty()) {
            addBindings(project, sources);
        }
        main.getResources().srcDir(generator.flatMap(task -> task.getOutput().dir("resources")));
        exportClasspath(project, main);
        if (!rows.isEmpty()) {
            FileCollection classpath = referenceClasspath(project, referencePath);
            List<Scope> scopes = scopes(project, overlay);
            if (ide != null) {
                FileCollection ideClasspath = classpath;
                for (Scope scope : scopes) {
                    ideClasspath = ideClasspath.plus(scope.libraries());
                }
                IdeSources.configure(project, main, ide, ideClasspath, rows, target.profile().classMajor());
            }
            compileTransformed(project, rename(project, "renameSources", sources, classpath, scopes,
                    "generated/renames/java"));
        } else if (target.javaVersion() == 8) {
            compileJava8(project, sources);
        } else {
            main.getJava().source(sources);
        }
    }

    private List<Scope> scopes(Project project, Overlay overlay) {
        List<Scope> scopes = new ArrayList<>();
        for (Module module : modules) {
            List<String> inputs = overlay.sources(module.name());
            if (!inputs.isEmpty() && !rows.equals(module.rows())) {
                FileCollection libraries = module.rows().isEmpty() ? project.files()
                        : referenceClasspath(project, module.reference());
                scopes.add(new Scope(inputs, libraries, module.rows()));
            }
        }
        return scopes;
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

    private TaskProvider<RenameSources> rename(Project project, String name, Object sources,
                                               FileCollection baseClasspath, List<Scope> scopes, String output) {
        return project.getTasks().register(name, RenameSources.class, task -> {
            task.getSources().from(sources);
            task.getMappingVersion().set(target.minecraft());
            scopes.forEach(scope -> task.addScope(scope.inputs(), scope.libraries(), scope.rows()));
            task.getRows().set(rows);
            task.getOutput().set(project.getLayout().getBuildDirectory().dir(output));
            task.getReferenceClasspath().from(baseClasspath);
        });
    }

    private void compileTransformed(Project project, TaskProvider<RenameSources> transform) {
        if (target.javaVersion() == 8) {
            compileJava8(project, transform.flatMap(RenameSources::getOutput));
        } else {
            project.getTasks().named("compileJava", JavaCompile.class, task ->
                    task.source(transform.flatMap(RenameSources::getOutput)));
        }
    }

    private Object snapshotSources(Project project, Object inputs) {
        FileCollection named = referenceClasspath(project, snapshotReference);
        return project.getTasks().register("mapSnapshotMembers", RenameSources.class, task -> {
            task.dependsOn(mcpReference == null ? "prepareForgeGradle" : "prepareMcpBridge");
            task.getSources().from(inputs);
            task.getMappingVersion().set(target.minecraft());
            task.getReferenceClasspath().from(named, project.getConfigurations().named("compileClasspath"));
            task.getSnapshot().from(mappingDirectory(project, target).map(dir ->
                    dir.getAsFileTree().matching(spec -> spec.include("joined.tsrg", "*_mappings.txt", "*.csv"))));
            task.getRows().empty();
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/snapshot/java"));
        }).flatMap(RenameSources::getOutput);
    }

    private void compileJava8(Project project, Object inputs) {
        Object source = snapshotReference == null ? inputs : snapshotSources(project, inputs);
        TaskProvider<PrepareJava8> prepare = project.getTasks().register("prepareJava8", PrepareJava8.class, task -> {
            task.getSources().from(source);
            task.getMappingVersion().set(target.minecraft());
            if (project.hasProperty("nodeJavaSources")) {
                task.getSources().from(project.property("nodeJavaSources"));
            }
            task.getLibraries().from(project.getConfigurations().named("compileClasspath"));
            if (target.usesForgeGradle()) {
                task.dependsOn(mcpReference == null ? "prepareForgeGradle" : "prepareMcpBridge");
                task.getMappings().from(mappingDirectory(project, target).map(dir ->
                        dir.getAsFileTree().matching(spec -> spec.include("joined.tsrg", "*_mappings.txt"))));
            }
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("generated/java8"));
        });
        Provider<Directory> lowered = prepare.flatMap(PrepareJava8::getOutput);
        if (mcpMembers != null) {
            // Composed overlays still use official types until ForgeImports resolves them to MCP names.
            FileCollection reference = referenceClasspath(project, mcpMembers.reference());
            TaskProvider<RenameSources> mapped = rename(project, "renameMcpMembers", lowered, reference,
                    List.of(), "generated/mcp-members/java");
            mapped.configure(task -> task.getRows().set(mcpMembers.rows()));
            project.getTasks().named("compileJava", JavaCompile.class, task -> task.source(mapped.flatMap(RenameSources::getOutput)));
        } else {
            project.getTasks().named("compileJava", JavaCompile.class, task -> task.source(lowered));
        }
    }
}
