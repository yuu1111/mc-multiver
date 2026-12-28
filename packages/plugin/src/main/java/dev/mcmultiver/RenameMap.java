package dev.mcmultiver;

import dev.mcmultiver.Renames.Key;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RenameMap {
    private static final Pattern OBJECT = Pattern.compile("L([^;]+);");
    private final List<Map<Key, String>> layers;

    RenameMap(List<String> rows) {
        layers = Renames.layers(rows);
    }

    private static String type(Map<Key, String> layer, String internal) {
        var name = internal.replace('/', '.');
        return layer.getOrDefault(new Key("type", name, "-", "-"), name).replace('.', '/');
    }

    private static String descriptor(Map<Key, String> layer, String desc) {
        return OBJECT.matcher(desc).replaceAll(m -> Matcher.quoteReplacement("L" + type(layer, m.group(1)) + ";"));
    }

    String type(String internal) {
        for (var layer : layers) internal = type(layer, internal);
        return internal;
    }

    String descriptor(String desc) {
        for (var layer : layers) desc = descriptor(layer, desc);
        return desc;
    }

    String member(String owner, String name, String desc) {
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
