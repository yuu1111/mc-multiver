package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.gradle.api.Action;
import org.gradle.api.GradleException;

public final class Nodes {
    private final Map<String, Registration> registrations = new LinkedHashMap<>();
    private final Set<String> assignedProjects = new HashSet<>();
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
        register(NodeTarget.forVersion(minecraft, loader), List.of());
    }

    public void node(String minecraft, Loader loader, List<String> projects) {
        registerExisting(NodeTarget.forVersion(minecraft, loader), projects);
    }

    public void node(String minecraft, Loader loader, String dependency, String... projects) {
        if (dependency.isBlank()) {
            throw new GradleException("Specify a loader dependency and at least one project");
        }
        registerExisting(NodeTarget.forVersion(minecraft, loader).withDependency(dependency), List.of(projects));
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

    Collection<Registration> registrations() {
        return Collections.unmodifiableCollection(registrations.values());
    }

    Registration registration(String id) {
        return registrations.get(id);
    }

    String select(String override) {
        if (registrations.isEmpty()) {
            throw new GradleException("Declare at least one node");
        }
        String id = override != null ? override : active;
        if (id == null) {
            return registrations.keySet().iterator().next();
        }
        if (!registrations.containsKey(id)) {
            throw new GradleException("Unknown node: " + id + "; choose " + registrations.keySet());
        }
        return id;
    }

    Registration reference(NodeTarget target) {
        Registration latest = registrations.values().stream()
                .max(Comparator.comparing(node -> ReleaseVersion.parse(node.target().minecraft())))
                .orElseThrow();
        String sameLoaderId = NodeTarget.id(latest.target().minecraft(), target.loader());
        return registrations.getOrDefault(sameLoaderId, latest);
    }

    Map<String, String> bindings(String nodeId) {
        Map<String, String> result = new LinkedHashMap<>();
        apis.forEach((api, binding) -> result.put(api, binding.select(api, nodeId)));
        return result;
    }

    Set<String> foreignImplementations(NodeTarget target) {
        Set<String> foreign = new TreeSet<>();
        Set<String> local = new HashSet<>();
        for (String id : registrations.keySet()) {
            Set<String> implementations = id.equals(target.id()) ? local : foreign;
            implementations.addAll(bindings(id).values());
        }
        foreign.removeAll(local);
        return foreign;
    }

    private void registerExisting(NodeTarget target, List<String> paths) {
        List<String> projects = List.copyOf(paths);
        if (projects.isEmpty()) {
            throw new GradleException("Specify at least one existing project");
        }
        Set<String> seen = new HashSet<>();
        for (String path : projects) {
            if (!path.matches(":[^:]+(:[^:]+)*") || assignedProjects.contains(path) || !seen.add(path)) {
                throw new GradleException("Invalid or duplicate node project: " + path);
            }
        }
        register(target, projects);
    }

    private void register(NodeTarget target, List<String> projects) {
        Registration node = new Registration(target, projects);
        if (registrations.putIfAbsent(target.id(), node) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
        assignedProjects.addAll(projects);
    }

    record Registration(NodeTarget target, List<String> projects) {
        String sourceProject() {
            return projects.isEmpty() ? ":" + target.id() : projects.getFirst();
        }
    }
}
