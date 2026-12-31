package io.github.yuu1111.mcmultiver.internal.model;

import io.github.yuu1111.mcmultiver.Loader;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

import org.gradle.api.GradleException;

public record MinecraftProfile(String version, int javaVersion, String forgeVersion, String fabricApiVersion,
                               boolean usesForgeToolchain, boolean fabricRemap, DatagenMode neoForgeDatagen) {
    private static final int CLASS_MAJOR_OFFSET = 44;
    private static final Properties DEFAULTS = loadDefaults();

    private static Properties loadDefaults() {
        Properties properties = new Properties();
        try (InputStream input = Loader.class.getResourceAsStream("minecraft.properties")) {
            properties.load(Objects.requireNonNull(input, "Missing minecraft.properties"));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return properties;
    }

    public static String fabricLoaderVersion() {
        return DEFAULTS.getProperty("fabric.loader");
    }

    public String forgeGradle() {
        return DEFAULTS.getProperty(version + ".forgeGradle");
    }

    public String mcpSnapshot() {
        return DEFAULTS.getProperty(version + ".mcpSnapshot");
    }

    public boolean mcpOnly() {
        return Boolean.parseBoolean(DEFAULTS.getProperty(version + ".mcpOnly"));
    }

    public boolean launchWrapper() {
        return Boolean.parseBoolean(DEFAULTS.getProperty(version + ".launchWrapper"));
    }

    public String assetIndexSha1() {
        return Objects.requireNonNull(DEFAULTS.getProperty(version + ".assetIndexSha1"), "Missing asset index for " + version);
    }

    public String forgeAdapter() {
        return DEFAULTS.getProperty(version + ".forgeAdapter");
    }

    public String forgeMixin() {
        return DEFAULTS.getProperty(version + ".forgeMixin");
    }

    public String binaryPatcher() {
        return Objects.requireNonNull(DEFAULTS.getProperty(version + ".binaryPatcher"), "Missing binaryPatcher for " + version);
    }

    public List<String> installerTools() {
        String tools = DEFAULTS.getProperty(version + ".installerTools");
        return tools == null ? List.of() : List.of(tools.split(","));
    }

    public int classMajor() {
        return javaVersion + CLASS_MAJOR_OFFSET;
    }

    public static Loader forgeLoader(String version) {
        String forgeLoader = DEFAULTS.getProperty(version + ".forgeLoader");
        if (forgeLoader == null) {
            throw new GradleException("No toolchain profile for " + version);
        }
        return Loader.valueOf(forgeLoader.toUpperCase(Locale.ROOT));
    }

    static MinecraftProfile forVersion(String version, Loader loader) {
        if (forgeLoader(version) != loader && (loader != Loader.FABRIC || !DEFAULTS.containsKey(version + ".fabricApi"))) {
            throw new GradleException("No toolchain profile for " + version + " / " + loader);
        }
        String[] module = DEFAULTS.getProperty(version + ".forgeModule").split(":");
        return new MinecraftProfile(version, Integer.parseInt(DEFAULTS.getProperty(version + ".java")),
                module[2], DEFAULTS.getProperty(version + ".fabricApi"), module[1].equals("forge"),
                Boolean.parseBoolean(DEFAULTS.getProperty(version + ".fabricRemap")),
                DatagenMode.valueOf(DEFAULTS.getProperty(version + ".datagen")));
    }

    String dependency(Loader loader) {
        return switch (loader) {
            case FABRIC -> fabricApiVersion;
            case FORGE, NEOFORGE -> forgeVersion;
        };
    }
}
