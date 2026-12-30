package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.LinkedHashMap;
import java.util.Map;

import org.gradle.api.GradleException;

public final class Compat {
    private final Nodes nodes;
    private final Map<String, String> implementationsByNode = new LinkedHashMap<>();

    public Compat() {
        this(new Nodes());
    }

    Compat(Nodes nodes) {
        this.nodes = nodes;
    }

    public void bindVersion(String version, String implementation) {
        boolean found = false;
        for (Nodes.Registration registration : nodes.registrations()) {
            NodeTarget target = registration.target();
            if (version.equals(target.minecraft())) {
                bind(target.minecraft(), target.loader(), implementation);
                found = true;
            }
        }
        if (!found) {
            throw new GradleException("No registered nodes for " + version);
        }
    }

    public void bind(String minecraft, Loader loader, String implementation) {
        String nodeId = NodeTarget.id(minecraft, loader);
        if (!nodes.registrations().isEmpty() && nodes.registration(nodeId) == null) {
            throw new GradleException("Unknown implementation target: " + nodeId);
        }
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
