package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.lang.model.SourceVersion;

record AccessTarget(String kind, String owner, String name, String descriptor) {
    static AccessTarget fromWidener(String[] parts, String version) {
        require(parts.length == 3 || parts.length == 5, "Expected class or member with descriptor");
        boolean transitive = parts[0].startsWith("transitive-");
        require(!transitive || version.equals("v2"), "Transitive rules require v2");
        String access = transitive ? parts[0].substring("transitive-".length()) : parts[0];
        String kind = parts[1];
        require(kind.matches("class|method|field") && (kind.equals("class") == (parts.length == 3)),
                "Invalid access widener target");
        boolean validAction = switch (access) {
            case "accessible" -> true;
            case "mutable" -> kind.equals("field");
            case "extendable" -> !kind.equals("field");
            default -> false;
        };
        require(validAction, "Invalid widening action");
        require(!parts[2].contains(".") && SourceVersion.isName(parts[2].replace('/', '.')), "Invalid AW owner");
        if (kind.equals("class")) {
            return new AccessTarget(kind, parts[2], "", null);
        }
        require(!access.equals("extendable") || !parts[3].equals("<init>"), "Cannot extend constructor");
        return member(kind, parts[2], parts[3], parts[4]);
    }

    static AccessTarget fromTransformer(String[] parts, String hint, boolean outputWidener, List<String> rows) {
        require(parts.length == 2 || parts.length == 3, "Expected AT owner and optional member");
        require(parts[0].matches("(public|protected|default|private)([+-]f)?"), "Invalid AT access");
        require(SourceVersion.isName(parts[1]), "Invalid AT owner");
        String owner = parts[1].replace('.', '/');
        if (parts.length == 2) {
            return new AccessTarget("class", owner, "", null);
        }
        String token = parts[2];
        int paren = token.indexOf('(');
        if (token.equals("*") || token.equals("*()")) {
            require(!outputWidener, "AW cannot express wildcards");
            return new AccessTarget(paren < 0 ? "field" : "method", owner, "*", paren < 0 ? null : "()");
        }
        if (paren >= 0) {
            return member("method", owner, token.substring(0, paren), token.substring(paren));
        }
        if (outputWidener && hint == null) {
            hint = fieldDescriptor(rows, parts[1], token);
        }
        return member("field", owner, token, hint);
    }

    private static String fieldDescriptor(List<String> rows, String owner, String name) {
        List<String> matches = new ArrayList<>();
        for (Map<RenameMap.Key, String> layer : RenameMap.layers(rows)) {
            for (RenameMap.Key key : layer.keySet()) {
                if (key.kind().equals("field") && key.owner().equals(owner) && key.name().equals(name)) {
                    matches.add(key.descriptor());
                }
            }
        }
        require(matches.size() == 1, "Need unique field mapping or # descriptor=<JVM descriptor>");
        return matches.getFirst();
    }

    private static AccessTarget member(String kind, String owner, String name, String descriptor) {
        boolean constructor = name.equals("<init>") && kind.equals("method");
        require(constructor || SourceVersion.isIdentifier(name), "Invalid member name");
        if (kind.equals("method")) {
            MethodTypeDesc.ofDescriptor(descriptor);
            require(!constructor || descriptor.endsWith(")V"), "Invalid constructor descriptor");
        } else if (descriptor != null) {
            require(!descriptor.equals("V"), "Invalid field descriptor");
            ClassDesc.ofDescriptor(descriptor);
        }
        return new AccessTarget(kind, owner, name, descriptor);
    }

    AccessTarget mapped(RenameMap map) {
        if (kind.equals("class") || name.startsWith("*")) {
            return new AccessTarget(kind, map.type(owner), name, descriptor);
        }
        return new AccessTarget(kind, map.type(owner), map.member(owner, name, descriptor),
                descriptor == null ? null : map.descriptor(descriptor));
    }

    String asWidener(String access) {
        return access + " " + kind + " " + owner + (name.isEmpty() ? "" : " " + name + " " + descriptor);
    }

    String asTransformer(String access) {
        String prefix = access + " " + owner.replace('/', '.');
        if (kind.equals("class")) {
            return prefix;
        }
        return prefix + " " + name + (kind.equals("method") ? descriptor : "");
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }
}
