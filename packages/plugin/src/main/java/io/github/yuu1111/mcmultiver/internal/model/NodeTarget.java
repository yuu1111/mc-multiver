package io.github.yuu1111.mcmultiver.internal.model;

import io.github.yuu1111.mcmultiver.Loader;

public record NodeTarget(MinecraftProfile profile, Loader loader, String dependency) {
    public static NodeTarget forVersion(String minecraft, Loader loader) {
        MinecraftProfile profile = MinecraftProfile.forVersion(minecraft, loader);
        return new NodeTarget(profile, loader, profile.dependency(loader));
    }

    public NodeTarget withDependency(String dependency) {
        return new NodeTarget(profile, loader, dependency);
    }

    public String minecraft() {
        return profile.version();
    }

    public int javaVersion() {
        return profile.javaVersion();
    }

    public boolean usesForgeToolchain() {
        return loader != Loader.FABRIC && profile.usesForgeToolchain();
    }

    public boolean usesForgeGradle() {
        return loader == Loader.FORGE && profile.forgeGradle() != null;
    }

    public boolean usesForgeGradle22() {
        return usesForgeGradle() && "2.2-SNAPSHOT".equals(profile.forgeGradle());
    }

    public boolean usesSnapshotMappings() {
        return usesForgeGradle() && profile.mcpSnapshot() != null;
    }

    public boolean remapped() {
        return loader == Loader.FABRIC && profile.fabricRemap();
    }

    public static String id(String minecraft, Loader loader) {
        return minecraft + "-" + loader.id();
    }

    public String id() {
        return id(minecraft(), loader);
    }
}
