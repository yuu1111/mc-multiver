package io.github.yuu1111.mcmultiver.internal.model;

import io.github.yuu1111.mcmultiver.Loader;

import java.util.Locale;

import org.gradle.api.GradleException;

public record NodeTarget(String minecraft, Loader loader, int javaVersion, String dependency, String dataType) {
    public static NodeTarget forVersion(String minecraft, Loader loader) {
        boolean fabric = loader == Loader.FABRIC;
        return switch (minecraft) {
            case "1.21.1" -> new NodeTarget(minecraft, loader, 21,
                    fabric ? "0.116.19+1.21.1" : "21.1.269", "data");
            case "26.4.1" -> new NodeTarget(minecraft, loader, 25,
                    fabric ? "0.170.1+26.4.1" : "26.4.1.7-beta", "clientData");
            default -> throw new GradleException("No toolchain profile for " + minecraft + " / " + loader);
        };
    }

    public NodeTarget withDependency(String dependency) {
        return new NodeTarget(minecraft, loader, javaVersion, dependency, dataType);
    }

    public static String id(String minecraft, Loader loader) {
        return minecraft + "-" + loader.name().toLowerCase(Locale.ROOT);
    }

    public String id() {
        return id(minecraft, loader);
    }
}
