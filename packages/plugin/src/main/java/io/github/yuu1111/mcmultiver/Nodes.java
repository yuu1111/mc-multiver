package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.gradle.api.Action;
import org.gradle.api.GradleException;

public final class Nodes {
    private final Map<String, NodeTarget> targets = new LinkedHashMap<>();
    private final Map<String, NodeTarget> projectOwners = new LinkedHashMap<>();
    private final Map<String, Compat> apis = new LinkedHashMap<>();
    private String active;
    private String modId;

    public String getModId() {
        return modId;
    }

    public void setModId(String id) {
        if (!id.matches("[a-z][a-z0-9_]{1,63}")) {
            throw new GradleException("Invalid modId: " + id);
        }
        modId = id;
    }

    public String getActive() {
        return active;
    }

    public void setActive(String id) {
        active = id;
    }

    public void node(String minecraft, Loader loader) {
        register(NodeTarget.forVersion(minecraft, loader));
    }

    public void node(String minecraft, Loader loader, String dependency, String... projects) {
        if (projects.length == 0 || dependency.isBlank()) {
            throw new GradleException("Specify a loader dependency and at least one project");
        }
        validateProjects(projects);

        NodeTarget target = NodeTarget.forVersion(minecraft, loader).withDependency(dependency);
        register(target);
        for (String path : projects) {
            projectOwners.put(path, target);
        }
    }

    public void compat(String api, Closure<?> configure) {
        compat(api, GroovyAction.from(configure));
    }

    public void compat(String api, Action<Compat> configure) {
        Compat binding = new Compat();
        if (apis.putIfAbsent(JavaTypes.qualifiedName(api), binding) != null) {
            throw new GradleException("Duplicate compatibility API: " + api);
        }
        configure.execute(binding);
    }

    Set<String> ids() {
        return Collections.unmodifiableSet(targets.keySet());
    }

    NodeTarget target(String id) {
        return targets.get(id);
    }

    Map<String, NodeTarget> projectOwners() {
        return Collections.unmodifiableMap(projectOwners);
    }

    String select(String override) {
        if (targets.isEmpty()) {
            throw new GradleException("Declare at least one node");
        }
        String id = override != null ? override : active;
        if (id == null) {
            return targets.keySet().iterator().next();
        }
        if (!targets.containsKey(id)) {
            throw new GradleException("Unknown node: " + id + "; choose " + targets.keySet());
        }
        return id;
    }

    NodeTarget reference(NodeTarget target) {
        NodeTarget latest = targets.values().stream()
                .max(Comparator.comparing(node -> ReleaseVersion.parse(node.minecraft())))
                .orElseThrow();
        String sameLoaderId = NodeTarget.id(latest.minecraft(), target.loader());
        return targets.getOrDefault(sameLoaderId, latest);
    }

    String sourceProject(NodeTarget target) {
        for (Map.Entry<String, NodeTarget> entry : projectOwners.entrySet()) {
            if (target.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return ":" + target.id();
    }

    Map<String, String> bindings(String nodeId) {
        Map<String, String> result = new LinkedHashMap<>();
        apis.forEach((api, binding) -> result.put(api, binding.select(api, nodeId)));
        return result;
    }

    private void validateProjects(String[] projects) {
        Set<String> seen = new HashSet<>();
        for (String path : projects) {
            if (!path.matches(":[^:]+(:[^:]+)*") || projectOwners.containsKey(path) || !seen.add(path)) {
                throw new GradleException("Invalid or duplicate node project: " + path);
            }
        }
    }

    private void register(NodeTarget target) {
        if (targets.putIfAbsent(target.id(), target) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
    }
}
