package io.github.yuu1111.mcmultiver.internal.model;

import io.github.yuu1111.mcmultiver.Loader;

import org.gradle.api.GradleException;

public record MinecraftProfile(String version, int javaVersion, String neoForgeVersion, String fabricApiVersion,
                               boolean fabricRemap, DatagenMode neoForgeDatagen) {
    private static final int CLASS_MAJOR_OFFSET = 44;

    public int classMajor() {
        return javaVersion + CLASS_MAJOR_OFFSET;
    }

    static MinecraftProfile forVersion(String version, Loader loader) {
        return switch (version) {
            case "1.20.1" -> new MinecraftProfile(version, 17, "1.20.1-47.1.106", "0.92.13+1.20.1",
                    true, DatagenMode.COMBINED);
            case "1.21.1" -> new MinecraftProfile(version, 21, "21.1.269", "0.116.19+1.21.1",
                    true, DatagenMode.COMBINED);
            case "26.4.1" -> new MinecraftProfile(version, 25, "26.4.1.7-beta", "0.170.1+26.4.1",
                    false, DatagenMode.SPLIT);
            default -> throw new GradleException("No toolchain profile for " + version + " / " + loader);
        };
    }

    String dependency(Loader loader) {
        return switch (loader) {
            case FABRIC -> fabricApiVersion;
            case NEOFORGE -> neoForgeVersion;
        };
    }
}
