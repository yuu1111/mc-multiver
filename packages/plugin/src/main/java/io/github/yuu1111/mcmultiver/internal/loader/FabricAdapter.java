package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.access.GenerateAccess;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import net.fabricmc.loom.api.LoomGradleExtensionAPI;
import org.gradle.api.Project;
import org.gradle.api.artifacts.dsl.DependencyHandler;
import org.gradle.api.file.RegularFile;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class FabricAdapter {
    private static final String LOADER_VERSION = "0.20.1";
    private static final String LOOM_PLUGIN = "net.fabricmc.fabric-loom";
    private static final String REMAP_PLUGIN = "net.fabricmc.fabric-loom-remap";

    private FabricAdapter() {}

    public static boolean remap(NodeTarget target) {
        return target.minecraft().equals("1.21.1");
    }

    public static void apply(Project project, NodeTarget target) {
        boolean needsRemap = remap(target);
        project.getPluginManager().apply(needsRemap ? REMAP_PLUGIN : LOOM_PLUGIN);

        DependencyHandler dependencies = project.getDependencies();
        dependencies.add("minecraft", "com.mojang:minecraft:" + target.minecraft());
        if (needsRemap) {
            dependencies.add("mappings", loom(project).officialMojangMappings());
        }

        String configuration = needsRemap ? "modImplementation" : "implementation";
        dependencies.add(configuration, "net.fabricmc:fabric-loader:" + LOADER_VERSION);
        dependencies.add(configuration, "net.fabricmc.fabric-api:fabric-api:" + target.dependency());
    }

    public static void metadata(Project project, NodeTarget target, String modId) {
        Map<String, Object> properties = Map.of(
                "minecraft", target.minecraft(),
                "loader", LOADER_VERSION,
                "api", target.dependency(),
                "modId", modId,
                "java", target.javaVersion(),
                "version", project.getRootProject().getVersion().toString());
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().properties(properties);
            task.filesMatching("fabric.mod.json", file -> file.expand(properties));
        });
    }

    public static void access(Project project, File source, List<String> renameRows, boolean official) {
        RegularFile widener = project.getLayout().getProjectDirectory().file("loom-input/mod.accesswidener");
        try {
            String sourceText = Files.readString(source.toPath());
            boolean inputWidener = source.getName().endsWith(".accesswidener");
            String contents = GenerateAccess.widener(sourceText, inputWidener, renameRows, official);
            writeIfChanged(widener.getAsFile().toPath(), contents);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        loom(project).getAccessWidenerPath().set(widener);
    }

    private static void writeIfChanged(Path path, String contents) throws IOException {
        if (Files.exists(path) && Files.readString(path).equals(contents)) {
            return;
        }
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents);
    }

    private static LoomGradleExtensionAPI loom(Project project) {
        return project.getExtensions().getByType(LoomGradleExtensionAPI.class);
    }
}
