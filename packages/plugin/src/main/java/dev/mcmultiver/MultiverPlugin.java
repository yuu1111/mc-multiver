package dev.mcmultiver;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.LinkedHashMap;
import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.initialization.Settings;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.Delete;
import org.gradle.api.tasks.JavaExec;
import org.gradle.jvm.tasks.Jar;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;
import org.gradle.language.jvm.tasks.ProcessResources;
import org.gradle.plugins.ide.idea.model.IdeaModel;

public final class MultiverPlugin implements Plugin<Settings> {
    @Override public void apply(Settings settings) {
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
                VerifyArtifacts.register(project, target, nodes, java.getSourceSets().getByName("main"), "jar");
                project.getPluginManager().withPlugin("net.fabricmc.fabric-loom-remap", plugin ->
                        VerifyArtifacts.remapped(project));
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
                VerifyArtifacts.registerAll(project, nodes);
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

    private void configure(Project project, Nodes.Target target, boolean active, Nodes nodes,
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
        configureAccess(project, neo, rows, fabric && !FabricAdapter.remap(target));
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
            configureDatagen(project, target, modId, neo, java);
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
        VerifyArtifacts.register(project, target, nodes, main, artifact);
    }

    private void sources(Project project, Nodes.Target target, boolean active, Nodes nodes,
                         List<String> rows, boolean generated) {
        var java = project.getExtensions().getByType(JavaPluginExtension.class);
        var main = java.getSourceSets().getByName("main");
        var root = project.getRootProject();
        var overlay = new Overlay(root.file("src"), target);
        var bindings = nodes.bindings(target.id());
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
            var reference = root.project(nodes.sourceProject(nodes.reference(target)));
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
                // Ordinary scope dependencies follow Minecraft and would hide merged owners.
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

    private void configureAccess(Project project, NeoForgeExtension neo, List<String> rows, boolean official) {
        var root = project.getRootProject();
        var aw = root.file("src/access/mod.accesswidener");
        var at = root.file("src/access/accesstransformer.cfg");
        if (!aw.isFile() && !at.isFile()) return;
        if (aw.isFile() && at.isFile()) throw new GradleException("Choose one access file: " + aw + " or " + at);
        var generate = project.getTasks().register("generateAccess", GenerateAccess.class, task -> {
            task.getOfficial().set(official);
            task.getSource().set(aw.isFile() ? aw : at);
            task.getRows().set(rows);
            var output = project.getLayout().getBuildDirectory().dir("generated/access");
            task.getTransformer().set(output.map(dir -> dir.file("META-INF/accesstransformer.cfg")));
            task.getWidener().set(output.map(dir -> dir.file("mod.accesswidener")));
        });
        if (neo == null) {
            FabricAdapter.access(project, aw.isFile() ? aw : at, rows, official);
            project.getTasks().named("processResources", ProcessResources.class, task ->
                    task.from(generate.flatMap(GenerateAccess::getWidener)));
            return;
        }
        var transformer = generate.flatMap(GenerateAccess::getTransformer);
        neo.getAccessTransformers().from(transformer);
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(transformer, spec -> {
                    spec.into("META-INF");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                }));
    }

    private void configureDatagen(Project project, Nodes.Target target, String modId,
                                  NeoForgeExtension neo, JavaPluginExtension java) {
        var data = project.getTasks().register("datagen", task -> {
            task.setGroup("mc-multiver");
            task.setDescription("Generate resources for " + target.id());
        });
        var launcher = project.getExtensions().getByType(JavaToolchainService.class)
                .launcherFor(java.getToolchain());
        var types = target.dataType().equals("clientData") ? List.of("clientData", "serverData")
                : List.of(target.dataType());
        for (String type : types) {
            boolean server = type.equals("serverData");
            String directory = server ? "serverData" : "datagen";
            String taskName = server ? "runServerData" : "runData";
            var output = project.getLayout().getBuildDirectory().dir("generated/" + directory);
            neo.getRuns().create(server ? "serverData" : "data", run -> {
                run.getType().set(type);
                run.getGameDirectory().set(project.getLayout().getBuildDirectory().dir("run/" + directory));
                run.getProgramArguments().addAll("--mod", modId, "--all", "--output",
                        output.get().getAsFile().getAbsolutePath());
            });
            project.getTasks().withType(JavaExec.class).configureEach(task -> {
                if (task.getName().equals(taskName)) task.getJavaLauncher().set(launcher);
            });
            data.configure(task -> task.dependsOn(taskName));
            project.getTasks().named("jar", Jar.class, task -> {
                task.mustRunAfter(taskName);
                task.from(output, spec -> {
                    spec.exclude(".cache/**");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                });
            });
        }
    }
}
