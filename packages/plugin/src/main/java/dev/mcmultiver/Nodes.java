package dev.mcmultiver;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.gradle.api.Action;
import org.gradle.api.GradleException;

public final class Nodes {
    record Target(String minecraft, Loader loader, int javaVersion, String dependency, String dataType) {
        String id() { return Nodes.id(minecraft, loader); }
    }

    static String id(String minecraft, Loader loader) {
        return minecraft + "-" + loader.name().toLowerCase(Locale.ROOT);
    }

    private final Map<String, Compat> apis = new LinkedHashMap<>();

    public void compat(String api, Action<Compat> configure) {
        var binding = new Compat();
        if (apis.putIfAbsent(Compat.type(api), binding) != null)
            throw new GradleException("Duplicate compatibility API: " + api);
        configure.execute(binding);
    }

    Map<String, String> bindings(String id) {
        var result = new LinkedHashMap<String, String>();
        apis.forEach((api, binding) -> result.put(api, binding.select(api, id)));
        return result;
    }

    final Map<String, Target> targets = new LinkedHashMap<>();
    private String active;
    private String modId;

    public String getModId() { return modId; }
    public void setModId(String id) {
        if (!id.matches("[a-z][a-z0-9_]{1,63}")) throw new GradleException("Invalid modId: " + id);
        modId = id;
    }

    public String getActive() { return active; }
    public void setActive(String id) { active = id; }

    public void node(String minecraft, Loader loader) {
        boolean fabric = loader == Loader.FABRIC;
        Target target = switch (minecraft) {
            case "1.21.1" -> new Target(minecraft, loader, 21, fabric ? "0.116.19+1.21.1" : "21.1.269", "data");
            case "26.4.1" -> new Target(minecraft, loader, 25, fabric ? "0.170.1+26.4.1" : "26.4.1.7-beta", "clientData");
            default -> throw new GradleException("No toolchain profile for " + minecraft + " / " + loader);
        };
        if (targets.putIfAbsent(target.id(), target) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
    }

    final Map<String, Target> owners = new LinkedHashMap<>();

    public void projectNode(String minecraft, Loader loader, String dependency, String... projects) {
        if (projects.length == 0 || dependency.isBlank())
            throw new GradleException("A project node needs a loader dependency and at least one project");
        node(minecraft, loader);
        var profile = targets.get(id(minecraft, loader));
        var target = new Target(minecraft, loader, profile.javaVersion(), dependency, profile.dataType());
        targets.put(target.id(), target);
        for (String path : projects) {
            if (!path.matches(":[^:]+(:[^:]+)*") || owners.putIfAbsent(path, target) != null)
                throw new GradleException("Invalid or duplicate node project: " + path);
        }
    }

    String select(String override) {
        if (targets.isEmpty()) throw new GradleException("Declare at least one node");
        String id = override != null ? override : active != null ? active : targets.keySet().iterator().next();
        if (!targets.containsKey(id)) throw new GradleException("Unknown node: " + id + "; choose " + targets.keySet());
        return id;
    }
}
