package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;
import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;
import org.gradle.api.Action;

import javax.lang.model.SourceVersion;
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

public final class Renames {
    private final NavigableMap<Version, Boundary> rules = new TreeMap<>();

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

    private void readRow(String row) {
        String[] columns = row.split("\t", -1);
        if (columns.length != 6) {
            throw new IllegalArgumentException(row);
        }
        since(columns[0], boundary -> boundary.put(columns[1], columns[2], columns[3], columns[4], columns[5]));
    }

    public void since(String version, Closure<?> configure) {
        since(version, GroovyAction.from(configure));
    }

    public void since(String version, Action<Boundary> action) {
        Version key = Version.parse(version);
        action.execute(rules.computeIfAbsent(key, ignored -> new Boundary(version)));
    }

    public List<String> rows(String target, String latest) {
        return rules.subMap(Version.parse(target), false, Version.parse(latest), true)
                .descendingMap()
                .values().stream()
                .flatMap(Boundary::rows)
                .toList();
    }

    record Version(int major, int minor, int patch) implements Comparable<Version> {
        static Version parse(String text) {
            if (!text.matches("[0-9]+[.][0-9]+([.][0-9]+)?")) {
                throw new IllegalArgumentException("Expected a release version: " + text);
            }
            String[] parts = text.split("[.]");
            int patch = parts.length == 3 ? Integer.parseInt(parts[2]) : 0;
            return new Version(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), patch);
        }

        @Override
        public int compareTo(Version other) {
            if (major != other.major) {
                return Integer.compare(major, other.major);
            }
            if (minor != other.minor) {
                return Integer.compare(minor, other.minor);
            }
            return Integer.compare(patch, other.patch);
        }
    }

    public static final class Boundary {
        private final String since;
        private final Map<RenameMap.Key, String> entries = new LinkedHashMap<>();

        private Boundary(String since) {
            this.since = since;
        }

        private Stream<String> rows() {
            return entries.entrySet().stream().map(entry -> {
                RenameMap.Key key = entry.getKey();
                return String.join("\t", since, key.kind(), key.owner(), key.name(), key.descriptor(), entry.getValue());
            });
        }

        public void type(String oldType, String newType) {
            put("type", newType, "-", "-", oldType);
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
            put(kind, owner, newName, descriptor, oldName);
        }

        private void put(String kind, String owner, String name, String descriptor, String oldName) {
            requireQualifiedType(owner);
            if (kind.equals("type")) {
                requireQualifiedType(oldName);
                if (!packageName(oldName).equals(packageName(owner))) {
                    throw new IllegalArgumentException("Package moves require an overlay: " + oldName + " -> " + owner);
                }
            } else {
                validateMember(kind, oldName, name, descriptor);
            }
            entries.put(new RenameMap.Key(kind, owner, name, descriptor), oldName);
        }

        private static void requireQualifiedType(String type) {
            if (!JavaTypes.isQualifiedName(type)) {
                throw new IllegalArgumentException(type);
            }
        }

        private static String packageName(String type) {
            return type.substring(0, type.lastIndexOf('.'));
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
