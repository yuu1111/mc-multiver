package dev.mcmultiver;

import java.io.*;
import java.nio.file.Files;
import java.util.List;
import net.fabricmc.loom.api.LoomGradleExtensionAPI;
import org.gradle.api.Project;
import org.gradle.language.jvm.tasks.ProcessResources;

final class FabricAdapter {
    private static final String LOADER = "0.20.1";

    static boolean remap(Nodes.Target target) { return target.minecraft().equals("1.21.1"); }

    static void apply(Project project, Nodes.Target target) {
        boolean remap = remap(target);
        project.getPluginManager().apply(remap ? "net.fabricmc.fabric-loom-remap" : "net.fabricmc.fabric-loom");
        var deps = project.getDependencies();
        deps.add("minecraft", "com.mojang:minecraft:" + target.minecraft());
        var loom = project.getExtensions().getByType(LoomGradleExtensionAPI.class);
        if (remap) deps.add("mappings", loom.officialMojangMappings());
        String scope = remap ? "modImplementation" : "implementation";
        deps.add(scope, "net.fabricmc:fabric-loader:" + LOADER);
        deps.add(scope, "net.fabricmc.fabric-api:fabric-api:" + target.dependency());
    }

    static void metadata(Project project, Nodes.Target target, String modId) {
        var values = java.util.Map.of("minecraft", target.minecraft(), "loader", LOADER,
                "api", target.dependency(), "modId", modId, "java", target.javaVersion(), "version", project.getRootProject().getVersion().toString());
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().properties(values);
            task.filesMatching("fabric.mod.json", file -> file.expand(values));
        });
    }

    static void access(Project project, File source, List<String> rows, boolean official) {
        // Loom reads the widener during project evaluation, before any task can produce it.
        var file = project.getLayout().getBuildDirectory().file("loom-input/mod.accesswidener").get();
        try {
            var path = file.getAsFile().toPath();
            String text = GenerateAccess.widener(Files.readString(source.toPath()),
                    source.getName().endsWith(".accesswidener"), rows, official);
            Files.createDirectories(path.getParent());
            if (!Files.exists(path) || !Files.readString(path).equals(text)) Files.writeString(path, text);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        project.getExtensions().getByType(LoomGradleExtensionAPI.class).getAccessWidenerPath().set(file);
    }
}
