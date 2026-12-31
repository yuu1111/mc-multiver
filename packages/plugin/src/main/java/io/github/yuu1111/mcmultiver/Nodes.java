package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import io.github.yuu1111.mcmultiver.internal.model.MinecraftProfile;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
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
    private final Map<String, Path> roleSources = new LinkedHashMap<>();
    private final Map<String, Compat> apis = new LinkedHashMap<>();
    private String active;
    private String modId;
    private String sourcePackage = "";

    public void sourcePackage(String name) {
        if (!sourcePackage.isEmpty() || !javax.lang.model.SourceVersion.isName(name)) {
            throw new GradleException("Expected a single source package: " + name);
        }
        sourcePackage = name;
    }

    SourceLayout.Layout layout() {
        Set<String> names = new HashSet<>();
        selections.values().forEach(names::addAll);
        roleSelections.values().forEach(byNode -> byNode.values().forEach(names::addAll));
        return SourceLayout.Layout.of(sourcePackage, names);
    }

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

    private String baseVersion;

    public String getBaseVersion() {
        return baseVersion;
    }

    public void setBaseVersion(String version) {
        if (baseVersion != null) {
            throw new GradleException("Declare baseVersion only once");
        }
        ReleaseVersion.parse(version);
        baseVersion = version;
    }

    private List<String> versions() {
        return registrations.values().stream().map(node -> node.target().minecraft()).distinct()
                .sorted(Comparator.comparing(ReleaseVersion::parse)).toList();
    }

    private final Map<String, List<String>> selections = new LinkedHashMap<>();

    private final Map<String, Map<String, List<String>>> roleSelections = new LinkedHashMap<>();

    public void roleModules(String role, String version, Loader loader, List<String> names) {
        if (!hasRole(role)) {
            throw new GradleException("Unknown source role: " + role);
        }
        select(roleSelections.computeIfAbsent(role, ignored -> new LinkedHashMap<>()), version, loader, names);
    }

    List<String> modules(NodeTarget target, String role) {
        return roleSelections.getOrDefault(role, Map.of()).getOrDefault(target.id(), modules(target));
    }

    public void modules(String version, Loader loader, List<String> names) {
        select(selections, version, loader, names);
    }

    private static void select(Map<String, List<String>> selection, String version, Loader loader, List<String> names) {
        String id = NodeTarget.id(version, loader);
        if (names.isEmpty() || new HashSet<>(names).size() != names.size()
                || selection.putIfAbsent(id, List.copyOf(names)) != null) {
            throw new GradleException("Expected one ordered list of distinct modules: " + id);
        }
    }

    List<String> modules(NodeTarget target) {
        return selections.getOrDefault(target.id(), List.of("v" + target.minecraft().replace('.', '_')));
    }

    private static void validateName(String name) {
        if (name == null || name.matches("(?i)mc[0-9]+to[0-9]+") || !name.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]*")) {
            throw new GradleException("Invalid overlay name: " + name);
        }
    }

    public void roleSource(String role, String path) {
        validateName(role);
        if (path == null || path.isBlank() || path.contains(":")) {
            throw new GradleException("Expected a root-relative source path for " + role + ": " + path);
        }
        Path source;
        try {
            source = Path.of(path.replace('\\', '/')).normalize();
        } catch (InvalidPathException ex) {
            throw new GradleException("Invalid source path for " + role + ": " + path, ex);
        }
        if (!source.endsWith("src") || source.getRoot() != null || source.startsWith("..")) {
            throw new GradleException("Expected a root-relative source path for " + role + ": " + path);
        }
        if (roleSources.putIfAbsent(role, source) != null) {
            throw new GradleException("Duplicate role source: " + role);
        }
    }

    void validateRoleSources(Path root) throws IOException {
        List<String> versions = versions();
        if (baseVersion == null || !versions.contains(baseVersion)) {
            throw new GradleException("Declare baseVersion matching a registered node: " + baseVersion);
        }
        Set<Path> trees = new HashSet<>();
        for (Registration node : registrations.values()) {
            if (node.roles().isEmpty()) {
                trees.add(Path.of("src"));
            }
            node.roles().values().forEach(roles -> trees.addAll(sourceRoots(roles)));
        }
        if (!registrations.keySet().containsAll(selections.keySet())) {
            throw new GradleException("Module selection for unknown node: " + selections.keySet());
        }
        Set<String> names = new HashSet<>();
        Set<String> implementations = new HashSet<>();
        for (Registration node : registrations.values()) {
            List<String> selected = modules(node.target());
            for (String name : selected) {
                if (!versions.contains(SourceLayout.version(name))) {
                    throw new GradleException("Unregistered module version: " + name);
                }
                names.add(name);
            }
            bindings(node.target().id()).forEach((api, type) -> {
                if (!selected.contains(SourceLayout.implementation(api, type))) {
                    throw new GradleException("Implementation outside selected modules: " + type);
                }
                implementations.add(type);
            });
        }
        for (Map<String, List<String>> byNode : roleSelections.values()) {
            for (Map.Entry<String, List<String>> entry : byNode.entrySet()) {
                if (!registrations.containsKey(entry.getKey())) {
                    throw new GradleException("Unknown node: " + entry.getKey());
                }
                for (String name : entry.getValue()) {
                    if (!versions.contains(SourceLayout.version(name))) {
                        throw new GradleException("Unregistered module version: " + name);
                    }
                    names.add(name);
                }
            }
        }
        for (Path tree : trees) {
            SourceLayout.validate(root.resolve(tree), names, implementations, layout());
        }
        for (Map.Entry<String, Path> entry : roleSources.entrySet()) {
            String role = entry.getKey();
            if (registrations.values().stream().flatMap(node -> node.roles().values().stream())
                    .noneMatch(assigned -> assigned.contains(role))) {
                throw new GradleException("Unassigned source role: " + role);
            }
            Path source = root.resolve(entry.getValue());
            if (!Files.isDirectory(source) || !source.toRealPath().startsWith(root.toRealPath())) {
                throw new GradleException("Expected a source directory inside the project for " + role + ": " + source);
            }
        }
    }

    boolean hasRole(String role) {
        return roleSources.containsKey(role);
    }

    List<Path> sourceRoots(List<String> roles) {
        return roles.isEmpty() ? List.of(Path.of("src"))
                : roles.stream().map(role -> roleSources.getOrDefault(role, Path.of(role, "src"))).toList();
    }

    public Loader forgeLoader(String version) {
        return MinecraftProfile.forgeLoader(version);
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
        Compat binding = new Compat(this);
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
        return reference(target, baseVersion);
    }

    Registration reference(NodeTarget target, String version) {
        Registration fallback = registrations.values().stream()
                .filter(node -> node.target().minecraft().equals(version)).findFirst()
                .orElseThrow(() -> new GradleException("No node for reference version: " + version));
        if (target.loader() == Loader.FORGE) {
            fallback = registrations.getOrDefault(NodeTarget.id(version, Loader.NEOFORGE), fallback);
        }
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
