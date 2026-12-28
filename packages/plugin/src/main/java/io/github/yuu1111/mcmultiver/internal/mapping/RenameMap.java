package io.github.yuu1111.mcmultiver.internal.mapping;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RenameMap {
    private static final Pattern OBJECT = Pattern.compile("L([^;]+);");
    private final List<Map<Key, String>> layers;

    public record Key(String kind, String owner, String name, String descriptor) {
    }

    public static List<Map<Key, String>> layers(List<String> rows) {
        var grouped = new LinkedHashMap<String, Map<Key, String>>();
        for (String row : rows) {
            String[] c = row.split("\t");
            grouped.computeIfAbsent(c[0], ignored -> new HashMap<>())
                    .put(new Key(c[1], c[2], c[3], c[4]), c[5]);
        }
        return List.copyOf(grouped.values());
    }

    public RenameMap(List<String> rows) {
        layers = layers(rows);
    }

    private static String type(Map<Key, String> layer, String internal) {
        var name = internal.replace('/', '.');
        return layer.getOrDefault(new Key("type", name, "-", "-"), name).replace('.', '/');
    }

    private static String descriptor(Map<Key, String> layer, String desc) {
        return OBJECT.matcher(desc).replaceAll(m -> Matcher.quoteReplacement("L" + type(layer, m.group(1)) + ";"));
    }

    public String type(String internal) {
        for (var layer : layers) internal = type(layer, internal);
        return internal;
    }

    public String descriptor(String desc) {
        for (var layer : layers) desc = descriptor(layer, desc);
        return desc;
    }

    public String member(String owner, String name, String desc) {
        for (var layer : layers) {
            String fqcn = owner.replace('/', '.');
            if (desc == null) {
                String match = null;
                for (var key : layer.keySet()) {
                    if (key.kind().equals("field") && key.owner().equals(fqcn) && key.name().equals(name)) {
                        if (match != null) throw new IllegalArgumentException("Ambiguous field: " + owner + "." + name);
                        match = layer.get(key);
                    }
                }
                if (match != null) name = match;
            } else {
                String kind = desc.startsWith("(") ? "method" : "field";
                name = layer.getOrDefault(new Key(kind, fqcn, name, desc), name);
                desc = descriptor(layer, desc);
            }
            owner = type(layer, owner);
        }
        return name;
    }
}
