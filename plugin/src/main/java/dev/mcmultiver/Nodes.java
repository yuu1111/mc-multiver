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
        if (loader == Loader.FABRIC) {
            throw new GradleException("Fabric requires the Loom adapter, which is not available yet");
        }
        Target target = switch (minecraft) {
            case "1.21.1" -> new Target(minecraft, loader, 21, "21.1.269", "data");
            case "26.4.1" -> new Target(minecraft, loader, 25, "26.4.1.7-beta", "clientData");
            default -> throw new GradleException("No toolchain profile for " + minecraft + " / " + loader);
        };
        if (targets.putIfAbsent(target.id(), target) != null) {
            throw new GradleException("Duplicate node: " + target.id());
        }
    }

    String select(String override) {
        if (targets.isEmpty()) throw new GradleException("Declare at least one node");
        String id = override != null ? override : active != null ? active : targets.keySet().iterator().next();
        if (!targets.containsKey(id)) throw new GradleException("Unknown node: " + id + "; choose " + targets.keySet());
        return id;
    }
}
