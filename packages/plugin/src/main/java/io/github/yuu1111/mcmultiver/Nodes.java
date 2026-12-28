package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import org.gradle.api.Action;
import org.gradle.api.GradleException;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Nodes {
    final Map<String, NodeTarget> targets = new LinkedHashMap<>();
    final Map<String, NodeTarget> owners = new LinkedHashMap<>();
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
        register(profile(minecraft, loader));
    }

    public void node(String minecraft, Loader loader, String dependency, String... projects) {
        if (projects.length == 0 || dependency.isBlank()) {
            throw new GradleException("Specify a loader dependency and at least one project");
        }
        validateProjects(projects);

        NodeTarget profile = profile(minecraft, loader);
        NodeTarget target = new NodeTarget(minecraft, loader, profile.javaVersion(), dependency, profile.dataType());
        register(target);
        for (String path : projects) {
            owners.put(path, target);
        }
    }

    private static NodeTarget profile(String minecraft, Loader loader) {
        boolean fabric = loader == Loader.FABRIC;
        return switch (minecraft) {
            case "1.21.1" -> new NodeTarget(minecraft, loader, 21,
                    fabric ? "0.116.19+1.21.1" : "21.1.269", "data");
            case "26.4.1" -> new NodeTarget(minecraft, loader, 25,
                    fabric ? "0.170.1+26.4.1" : "26.4.1.7-beta", "clientData");
            default -> throw new GradleException("No toolchain profile for " + minecraft + " / " + loader);
        };
    }

    private void validateProjects(String[] projects) {
        Set<String> seen = new HashSet<>();
        for (String path : projects) {
            if (!path.matches(":[^:]+(:[^:]+)*") || owners.containsKey(path) || !seen.add(path)) {
                throw new GradleException("Invalid or duplicate node project: " + path);
            }
        }
    }

    private void register(NodeTarget target) {
        if (targets.putIfAbsent(target.id(), target) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
    }

    String sourceProject(NodeTarget target) {
        for (Map.Entry<String, NodeTarget> entry : owners.entrySet()) {
            if (target.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return ":" + target.id();
    }

    NodeTarget reference(NodeTarget target) {
        NodeTarget latest = targets.values().stream()
                .max(Comparator.comparing(node -> Renames.Version.parse(node.minecraft())))
                .orElseThrow();
        String sameLoader = NodeTarget.id(latest.minecraft(), target.loader());
        return targets.getOrDefault(sameLoader, latest);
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

    Map<String, String> bindings(String id) {
        Map<String, String> result = new LinkedHashMap<>();
        apis.forEach((api, binding) -> result.put(api, binding.select(api, id)));
        return result;
    }
}
