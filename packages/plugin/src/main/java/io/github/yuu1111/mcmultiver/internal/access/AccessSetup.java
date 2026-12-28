package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.loader.FabricAdapter;

import java.io.File;
import java.util.List;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class AccessSetup {
    private AccessSetup() {}

    public static void configure(Project project, NeoForgeExtension neoForge, List<String> rows, boolean official) {
        File source = accessFile(project.getRootProject());
        if (source == null) {
            return;
        }

        TaskProvider<GenerateAccess> generate = project.getTasks()
                .register("generateAccess", GenerateAccess.class, task -> {
                    task.getOfficial().set(official);
                    task.getSource().set(source);
                    task.getRows().set(rows);
                    Provider<Directory> output = project.getLayout().getBuildDirectory().dir("generated/access");
                    task.getTransformer().set(output.map(dir -> dir.file("META-INF/accesstransformer.cfg")));
                    task.getWidener().set(output.map(dir -> dir.file("mod.accesswidener")));
                });

        if (neoForge == null) {
            FabricAdapter.access(project, source, rows, official);
            project.getTasks().named("processResources", ProcessResources.class, task ->
                    task.from(generate.flatMap(GenerateAccess::getWidener)));
            return;
        }

        Provider<RegularFile> transformer = generate.flatMap(GenerateAccess::getTransformer);
        neoForge.getAccessTransformers().from(transformer);
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(transformer, spec -> {
                    spec.into("META-INF");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                }));
    }

    private static File accessFile(Project root) {
        File widener = root.file("src/main/access/mod.accesswidener");
        File transformer = root.file("src/main/access/accesstransformer.cfg");
        if (widener.isFile() && transformer.isFile()) {
            throw new GradleException("Choose one access file: " + widener + " or " + transformer);
        }
        if (widener.isFile()) {
            return widener;
        }
        return transformer.isFile() ? transformer : null;
    }
}
