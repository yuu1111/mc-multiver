package dev.mcmultiver;

import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;

public final class Artifacts {
    private final Project project;
    private final Nodes nodes;
    private final Nodes.Target target;

    Artifacts(Project project, Nodes nodes, Nodes.Target target) {
        this.project = project;
        this.nodes = nodes;
        this.target = target;
    }

    public void verify(String archive, String sourceSet) {
        register(archive, sourceSet, false);
    }

    public void verifyRemapped(String archive, String sourceSet) {
        register(archive, sourceSet, true);
    }

    private void register(String archive, String sourceSet, boolean remapped) {
        var sources = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets().getByName(sourceSet);
        var name = "verify" + Character.toUpperCase(archive.charAt(0)) + archive.substring(1);
        VerifyArtifacts.registerArchive(project, target, nodes, sources, archive, name, remapped);
        project.getTasks().named("verifyArtifacts", task -> task.dependsOn(name));
    }
}
