package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.bytecode.VerifyArtifacts;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.io.File;
import java.util.List;

import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.RegularFile;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;

public final class Artifacts {
    private static final String VERIFY_ARTIFACTS = "verifyArtifacts";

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
            for (Nodes.Registration node : nodes.registrations()) {
                String path = ":" + node.target().id() + ":";
                task.dependsOn(path + "build", path + "test", path + VERIFY_ARTIFACTS);
            }
        });
    }

    static void register(Project project, NodeTarget target, Nodes nodes, SourceSet main, String artifact) {
        Artifacts artifacts = new Artifacts(project, nodes, target);
        artifacts.registerVerification(VERIFY_ARTIFACTS, artifact, main, !artifact.equals("jar"));
        project.getExtensions().add("multiverArtifacts", artifacts);
    }

    static void remapped(Project project, String taskName) {
        Provider<RegularFile> archive = archiveFile(project, taskName);
        project.getTasks().named(VERIFY_ARTIFACTS, VerifyArtifacts.class, task -> {
            task.getArchive().set(archive);
            task.getRemapped().set(true);
        });
    }

    public List<File> forgeDevelopment(Directory output, List<String> mixins) {
        if (!target.usesForgeGradle() || !target.minecraft().equals("1.16.5")) {
            throw new org.gradle.api.GradleException("Unsupported ForgeGradle development node: " + target.id());
        }
        return ForgeDevelopment.direct(project, target, output, mixins);
    }

    public void forgeMixin(String refmap) {
        if (!target.usesForgeGradle()) {
            throw new org.gradle.api.GradleException("Expected ForgeGradle node: " + target.id());
        }
        ForgeGradle.mixin(project, refmap);
    }

    public void sources(String sourceSet, String role) {
        if ("main".equals(sourceSet) || !nodes.hasRole(role)) {
            throw new org.gradle.api.GradleException("Expected an additional source set and registered role: " + role);
        }
        SourceSet set = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets().getByName(sourceSet);
        SourcePipeline.attach(project, set, nodes.sourceRoots(List.of(role)),
                nodes.modules(target));
    }

    public void verify(String archive, String sourceSet) {
        registerAdditionalArchive(archive, sourceSet, false);
    }

    public void verifyRemapped(String archive, String sourceSet) {
        registerAdditionalArchive(archive, sourceSet, true);
    }

    private void registerAdditionalArchive(String archive, String sourceSet, boolean remapped) {
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        SourceSet sources = java.getSourceSets().getByName(sourceSet);
        String name = "verify" + Character.toUpperCase(archive.charAt(0)) + archive.substring(1);
        TaskProvider<VerifyArtifacts> verification = registerVerification(name, archive, sources, remapped);
        project.getTasks().named(VERIFY_ARTIFACTS, task -> task.dependsOn(verification));
    }

    private TaskProvider<VerifyArtifacts> registerVerification(String name, String archiveTask,
                                                              SourceSet sources, boolean remapped) {
        Provider<RegularFile> archive = archiveFile(project, archiveTask);
        return project.getTasks().register(name, VerifyArtifacts.class, task -> {
            task.setGroup("verification");
            task.getArchive().set(archive);
            task.getClasses().from(sources.getOutput().getClassesDirs());
            task.getMajor().set(target.profile().classMajor());
            task.getRemapped().set(remapped);
            task.getForeignImplementations().set(nodes.foreignImplementations(target));
        });
    }

    private static Provider<RegularFile> archiveFile(Project project, String taskName) {
        return project.getTasks().named(taskName, Jar.class).flatMap(Jar::getArchiveFile);
    }
}
