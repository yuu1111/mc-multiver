package io.github.yuu1111.mcmultiver.internal.model;

import io.github.yuu1111.mcmultiver.Loader;

import java.util.Locale;

public record NodeTarget(String minecraft, Loader loader, int javaVersion, String dependency, String dataType) {
    public static String id(String minecraft, Loader loader) {
        return minecraft + "-" + loader.name().toLowerCase(Locale.ROOT);
    }

    public String id() {
        return id(minecraft, loader);
    }
}
