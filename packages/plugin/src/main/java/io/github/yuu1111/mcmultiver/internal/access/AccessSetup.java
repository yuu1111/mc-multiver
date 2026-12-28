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

        TaskProvider<GenerateAccess> generation = registerGeneration(project, source, rows, official);
        if (neoForge == null) {
            FabricAdapter.access(project, source, rows, official);
            includeWidener(project, generation.flatMap(GenerateAccess::getWidener));
        } else {
            configureTransformer(project, neoForge, generation.flatMap(GenerateAccess::getTransformer));
        }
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

    private static TaskProvider<GenerateAccess> registerGeneration(
            Project project, File source, List<String> rows, boolean official) {
        return project.getTasks().register("generateAccess", GenerateAccess.class, task -> {
            task.getSource().set(source);
            task.getRows().set(rows);
            task.getOfficial().set(official);

            Provider<Directory> output = project.getLayout().getBuildDirectory().dir("generated/access");
            task.getTransformer().set(output.map(dir -> dir.file("META-INF/accesstransformer.cfg")));
            task.getWidener().set(output.map(dir -> dir.file("mod.accesswidener")));
        });
    }

    private static void includeWidener(Project project, Provider<RegularFile> widener) {
        project.getTasks().named("processResources", ProcessResources.class, task -> task.from(widener));
    }

    private static void configureTransformer(Project project, NeoForgeExtension neoForge,
                                             Provider<RegularFile> transformer) {
        neoForge.getAccessTransformers().from(transformer);
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(transformer, spec -> {
                    spec.into("META-INF");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                }));
    }
}
