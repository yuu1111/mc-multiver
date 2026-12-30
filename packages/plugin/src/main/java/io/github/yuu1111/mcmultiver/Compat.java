package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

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

    public void bindBefore(String version, String implementation) {
        bindBoundary(version, false, implementation);
    }

    public void bindSince(String version, String implementation) {
        bindBoundary(version, true, implementation);
    }

    private void bindBoundary(String version, boolean since, String implementation) {
        if (nodes.registrations().stream().noneMatch(node -> node.target().minecraft().equals(version))) {
            throw new GradleException("Unknown compatibility boundary: " + version);
        }
        ReleaseVersion pivot = ReleaseVersion.parse(version);
        bindMatching(value -> (ReleaseVersion.parse(value).compareTo(pivot) >= 0) == since,
                (since ? "since " : "before ") + version, implementation);
    }

    public void bindVersion(String version, String implementation) {
        bindMatching(version::equals, "version " + version, implementation);
    }

    private void bindMatching(Predicate<String> matches, String selector, String implementation) {
        boolean found = false;
        for (Nodes.Registration registration : nodes.registrations()) {
            NodeTarget target = registration.target();
            if (matches.test(target.minecraft())) {
                bind(target.minecraft(), target.loader(), implementation);
                found = true;
            }
        }
        if (!found) {
            throw new GradleException("No registered nodes for " + selector);
        }
    }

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
