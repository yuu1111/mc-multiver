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
    private final Map<String, String> groups = new LinkedHashMap<>();
    private final Map<String, String> subgroups = new LinkedHashMap<>();
    private final Set<String> referenceGroups = new HashSet<>();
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

    public void versionGroup(String name, List<String> versions) {
        registerGroup(name, versions, groups);
    }

    public void versionSubgroup(String name, String parent, List<String> versions) {
        if (!groups.containsValue(parent) || !versions.stream().allMatch(v -> parent.equals(groups.get(v)))) {
            throw new GradleException("Subgroup " + name + " must belong to version group " + parent);
        }
        registerGroup(name, versions, subgroups);
    }

    private void registerGroup(String name, List<String> versions, Map<String, String> memberships) {
        validateName(name);
        if (versions.isEmpty() || groups.containsValue(name) || subgroups.containsValue(name)) {
            throw new GradleException("Empty or duplicate version group: " + name);
        }
        Set<String> seen = new HashSet<>();
        for (String version : versions) {
            ReleaseVersion.parse(version);
            if (!seen.add(version) || memberships.containsKey(version)) {
                throw new GradleException("Duplicate version group membership: " + version + " in " + name);
            }
        }
        versions.forEach(version -> memberships.put(version, name));
    }

    public void referenceGroup(String name) {
        if (!groups.containsValue(name)) {
            throw new GradleException("Unknown version group: " + name);
        }
        referenceGroups.add(name);
    }

    List<String> overlayGroupsFor(String minecraft) {
        String group = versionGroupFor(minecraft);
        if (group == null) {
            return List.of();
        }
        String subgroup = subgroups.get(minecraft);
        return subgroup == null ? List.of(group) : List.of(subgroup, group);
    }

    private String versionGroupFor(String minecraft) {
        return groups.get(minecraft);
    }

    private static void validateName(String name) {
        if (!name.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]*")) {
            throw new GradleException("Invalid overlay name: " + name);
        }
    }

    public void node(String minecraft, Loader loader) {
        register(NodeTarget.forVersion(minecraft, loader), List.of(), Map.of());
    }

    public void node(String minecraft, Loader loader, List<String> projects) {
        registerExisting(NodeTarget.forVersion(minecraft, loader), projects, Map.of());
    }

    public void node(String minecraft, Loader loader, String dependency, String... projects) {
        registerExisting(customTarget(minecraft, loader, dependency), List.of(projects), Map.of());
    }

    public void node(String minecraft, Loader loader, Map<String, List<String>> roles) {
        registerRoles(NodeTarget.forVersion(minecraft, loader), roles);
    }

    public void node(String minecraft, Loader loader, String dependency, Map<String, List<String>> roles) {
        registerRoles(customTarget(minecraft, loader, dependency), roles);
    }

    private static NodeTarget customTarget(String minecraft, Loader loader, String dependency) {
        if (dependency.isBlank()) {
            throw new GradleException("Specify a loader dependency and at least one project");
        }
        return NodeTarget.forVersion(minecraft, loader).withDependency(dependency);
    }

    private void registerRoles(NodeTarget target, Map<String, List<String>> roles) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        roles.forEach((path, names) -> {
            names.forEach(Nodes::validateName);
            if (names.isEmpty() || names.size() != new HashSet<>(names).size()) {
                throw new GradleException("Empty or duplicate roles for " + path + ": " + names);
            }
            copy.put(path, List.copyOf(names));
        });
        registerExisting(target, List.copyOf(copy.keySet()), Map.copyOf(copy));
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
        String group = versionGroupFor(target.minecraft());
        return referenceGroups.contains(group) ? latest(target, group) : latest(target, null);
    }

    Registration latest(NodeTarget target, String group) {
        Registration latest = registrations.values().stream()
                .filter(node -> group == null || group.equals(versionGroupFor(node.target().minecraft())))
                .max(Comparator.comparing(node -> ReleaseVersion.parse(node.target().minecraft())))
                .orElseThrow();
        String version = latest.target().minecraft();
        Registration fallback = target.loader() == Loader.FORGE
                ? registrations.getOrDefault(NodeTarget.id(version, Loader.NEOFORGE), latest) : latest;
        return registrations.getOrDefault(NodeTarget.id(version, target.loader()), fallback);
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

    private void registerExisting(NodeTarget target, List<String> paths, Map<String, List<String>> roles) {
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
        register(target, projects, roles);
    }

    private void register(NodeTarget target, List<String> projects, Map<String, List<String>> roles) {
        Registration node = new Registration(target, projects, roles);
        if (registrations.putIfAbsent(target.id(), node) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
        assignedProjects.addAll(projects);
    }

    record Registration(NodeTarget target, List<String> projects, Map<String, List<String>> roles) {
        String referenceProject(List<String> requested) {
            for (String path : projects) {
                if (requested.equals(roles.get(path))) {
                    return path;
                }
            }
            return sourceProject();
        }

        String sourceProject() {
            return projects.isEmpty() ? ":" + target.id() : projects.getFirst();
        }
    }
}
