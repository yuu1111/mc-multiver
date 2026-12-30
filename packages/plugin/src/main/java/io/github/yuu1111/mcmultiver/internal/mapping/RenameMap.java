package io.github.yuu1111.mcmultiver.internal.mapping;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RenameMap {
    private static final Pattern OBJECT_TYPE = Pattern.compile("L([^;]+);");
    private final List<Layer> layers;
    private final boolean snapshot;

    public record Key(String kind, String owner, String name, String descriptor) {
        private boolean matchesField(String binaryOwner, String fieldName) {
            return kind.equals("field") && owner.equals(binaryOwner) && name.equals(fieldName);
        }
    }

    public RenameMap(List<String> rows) {
        layers = layers(rows).stream().map(Layer::new).toList();
        snapshot = !rows.isEmpty() && rows.getFirst().startsWith("snapshot\t");
    }

    boolean snapshot() {
        return snapshot;
    }

    public static List<Map<Key, String>> layers(List<String> rows) {
        Map<String, Map<Key, String>> byVersion = new LinkedHashMap<>();
        for (String row : rows) {
            RenameRow rule = RenameRow.parse(row);
            byVersion.computeIfAbsent(rule.version(), ignored -> new HashMap<>())
                    .put(rule.key(), rule.previousName());
        }
        return List.copyOf(byVersion.values());
    }

    public List<String> fieldDescriptors(String binaryOwner, String name) {
        return layers.stream()
                .flatMap(layer -> layer.entries().keySet().stream())
                .filter(key -> key.matchesField(binaryOwner, name))
                .map(Key::descriptor)
                .toList();
    }

    public String type(String internalName) {
        for (Layer layer : layers) {
            internalName = layer.type(internalName);
        }
        return internalName;
    }

    public String descriptor(String descriptor) {
        for (Layer layer : layers) {
            descriptor = layer.descriptor(descriptor);
        }
        return descriptor;
    }

    public String member(String owner, String name, String descriptor) {
        for (Layer layer : layers) {
            name = layer.member(owner, name, descriptor);
            owner = layer.type(owner);
            if (descriptor != null) {
                descriptor = layer.descriptor(descriptor);
            }
        }
        return name;
    }

    private record Layer(Map<Key, String> entries) {
        String type(String internalName) {
            String binaryName = internalName.replace('/', '.');
            Key key = new Key("type", binaryName, "-", "-");
            return entries.getOrDefault(key, binaryName).replace('.', '/');
        }

        String descriptor(String descriptor) {
            return OBJECT_TYPE.matcher(descriptor).replaceAll(match ->
                    Matcher.quoteReplacement("L" + type(match.group(1)) + ";"));
        }

        String member(String owner, String name, String descriptor) {
            if (descriptor == null) {
                return fieldWithoutDescriptor(owner, name);
            }
            String kind = descriptor.startsWith("(") ? "method" : "field";
            Key key = new Key(kind, owner.replace('/', '.'), name, descriptor);
            return entries.getOrDefault(key, name);
        }

        private String fieldWithoutDescriptor(String owner, String name) {
            String binaryName = owner.replace('/', '.');
            String match = null;
            for (Map.Entry<Key, String> entry : entries.entrySet()) {
                Key key = entry.getKey();
                if (!key.matchesField(binaryName, name)) {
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
}
