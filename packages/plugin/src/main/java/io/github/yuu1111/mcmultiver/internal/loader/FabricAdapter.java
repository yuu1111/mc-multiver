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
    private static final String LOADER = "0.20.1";

    public static boolean remap(NodeTarget target) {
        return target.minecraft().equals("1.21.1");
    }

    public static void apply(Project project, NodeTarget target) {
        boolean remap = remap(target);
        project.getPluginManager().apply(remap ? "net.fabricmc.fabric-loom-remap" : "net.fabricmc.fabric-loom");
        DependencyHandler deps = project.getDependencies();
        deps.add("minecraft", "com.mojang:minecraft:" + target.minecraft());
        LoomGradleExtensionAPI loom = project.getExtensions().getByType(LoomGradleExtensionAPI.class);
        if (remap) {
            deps.add("mappings", loom.officialMojangMappings());
        }
        String scope = remap ? "modImplementation" : "implementation";
        deps.add(scope, "net.fabricmc:fabric-loader:" + LOADER);
        deps.add(scope, "net.fabricmc.fabric-api:fabric-api:" + target.dependency());
    }

    public static void metadata(Project project, NodeTarget target, String modId) {
        Map<String, Object> values = Map.of("minecraft", target.minecraft(), "loader", LOADER,
                "api", target.dependency(), "modId", modId, "java", target.javaVersion(),
                "version", project.getRootProject().getVersion().toString());
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().properties(values);
            task.filesMatching("fabric.mod.json", file -> file.expand(values));
        });
    }

    public static void access(Project project, File source, List<String> rows, boolean official) {
        RegularFile file = project.getLayout().getProjectDirectory().file("loom-input/mod.accesswidener");
        try {
            Path path = file.getAsFile().toPath();
            String text = GenerateAccess.widener(Files.readString(source.toPath()),
                    source.getName().endsWith(".accesswidener"), rows, official);
            Files.createDirectories(path.getParent());
            if (!Files.exists(path) || !Files.readString(path).equals(text)) {
                Files.writeString(path, text);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        project.getExtensions().getByType(LoomGradleExtensionAPI.class).getAccessWidenerPath().set(file);
    }
}
