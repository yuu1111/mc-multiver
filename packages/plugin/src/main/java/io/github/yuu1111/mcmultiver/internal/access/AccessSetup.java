package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.ForgeNames;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.neoforged.moddevgradle.dsl.ModDevExtension;
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension;
import net.neoforged.moddevgradle.legacyforge.dsl.ObfuscationExtension;
import net.neoforged.srgutils.IMappingFile;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class AccessSetup {
    private AccessSetup() {}

    public static void configureWidener(Project project, List<String> rows, boolean official,
                                         RegularFileProperty loomInput, List<String> modules) {
        File source = accessFile(project.getRootProject(), modules);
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

    public static void configureTransformer(Project project, ModDevExtension neoForge, List<String> rows,
                                            List<String> modules) {
        File source = accessFile(project.getRootProject(), modules);
        if (source == null) {
            return;
        }
        TaskProvider<GenerateAccess> generation = registerGeneration(project, source, rows, false);
        includeTransformer(project, neoForge, generation.flatMap(GenerateAccess::getTransformer));
        if (neoForge instanceof LegacyForgeExtension) {
            remapTransformer(project);
        }
    }

    public static void configureForgeGradle(Project project, NodeTarget target, List<String> rows, List<String> modules) {
        File source = accessFile(project.getRootProject(), modules);
        if (source == null) {
            return;
        }
        Provider<Directory> directory = project.getLayout().getBuildDirectory().dir("forgegradle");
        TaskProvider<GenerateAccess> generation = registerGeneration(project, source, rows, false);
        generation.configure(task -> {
            task.dependsOn(target.profile().mcpOnly() ? "prepareMcpBridge" : "prepareForgeGradle");
            task.getRows().addAll(SourcePipeline.mappingDirectory(project, target).map(dir -> {
                try {
                    return ForgeNames.rows(dir.getAsFile().toPath(), target.minecraft());
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }
            }));
        });
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(generation.flatMap(GenerateAccess::getTransformer), spec -> spec.into("META-INF")));
        Provider<RegularFile> mappings = directory.map(dir -> dir.file("named.srg"));
        remapTransformer(project, mappings);
        Provider<RegularFile> rules = generation.flatMap(GenerateAccess::getTransformer);
        project.getTasks().register("forgeAccessRules", org.gradle.api.tasks.Sync.class, task -> {
            task.dependsOn(generation);
            task.getInputs().file(mappings);
            task.into(project.getLayout().getBuildDirectory().dir("forge-rules"));
            task.from(rules, spec -> spec.filter(line -> {
                try {
                    return remapMember(line, IMappingFile.load(mappings.get().getAsFile()));
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }
            }));
        });
    }

    private static void remapTransformer(Project project) {
        Provider<RegularFile> mappings = project.getExtensions().getByType(ObfuscationExtension.class)
                .getNamedToSrgMappings();
        remapTransformer(project, mappings);
    }

    private static void remapTransformer(Project project, Provider<RegularFile> mappings) {
        project.getTasks().named("jar", Jar.class, jar -> {
            jar.getInputs().file(mappings);
            jar.filesMatching("META-INF/accesstransformer.cfg", file -> {
                try {
                    IMappingFile srg = IMappingFile.load(mappings.get().getAsFile());
                    file.filter(line -> remapMember(line, srg));
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
        });
    }

    private static String remapMember(String line, IMappingFile srg) {
        String[] parts = line.split(" ", 4);
        if (parts.length < 3 || line.stripLeading().startsWith("#")) {
            return line;
        }
        IMappingFile.IClass owner = srg.getClass(parts[1].replace('.', '/'));
        if (owner == null || parts[2].startsWith("#")) {
            return line;
        }
        String member = parts[2];
        int paren = member.indexOf('(');
        if (paren < 0) {
            parts[2] = owner.remapField(member);
        } else {
            String descriptor = member.substring(paren);
            parts[2] = owner.remapMethod(member.substring(0, paren), descriptor) + descriptor;
        }
        return String.join(" ", parts);
    }

    private static void writeIfChanged(Path path, String contents) throws IOException {
        if (Files.exists(path) && Files.readString(path).equals(contents)) {
            return;
        }
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents);
    }

    private static File accessFile(Project root, List<String> modules) {
        File access = root.file("src/main/access");
        for (String module : modules) {
            File selected = accessFile(new File(access, module.replaceFirst("_([a-z])", "/$1")));
            if (selected != null) {
                return selected;
            }
        }
        return accessFile(access);
    }

    private static File accessFile(File directory) {
        File widener = new File(directory, "mod.accesswidener");
        File transformer = new File(directory, "accesstransformer.cfg");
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

    private static void includeTransformer(Project project, ModDevExtension neoForge,
                                             Provider<RegularFile> transformer) {
        neoForge.getAccessTransformers().from(transformer);
        project.getTasks().named("processResources", ProcessResources.class, task ->
                task.from(transformer, spec -> {
                    spec.into("META-INF");
                    spec.setDuplicatesStrategy(DuplicatesStrategy.FAIL);
                }));
    }
}
