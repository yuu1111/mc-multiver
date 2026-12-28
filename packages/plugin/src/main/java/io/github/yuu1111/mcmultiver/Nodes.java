package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.LinkedHashMap;
import java.util.Map;

import org.gradle.api.Action;
import org.gradle.api.GradleException;

public final class Nodes {
    final Map<String, NodeTarget> targets = new LinkedHashMap<>();
    final Map<String, NodeTarget> owners = new LinkedHashMap<>();
    private final Map<String, Compat> apis = new LinkedHashMap<>();
    private String active;
    private String modId;

    public void compat(String api, groovy.lang.Closure<?> configure) {
        compat(api, binding -> {
            var closure = (groovy.lang.Closure<?>) configure.rehydrate(binding, configure.getOwner(), configure.getThisObject());
            closure.setResolveStrategy(groovy.lang.Closure.DELEGATE_FIRST);
            if (closure.getMaximumNumberOfParameters() == 0) closure.call();
            else closure.call(binding);
        });
    }

    public void compat(String api, Action<Compat> configure) {
        var binding = new Compat();
        if (apis.putIfAbsent(JavaTypes.qualifiedName(api), binding) != null)
            throw new GradleException("Duplicate compatibility API: " + api);
        configure.execute(binding);
    }

    Map<String, String> bindings(String id) {
        var result = new LinkedHashMap<String, String>();
        apis.forEach((api, binding) -> result.put(api, binding.select(api, id)));
        return result;
    }

    public String getModId() {
        return modId;
    }

    public void setModId(String id) {
        if (!id.matches("[a-z][a-z0-9_]{1,63}")) throw new GradleException("Invalid modId: " + id);
        modId = id;
    }

    public String getActive() {
        return active;
    }

    public void setActive(String id) {
        active = id;
    }

    public void node(String minecraft, Loader loader) {
        boolean fabric = loader == Loader.FABRIC;
        NodeTarget target = switch (minecraft) {
            case "1.21.1" -> new NodeTarget(minecraft, loader, 21, fabric ? "0.116.19+1.21.1" : "21.1.269", "data");
            case "26.4.1" ->
                    new NodeTarget(minecraft, loader, 25, fabric ? "0.170.1+26.4.1" : "26.4.1.7-beta", "clientData");
            default -> throw new GradleException("No toolchain profile for " + minecraft + " / " + loader);
        };
        if (targets.putIfAbsent(target.id(), target) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
    }

    public void node(String minecraft, Loader loader, String dependency, String... projects) {
        if (projects.length == 0 || dependency.isBlank())
            throw new GradleException("Specify a loader dependency and at least one project");
        var seen = new java.util.HashSet<String>();
        for (String path : projects) {
            if (!path.matches(":[^:]+(:[^:]+)*") || owners.containsKey(path) || !seen.add(path))
                throw new GradleException("Invalid or duplicate node project: " + path);
        }
        node(minecraft, loader);
        var profile = targets.get(NodeTarget.id(minecraft, loader));
        var target = new NodeTarget(minecraft, loader, profile.javaVersion(), dependency, profile.dataType());
        targets.put(target.id(), target);
        for (String path : projects) owners.put(path, target);
    }

    String sourceProject(NodeTarget target) {
        for (var entry : owners.entrySet()) {
            if (target.equals(entry.getValue())) return entry.getKey();
        }
        return ":" + target.id();
    }

    NodeTarget reference(NodeTarget target) {
        var latest = targets.values().stream().max(java.util.Comparator.comparing(
                n -> Renames.Version.parse(n.minecraft()))).orElseThrow();
        return targets.getOrDefault(NodeTarget.id(latest.minecraft(), target.loader()), latest);
    }

    String select(String override) {
        if (targets.isEmpty()) throw new GradleException("Declare at least one node");
        String id = override != null ? override : active != null ? active : targets.keySet().iterator().next();
        if (!targets.containsKey(id)) throw new GradleException("Unknown node: " + id + "; choose " + targets.keySet());
        return id;
    }
}
