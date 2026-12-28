package io.github.yuu1111.mcmultiver.internal.access;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class AccessSetup {
    private AccessSetup() {}

    public static void configureWidener(Project project, List<String> rows, boolean official,
                                         RegularFileProperty loomInput) {
        File source = accessFile(project.getRootProject());
        if (source == null) {
            return;
        }
        TaskProvider<GenerateAccess> generation = registerGeneration(project, source, rows, official);
        RegularFile widener = project.getLayout().getProjectDirectory().file("loom-input/mod.accesswidener");
        try {
            String contents = GenerateAccess.widener(Files.readString(source.toPath()),
                    source.getName().endsWith(".accesswidener"), rows, official);
            writeIfChanged(widener.getAsFile().toPath(), contents);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        loomInput.set(widener);
        includeWidener(project, generation.flatMap(GenerateAccess::getWidener));
    }

    public static void configureTransformer(Project project, NeoForgeExtension neoForge, List<String> rows) {
        File source = accessFile(project.getRootProject());
        if (source == null) {
            return;
        }
        TaskProvider<GenerateAccess> generation = registerGeneration(project, source, rows, false);
        includeTransformer(project, neoForge, generation.flatMap(GenerateAccess::getTransformer));
    }

    private static void writeIfChanged(Path path, String contents) throws IOException {
        if (Files.exists(path) && Files.readString(path).equals(contents)) {
            return;
        }
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents);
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

    private static void includeTransformer(Project project, NeoForgeExtension neoForge,
                                             Provider<RegularFile> transformer) {
        neoForge.getAccessTransformers().from(transformer);
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(transformer, spec -> {
                    spec.into("META-INF");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                }));
    }
}
