package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.*;
import javax.lang.model.SourceVersion;

final class AccessRules {
    static String convert(String text, boolean inputAw, boolean outputAw, List<String> rows) {
        var map = new RenameMap(rows);
        var output = new ArrayList<String>();
        if (!inputAw && outputAw) output.add("accessWidener v2 named");
        var combined = new LinkedHashMap<Target, Set<String>>();
        var firstLines = new HashMap<Target, Integer>();
        var fields = new HashMap<String, String>();
        String version = null;
        int number = 0;
        for (String line : text.lines().toList()) {
            number++;
            int hash = line.indexOf('#');
            String code = (hash < 0 ? line : line.substring(0, hash)).strip();
            String comment = hash < 0 ? "" : line.substring(hash);
            if (code.isEmpty()) {
                output.add(line);
                continue;
            }
            String[] parts = code.split("\\s+");
            try {
                if (inputAw && version == null) {
                    require(code.matches("accessWidener\\s+v[12]\\s+named"), "Expected accessWidener v1/v2 named");
                    version = parts[1];
                    if (outputAw) output.add(line);
                    else if (!comment.isEmpty()) output.add(comment);
                    continue;
                }
                String access = parts[0];
                if (inputAw) {
                    Target target = awTarget(parts, version).mapped(map);
                    if (outputAw) {
                        output.add(target.aw(access) + suffix(comment));
                    } else {
                        require(!access.startsWith("transitive-"), "AT cannot express transitive widening");
                        if (!comment.isEmpty()) output.add(comment);
                        if (target.kind.equals("field")) {
                            String prev = fields.put(target.owner + "." + target.name, target.desc);
                            require(prev == null || prev.equals(target.desc), "AT cannot distinguish field descriptors");
                        }
                        firstLines.putIfAbsent(target, number);
                        combined.computeIfAbsent(target, ignored -> new HashSet<>()).add(access);
                    }
                } else {
                    String hint = "# descriptor=";
                    String descriptor = null;
                    if (comment.startsWith(hint)) {
                        String[] tokens = comment.substring(hint.length()).split("\\s+", 2);
                        descriptor = tokens[0];
                        comment = tokens.length == 2 ? tokens[1] : "";
                        require(comment.isEmpty() || comment.startsWith("#"), "Invalid descriptor comment");
                    }
                    Target target = atTarget(parts, descriptor, outputAw, rows).mapped(map);
                    if (outputAw) {
                        if (!comment.isEmpty()) output.add(comment);
                        toAw(target, access, output);
                    } else {
                        output.add(target.at(access) + (descriptor == null ? "" : " # descriptor=" + target.desc)
                                + suffix(comment));
                    }
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Line " + number + ": " + e.getMessage() + " [" + code + "]", e);
            }
        }
        if (inputAw && version == null) throw new IllegalArgumentException("Missing accessWidener header");
        combined.forEach((target, flags) -> {
            if (flags.contains("mutable") && !flags.contains("accessible"))
                throw new IllegalArgumentException("Line " + firstLines.get(target)
                        + ": mutable alone has no AT visibility: " + target.name);
            boolean protect = target.kind.equals("method") && !flags.contains("accessible");
            String access = protect ? "protected" : "public";
            if (flags.contains("extendable") || flags.contains("mutable")) access += "-f";
            output.add(target.at(access) + (target.kind.equals("field") ? " # descriptor=" + target.desc : ""));
        });
        return output.isEmpty() ? "" : String.join("\n", output) + "\n";
    }

    private static String suffix(String comment) {
        return comment.isEmpty() ? "" : " " + comment;
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }

    private static Target awTarget(String[] parts, String version) {
        require(parts.length == 3 || parts.length == 5, "Expected class or member with descriptor");
        boolean transitive = parts[0].startsWith("transitive-");
        require(!transitive || version.equals("v2"), "Transitive rules require v2");
        String access = transitive ? parts[0].substring("transitive-".length()) : parts[0];
        String kind = parts[1];
        require(kind.matches("class|method|field") && (kind.equals("class") == (parts.length == 3)),
                "Invalid access widener target");
        require(access.equals("accessible") || (access.equals("mutable") && kind.equals("field"))
                || (access.equals("extendable") && !kind.equals("field")), "Invalid widening action");
        require(!parts[2].contains(".") && SourceVersion.isName(parts[2].replace('/', '.')), "Invalid AW owner");
        if (kind.equals("class")) return new Target(kind, parts[2], "", null);
        require(!access.equals("extendable") || !parts[3].equals("<init>"), "Cannot extend constructor");
        return member(kind, parts[2], parts[3], parts[4]);
    }

    private static Target atTarget(String[] parts, String hint, boolean outputAw, List<String> rows) {
        require(parts.length == 2 || parts.length == 3, "Expected AT owner and optional member");
        require(parts[0].matches("(public|protected|default|private)([+-]f)?"), "Invalid AT access");
        require(SourceVersion.isName(parts[1]), "Invalid AT owner");
        String owner = parts[1].replace('.', '/');
        if (parts.length == 2) return new Target("class", owner, "", null);
        String token = parts[2];
        int paren = token.indexOf('(');
        if (token.equals("*") || token.equals("*()")) {
            require(!outputAw, "AW cannot express wildcards");
            return new Target(paren < 0 ? "field" : "method", owner, "*", paren < 0 ? null : "()");
        }
        if (paren >= 0) return member("method", owner, token.substring(0, paren), token.substring(paren));
        if (outputAw && hint == null) {
            var matches = new ArrayList<String>();
            for (var layer : RenameMap.layers(rows)) {
                for (var key : layer.keySet()) {
                    if (key.kind().equals("field") && key.owner().equals(parts[1]) && key.name().equals(token))
                        matches.add(key.descriptor());
                }
            }
            require(matches.size() == 1, "Need unique field mapping or # descriptor=<JVM descriptor>");
            hint = matches.getFirst();
        }
        return member("field", owner, token, hint);
    }

    private static Target member(String kind, String owner, String name, String desc) {
        boolean constructor = name.equals("<init>") && kind.equals("method");
        require(constructor || SourceVersion.isIdentifier(name), "Invalid member name");
        if (kind.equals("method")) {
            MethodTypeDesc.ofDescriptor(desc);
            require(!constructor || desc.endsWith(")V"), "Invalid constructor descriptor");
        } else if (desc != null) {
            require(!desc.equals("V"), "Invalid field descriptor");
            ClassDesc.ofDescriptor(desc);
        }
        return new Target(kind, owner, name, desc);
    }

    private static void toAw(Target target, String access, List<String> output) {
        if (access.equals("public")) {
            output.add(target.aw("accessible"));
            return;
        }
        require(access.equals("public-f") || (access.equals("protected-f") && target.kind.equals("method")),
                "AW cannot express " + access + " on " + target.kind);
        require(!target.name.equals("<init>"), "Constructors cannot be extendable");
        if (access.equals("public-f") && !target.kind.equals("class")) output.add(target.aw("accessible"));
        output.add(target.aw(target.kind.equals("field") ? "mutable" : "extendable"));
    }

    private record Target(String kind, String owner, String name, String desc) {
        Target mapped(RenameMap map) {
            if (kind.equals("class") || name.startsWith("*"))
                return new Target(kind, map.type(owner), name, desc);
            return new Target(kind, map.type(owner), map.member(owner, name, desc),
                    desc == null ? null : map.descriptor(desc));
        }

        String aw(String access) {
            return access + " " + kind + " " + owner + (name.isEmpty() ? "" : " " + name + " " + desc);
        }

        String at(String access) {
            String prefix = access + " " + owner.replace('/', '.');
            if (kind.equals("class")) return prefix;
            return prefix + " " + name + (kind.equals("method") ? desc : "");
        }
    }
}
