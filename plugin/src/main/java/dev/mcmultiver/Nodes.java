package dev.mcmultiver;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.gradle.api.GradleException;

public final class Nodes {
    record Target(String minecraft, Loader loader, int javaVersion, String dependency) {
        String id() { return minecraft + "-" + loader.name().toLowerCase(Locale.ROOT); }
    }

    final Map<String, Target> targets = new LinkedHashMap<>();
    private String active;

    public String getActive() { return active; }
    public void setActive(String id) { active = id; }

    public void node(String minecraft, Loader loader) {
        if (loader == Loader.FABRIC) {
            throw new GradleException("Fabric requires the Loom adapter, which is not available yet");
        }
        Target target = switch (minecraft) {
            case "1.21.1" -> new Target(minecraft, loader, 21, "21.1.269");
            case "26.4.1" -> new Target(minecraft, loader, 25, "26.4.1.7-beta");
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
