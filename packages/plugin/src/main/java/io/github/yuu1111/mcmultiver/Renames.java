package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;
import io.github.yuu1111.mcmultiver.internal.mapping.RenameRow;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;

import org.gradle.api.Action;

public final class Renames {
    private final NavigableMap<ReleaseVersion, Boundary> rules = new TreeMap<>();

    public Renames() {
        InputStream table = Objects.requireNonNull(Renames.class.getResourceAsStream("renames.tsv"));
        try (BufferedReader input = new BufferedReader(new InputStreamReader(table, StandardCharsets.UTF_8))) {
            input.lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .forEach(this::readRow);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void since(String version, Closure<?> configure) {
        since(version, GroovyAction.from(configure));
    }

    public void since(String version, Action<Boundary> action) {
        action.execute(boundary(version));
    }

    public List<String> rows(String target, String base) {
        ReleaseVersion targetVersion = ReleaseVersion.parse(target);
        ReleaseVersion baseVersion = ReleaseVersion.parse(base);
        if (targetVersion.compareTo(baseVersion) > 0) {
            return rules.subMap(baseVersion, false, targetVersion, true).values().stream()
                    .flatMap(Boundary::inverseRows)
                    .toList();
        }
        return rules.subMap(targetVersion, false, baseVersion, true)
                .descendingMap()
                .values().stream()
                .flatMap(Boundary::rows)
                .toList();
    }

    private Boundary boundary(String version) {
        ReleaseVersion key = ReleaseVersion.parse(version);
        return rules.computeIfAbsent(key, ignored -> new Boundary(version));
    }

    private void readRow(String row) {
        RenameRow rule = RenameRow.parse(row);
        boundary(rule.version()).put(rule.key(), rule.previousName());
    }

    public static final class Boundary {
        private final String since;
        private final Map<RenameMap.Key, String> entries = new LinkedHashMap<>();

        private Boundary(String since) {
            this.since = since;
        }

        public void type(String oldType, String newType) {
            put(new RenameMap.Key("type", newType, "-", "-"), oldType);
        }

        public void method(String oldMember, String newName, String descriptor) {
            member("method", oldMember, newName, descriptor);
        }

        public void field(String oldMember, String newName, String descriptor) {
            member("field", oldMember, newName, descriptor);
        }

        private void member(String kind, String oldMember, String newName, String descriptor) {
            int split = oldMember.lastIndexOf('#');
            if (split < 1) {
                throw new IllegalArgumentException("Expected owner#name: " + oldMember);
            }
            String owner = oldMember.substring(0, split);
            String oldName = oldMember.substring(split + 1);
            put(new RenameMap.Key(kind, owner, newName, descriptor), oldName);
        }

        private void put(RenameMap.Key key, String oldName) {
            requireQualifiedType(key.owner());
            if (key.kind().equals("type")) {
                requireQualifiedType(oldName);
            } else {
                validateMember(key.kind(), oldName, key.name(), key.descriptor());
            }
            entries.put(key, oldName);
        }

        private Stream<String> rows() {
            return entries.entrySet().stream()
                    .map(entry -> new RenameRow(since, entry.getKey(), entry.getValue()).encode());
        }

        private Stream<String> inverseRows() {
            RenameMap layer = new RenameMap(rows().toList());
            Boundary inverse = new Boundary(since);
            entries.forEach((key, oldName) -> {
                boolean type = key.kind().equals("type");
                RenameMap.Key oldKey = type ? new RenameMap.Key("type", oldName, "-", "-")
                        : new RenameMap.Key(key.kind(), layer.type(key.owner()).replace('/', '.'), oldName,
                                layer.descriptor(key.descriptor()));
                String newName = type ? key.owner() : key.name();
                String previous = inverse.entries.putIfAbsent(oldKey, newName);
                if (previous != null) {
                    throw new IllegalArgumentException("Ambiguous inverse rename at " + since + ": " + oldKey
                            + " maps to both " + previous + " and " + newName);
                }
            });
            return inverse.rows();
        }

        private static void requireQualifiedType(String type) {
            if (!JavaTypes.isQualifiedName(type)) {
                throw new IllegalArgumentException(type);
            }
        }

        private static void validateMember(String kind, String oldName, String newName, String descriptor) {
            if (!isMemberName(newName) || !isMemberName(oldName)) {
                throw new IllegalArgumentException("Invalid member: " + oldName + " / " + newName);
            }
            if (kind.equals("method")) {
                MethodTypeDesc.ofDescriptor(descriptor);
            } else if (kind.equals("field") && !descriptor.equals("V")) {
                ClassDesc.ofDescriptor(descriptor);
            } else {
                throw new IllegalArgumentException(kind + ": " + descriptor);
            }
        }

        private static boolean isMemberName(String name) {
            return SourceVersion.isName(name) && !name.contains(".");
        }
    }
}
