package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.loader.FabricAdapter;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.language.jvm.tasks.ProcessResources;
import java.util.List;

public final class AccessSetup {
    private AccessSetup() {}

    public static void configure(Project project, NeoForgeExtension neo, List<String> rows, boolean official) {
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
}
