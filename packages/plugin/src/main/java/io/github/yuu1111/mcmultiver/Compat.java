package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import org.gradle.api.GradleException;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Compat {
    private final Map<String, String> implementations = new LinkedHashMap<>();

    public void bind(String minecraft, Loader loader, String implementation) {
        String id = NodeTarget.id(minecraft, loader);
        if (implementations.putIfAbsent(id, JavaTypes.qualifiedName(implementation)) != null) {
            throw new GradleException("Duplicate compatibility implementation for " + id);
        }
    }

    String select(String api, String id) {
        String implementation = implementations.get(id);
        if (implementation == null) {
            throw new GradleException("Missing implementation of " + api + " for " + id);
        }
        return implementation;
    }
}
