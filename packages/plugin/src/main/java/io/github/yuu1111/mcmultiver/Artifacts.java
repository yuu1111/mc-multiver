package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.bytecode.VerifyArtifacts;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.Set;
import java.util.TreeSet;

import org.gradle.api.Project;
import org.gradle.api.file.RegularFile;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.jvm.tasks.Jar;

public final class Artifacts {
    private final Project project;
    private final Nodes nodes;
    private final NodeTarget target;

    Artifacts(Project project, Nodes nodes, NodeTarget target) {
        this.project = project;
        this.nodes = nodes;
        this.target = target;
    }

    static void registerAll(Project root, Nodes nodes) {
        root.getTasks().register("verifyAll", task -> {
            task.setGroup("verification");
            task.setDescription("Build, test and verify the distribution JAR of every node.");
            for (String id : nodes.targets.keySet()) {
                String path = ":" + id + ":";
                task.dependsOn(path + "build", path + "test", path + "verifyArtifacts");
            }
        });
    }

    static void register(Project project, NodeTarget target, Nodes nodes, SourceSet main, String artifact) {
        boolean remap = artifact.equals("remapJar");
        registerArchive(project, target, nodes, main, artifact, "verifyArtifacts", remap);
        project.getExtensions().add("multiverArtifacts", new Artifacts(project, nodes, target));
    }

    static void remapped(Project project) {
        Provider<RegularFile> archive = project.getTasks().named("remapJar", Jar.class).flatMap(Jar::getArchiveFile);
        project.getTasks().named("verifyArtifacts", VerifyArtifacts.class, task -> {
            task.getArchive().set(archive);
            task.getRemapped().set(true);
        });
    }

    static void registerArchive(Project project, NodeTarget target, Nodes nodes, SourceSet main,
                                String artifact, String verification, boolean remap) {
        Provider<RegularFile> archive = project.getTasks().named(artifact, Jar.class).flatMap(Jar::getArchiveFile);
        project.getTasks().register(verification, VerifyArtifacts.class, task -> {
            task.setGroup("verification");
            task.getArchive().set(archive);
            task.getClasses().from(main.getOutput().getClassesDirs());
            task.getMajor().set(target.javaVersion() + 44);
            task.getRemapped().set(remap);
            Set<String> foreign = new TreeSet<>();
            for (String id : nodes.targets.keySet()) {
                foreign.addAll(nodes.bindings(id).values());
            }
            foreign.removeAll(nodes.bindings(target.id()).values());
            task.getForeignImplementations().set(foreign);
        });
    }

    public void verify(String archive, String sourceSet) {
        register(archive, sourceSet, false);
    }

    public void verifyRemapped(String archive, String sourceSet) {
        register(archive, sourceSet, true);
    }

    private void register(String archive, String sourceSet, boolean remapped) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        SourceSet sources = java.getSourceSets().getByName(sourceSet);
        String name = "verify" + Character.toUpperCase(archive.charAt(0)) + archive.substring(1);
        registerArchive(project, target, nodes, sources, archive, name, remapped);
        project.getTasks().named("verifyArtifacts", task -> task.dependsOn(name));
    }
}
