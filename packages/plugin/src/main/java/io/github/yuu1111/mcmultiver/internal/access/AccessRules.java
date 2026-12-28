package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.*;
import javax.lang.model.SourceVersion;

final class AccessRules {
    private static final String DESCRIPTOR_HINT = "# descriptor=";

    private final RenameMap mappings;
    private final List<String> rows;
    private final boolean outputWidener;
    private final List<String> output = new ArrayList<>();
    private final Map<Target, Widening> widenings = new LinkedHashMap<>();
    private final Map<String, String> fieldDescriptors = new HashMap<>();
    private String widenerVersion;

    private AccessRules(List<String> rows, boolean outputWidener) {
        this.mappings = new RenameMap(rows);
        this.rows = rows;
        this.outputWidener = outputWidener;
    }

    static String convert(String text, boolean inputWidener, boolean outputWidener, List<String> rows) {
        AccessRules rules = new AccessRules(rows, outputWidener);
        return rules.convert(text, inputWidener);
    }

    private String convert(String text, boolean inputWidener) {
        if (!inputWidener && outputWidener) {
            output.add("accessWidener v2 named");
        }

        int lineNumber = 0;
        for (String line : text.lines().toList()) {
            lineNumber++;
            readLine(line, lineNumber, inputWidener);
        }

        if (inputWidener && widenerVersion == null) {
            throw new IllegalArgumentException("Missing accessWidener header");
        }
        widenings.forEach((target, widening) -> output.add(widening.transformerRule(target)));
        return output.isEmpty() ? "" : String.join("\n", output) + "\n";
    }

    private void readLine(String line, int lineNumber, boolean inputWidener) {
        int hash = line.indexOf('#');
        String code = (hash < 0 ? line : line.substring(0, hash)).strip();
        if (code.isEmpty()) {
            output.add(line);
            return;
        }

        String comment = hash < 0 ? "" : line.substring(hash);
        String[] parts = code.split("\\s+");
        try {
            if (!inputWidener) {
                readTransformer(parts, comment);
            } else if (widenerVersion == null) {
                require(code.matches("accessWidener\\s+v[12]\\s+named"), "Expected accessWidener v1/v2 named");
                widenerVersion = parts[1];
                appendIfPresent(outputWidener ? line : comment);
            } else {
                readWidener(parts, comment, lineNumber);
            }
        } catch (IllegalArgumentException e) {
            String message = "Line " + lineNumber + ": " + e.getMessage() + " [" + code + "]";
            throw new IllegalArgumentException(message, e);
        }
    }

    private void readWidener(String[] parts, String comment, int lineNumber) {
        String access = parts[0];
        Target target = widenerTarget(parts, widenerVersion).mapped(mappings);
        if (outputWidener) {
            output.add(target.asWidener(access) + suffix(comment));
            return;
        }

        require(!access.startsWith("transitive-"), "AT cannot express transitive widening");
        appendIfPresent(comment);
        if (target.kind.equals("field")) {
            String field = target.owner + "." + target.name;
            String previous = fieldDescriptors.putIfAbsent(field, target.descriptor);
            require(previous == null || previous.equals(target.descriptor), "AT cannot distinguish field descriptors");
        }
        Widening widening = widenings.computeIfAbsent(target, ignored -> new Widening(lineNumber));
        widening.actions.add(access);
    }

    private void readTransformer(String[] parts, String comment) {
        String descriptor = null;
        if (comment.startsWith(DESCRIPTOR_HINT)) {
            String[] tokens = comment.substring(DESCRIPTOR_HINT.length()).split("\\s+", 2);
            descriptor = tokens[0];
            comment = tokens.length == 2 ? tokens[1] : "";
            require(comment.isEmpty() || comment.startsWith("#"), "Invalid descriptor comment");
        }

        String access = parts[0];
        Target target = transformerTarget(parts, descriptor).mapped(mappings);
        if (outputWidener) {
            appendIfPresent(comment);
            writeWidener(target, access);
        } else {
            String hint = descriptor == null ? "" : " " + DESCRIPTOR_HINT + target.descriptor;
            output.add(target.asTransformer(access) + hint + suffix(comment));
        }
    }

    private void appendIfPresent(String line) {
        if (!line.isEmpty()) {
            output.add(line);
        }
    }

    private static String suffix(String comment) {
        return comment.isEmpty() ? "" : " " + comment;
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }

    private static Target widenerTarget(String[] parts, String version) {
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
        if (kind.equals("class")) {
            return new Target(kind, parts[2], "", null);
        }
        require(!access.equals("extendable") || !parts[3].equals("<init>"), "Cannot extend constructor");
        return member(kind, parts[2], parts[3], parts[4]);
    }

    private Target transformerTarget(String[] parts, String hint) {
        require(parts.length == 2 || parts.length == 3, "Expected AT owner and optional member");
        require(parts[0].matches("(public|protected|default|private)([+-]f)?"), "Invalid AT access");
        require(SourceVersion.isName(parts[1]), "Invalid AT owner");
        String owner = parts[1].replace('.', '/');
        if (parts.length == 2) {
            return new Target("class", owner, "", null);
        }
        String token = parts[2];
        int paren = token.indexOf('(');
        if (token.equals("*") || token.equals("*()")) {
            require(!outputWidener, "AW cannot express wildcards");
            return new Target(paren < 0 ? "field" : "method", owner, "*", paren < 0 ? null : "()");
        }
        if (paren >= 0) {
            return member("method", owner, token.substring(0, paren), token.substring(paren));
        }
        if (outputWidener && hint == null) {
            hint = fieldDescriptor(parts[1], token);
        }
        return member("field", owner, token, hint);
    }

    private String fieldDescriptor(String owner, String name) {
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

    private static Target member(String kind, String owner, String name, String descriptor) {
        boolean constructor = name.equals("<init>") && kind.equals("method");
        require(constructor || SourceVersion.isIdentifier(name), "Invalid member name");
        if (kind.equals("method")) {
            MethodTypeDesc.ofDescriptor(descriptor);
            require(!constructor || descriptor.endsWith(")V"), "Invalid constructor descriptor");
        } else if (descriptor != null) {
            require(!descriptor.equals("V"), "Invalid field descriptor");
            ClassDesc.ofDescriptor(descriptor);
        }
        return new Target(kind, owner, name, descriptor);
    }

    private void writeWidener(Target target, String access) {
        if (access.equals("public")) {
            output.add(target.asWidener("accessible"));
            return;
        }
        require(access.equals("public-f") || (access.equals("protected-f") && target.kind.equals("method")),
                "AW cannot express " + access + " on " + target.kind);
        require(!target.name.equals("<init>"), "Constructors cannot be extendable");
        if (access.equals("public-f") && !target.kind.equals("class")) {
            output.add(target.asWidener("accessible"));
        }
        output.add(target.asWidener(target.kind.equals("field") ? "mutable" : "extendable"));
    }

    private static final class Widening {
        private final int firstLine;
        private final Set<String> actions = new HashSet<>();

        Widening(int firstLine) {
            this.firstLine = firstLine;
        }

        String transformerRule(Target target) {
            boolean accessible = actions.contains("accessible");
            boolean mutable = actions.contains("mutable");
            if (mutable && !accessible) {
                throw new IllegalArgumentException("Line " + firstLine
                        + ": mutable alone has no AT visibility: " + target.name);
            }

            String access = target.kind.equals("method") && !accessible ? "protected" : "public";
            if (actions.contains("extendable") || mutable) {
                access += "-f";
            }
            String hint = target.kind.equals("field") ? " " + DESCRIPTOR_HINT + target.descriptor : "";
            return target.asTransformer(access) + hint;
        }
    }

    private record Target(String kind, String owner, String name, String descriptor) {
        Target mapped(RenameMap map) {
            if (kind.equals("class") || name.startsWith("*")) {
                return new Target(kind, map.type(owner), name, descriptor);
            }
            return new Target(kind, map.type(owner), map.member(owner, name, descriptor),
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
    }
}
