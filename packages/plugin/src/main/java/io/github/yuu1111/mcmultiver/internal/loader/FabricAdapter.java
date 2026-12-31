package io.github.yuu1111.mcmultiver.internal.loader;

import io.github.yuu1111.mcmultiver.internal.access.AccessSetup;
import io.github.yuu1111.mcmultiver.internal.model.MinecraftProfile;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.List;
import java.util.Map;

import net.fabricmc.loom.api.LoomGradleExtensionAPI;
import org.gradle.api.Project;
import org.gradle.api.artifacts.dsl.DependencyHandler;
import org.gradle.language.jvm.tasks.ProcessResources;

public final class FabricAdapter {
    private static final String LOADER_VERSION = MinecraftProfile.fabricLoaderVersion();
    private static final String LOOM_PLUGIN = "net.fabricmc.fabric-loom";
    private static final String REMAP_PLUGIN = "net.fabricmc.fabric-loom-remap";

    private FabricAdapter() {}

    public static void apply(Project project, NodeTarget target) {
        boolean needsRemap = target.remapped();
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
                "apiId", List.of("1.14.4", "1.15.2", "1.16.5", "1.17.1").contains(target.minecraft()) ? "fabric" : "fabric-api",
                "modId", modId,
                "java", target.javaVersion(),
                "version", project.getRootProject().getVersion().toString());
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().properties(properties);
            task.filesMatching("fabric.mod.json", file -> file.expand(properties));
        });
    }

    public static void access(Project project, NodeTarget target, List<String> renameRows, List<String> modules) {
        AccessSetup.configureWidener(project, renameRows, !target.remapped(), loom(project).getAccessWidenerPath(), modules);
    }

    private static LoomGradleExtensionAPI loom(Project project) {
        return project.getExtensions().getByType(LoomGradleExtensionAPI.class);
    }
}
