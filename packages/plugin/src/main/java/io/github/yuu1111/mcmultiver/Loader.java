package io.github.yuu1111.mcmultiver;

import java.util.Locale;

public enum Loader {
    NEOFORGE,
    FABRIC,
    FORGE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
