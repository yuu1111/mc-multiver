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

    public RenameMap(List<String> rows) {
        layers = layers(rows);
    }

    public static List<Map<Key, String>> layers(List<String> rows) {
        Map<String, Map<Key, String>> byVersion = new LinkedHashMap<>();
        for (String row : rows) {
            String[] columns = row.split("	");
            String version = columns[0];
            Key key = new Key(columns[1], columns[2], columns[3], columns[4]);
            byVersion.computeIfAbsent(version, ignored -> new HashMap<>()).put(key, columns[5]);
        }
        return List.copyOf(byVersion.values());
    }

    public String type(String internalName) {
        for (Map<Key, String> layer : layers) {
            internalName = type(layer, internalName);
        }
        return internalName;
    }

    private static String type(Map<Key, String> layer, String internalName) {
        String binaryName = internalName.replace('/', '.');
        Key key = new Key("type", binaryName, "-", "-");
        return layer.getOrDefault(key, binaryName).replace('.', '/');
    }

    public String descriptor(String descriptor) {
        for (Map<Key, String> layer : layers) {
            descriptor = descriptor(layer, descriptor);
        }
        return descriptor;
    }

    private static String descriptor(Map<Key, String> layer, String descriptor) {
        return OBJECT.matcher(descriptor).replaceAll(match ->
                Matcher.quoteReplacement("L" + type(layer, match.group(1)) + ";"));
    }

    public String member(String owner, String name, String descriptor) {
        for (Map<Key, String> layer : layers) {
            if (descriptor == null) {
                name = fieldWithoutDescriptor(layer, owner, name);
            } else {
                String kind = descriptor.startsWith("(") ? "method" : "field";
                Key key = new Key(kind, owner.replace('/', '.'), name, descriptor);
                name = layer.getOrDefault(key, name);
                descriptor = descriptor(layer, descriptor);
            }
            owner = type(layer, owner);
        }
        return name;
    }

    private static String fieldWithoutDescriptor(Map<Key, String> layer, String owner, String name) {
        String binaryName = owner.replace('/', '.');
        String match = null;
        for (Map.Entry<Key, String> entry : layer.entrySet()) {
            Key key = entry.getKey();
            if (!key.kind().equals("field") || !key.owner().equals(binaryName) || !key.name().equals(name)) {
                continue;
            }
            if (match != null) {
                throw new IllegalArgumentException("Ambiguous field: " + owner + "." + name);
            }
            match = entry.getValue();
        }
        return match == null ? name : match;
    }
}
