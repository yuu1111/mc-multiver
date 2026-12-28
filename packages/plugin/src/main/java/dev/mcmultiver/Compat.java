package dev.mcmultiver;

import java.util.LinkedHashMap;
import java.util.Map;
import javax.lang.model.SourceVersion;

import org.gradle.api.GradleException;

public final class Compat {
    private final Map<String, String> implementations = new LinkedHashMap<>();

    static String type(String name) {
        if (!SourceVersion.isName(name) || !name.contains("."))
            throw new GradleException("Expected a qualified Java type: " + name);
        return name;
    }

    public void bind(String minecraft, Loader loader, String implementation) {
        String id = Nodes.id(minecraft, loader);
        if (implementations.putIfAbsent(id, type(implementation)) != null)
            throw new GradleException("Duplicate compatibility implementation for " + id);
    }

    String select(String api, String id) {
        String implementation = implementations.get(id);
        if (implementation == null) throw new GradleException("Missing implementation of " + api + " for " + id);
        return implementation;
    }
}
