package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AccessRules {
    private static final String DESCRIPTOR_HINT = "# descriptor=";

    private final RenameMap mappings;
    private final List<String> rows;
    private final boolean outputWidener;
    private final List<String> output = new ArrayList<>();
    private final TransformerRules transformerRules = new TransformerRules();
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
        transformerRules.appendTo(output);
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
        AccessTarget target = AccessTarget.fromWidener(parts, widenerVersion).mapped(mappings);
        if (outputWidener) {
            output.add(target.asWidener(access) + suffix(comment));
            return;
        }

        require(!access.startsWith("transitive-"), "AT cannot express transitive widening");
        appendIfPresent(comment);
        transformerRules.add(target, access, lineNumber);
    }

    private void readTransformer(String[] parts, String comment) {
        DescriptorHint hint = DescriptorHint.parse(comment);
        String access = parts[0];
        AccessTarget target = AccessTarget.fromTransformer(parts, hint.descriptor(), outputWidener, rows)
                .mapped(mappings);
        if (outputWidener) {
            appendIfPresent(hint.comment());
            writeWidener(target, access);
        } else {
            String descriptor = hint.descriptor() == null ? "" : " " + DESCRIPTOR_HINT + target.descriptor();
            output.add(target.asTransformer(access) + descriptor + suffix(hint.comment()));
        }
    }

    private void writeWidener(AccessTarget target, String access) {
        if (access.equals("public")) {
            output.add(target.asWidener("accessible"));
            return;
        }
        require(access.equals("public-f") || (access.equals("protected-f") && target.kind().equals("method")),
                "AW cannot express " + access + " on " + target.kind());
        require(!target.name().equals("<init>"), "Constructors cannot be extendable");
        if (access.equals("public-f") && !target.kind().equals("class")) {
            output.add(target.asWidener("accessible"));
        }
        output.add(target.asWidener(target.kind().equals("field") ? "mutable" : "extendable"));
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

    private record DescriptorHint(String descriptor, String comment) {
        static DescriptorHint parse(String comment) {
            if (!comment.startsWith(DESCRIPTOR_HINT)) {
                return new DescriptorHint(null, comment);
            }
            String[] tokens = comment.substring(DESCRIPTOR_HINT.length()).split("\\s+", 2);
            String remaining = tokens.length == 2 ? tokens[1] : "";
            require(remaining.isEmpty() || remaining.startsWith("#"), "Invalid descriptor comment");
            return new DescriptorHint(tokens[0], remaining);
        }
    }

    private static final class TransformerRules {
        private final Map<AccessTarget, Widening> widenings = new LinkedHashMap<>();
        private final Map<String, String> fieldDescriptors = new HashMap<>();

        void add(AccessTarget target, String access, int lineNumber) {
            if (target.kind().equals("field")) {
                String field = target.owner() + "." + target.name();
                String previous = fieldDescriptors.putIfAbsent(field, target.descriptor());
                require(previous == null || previous.equals(target.descriptor()),
                        "AT cannot distinguish field descriptors");
            }
            Widening widening = widenings.computeIfAbsent(target, ignored -> new Widening(lineNumber));
            widening.actions.add(access);
        }

        void appendTo(List<String> output) {
            widenings.forEach((target, widening) -> output.add(widening.transformerRule(target)));
        }
    }

    private static final class Widening {
        private final int firstLine;
        private final Set<String> actions = new HashSet<>();

        Widening(int firstLine) {
            this.firstLine = firstLine;
        }

        String transformerRule(AccessTarget target) {
            boolean accessible = actions.contains("accessible");
            boolean mutable = actions.contains("mutable");
            if (mutable && !accessible) {
                throw new IllegalArgumentException("Line " + firstLine
                        + ": mutable alone has no AT visibility: " + target.name());
            }

            String access = target.kind().equals("method") && !accessible ? "protected" : "public";
            if (actions.contains("extendable") || mutable) {
                access += "-f";
            }
            String hint = target.kind().equals("field") ? " " + DESCRIPTOR_HINT + target.descriptor() : "";
            return target.asTransformer(access) + hint;
        }
    }
}
