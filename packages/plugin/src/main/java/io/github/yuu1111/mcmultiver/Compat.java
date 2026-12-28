package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.LinkedHashMap;
import java.util.Map;

import org.gradle.api.GradleException;

public final class Compat {
    private final Map<String, String> implementationsByNode = new LinkedHashMap<>();

    public void bind(String minecraft, Loader loader, String implementation) {
        String nodeId = NodeTarget.id(minecraft, loader);
        String qualifiedName = JavaTypes.qualifiedName(implementation);
        String previous = implementationsByNode.putIfAbsent(nodeId, qualifiedName);
        if (previous != null) {
            throw new GradleException("Duplicate compatibility implementation for " + nodeId);
        }
    }

    String select(String api, String nodeId) {
        String implementation = implementationsByNode.get(nodeId);
        if (implementation == null) {
            throw new GradleException("Missing implementation of " + api + " for " + nodeId);
        }
        return implementation;
    }
}
