package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;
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

    public List<String> rows(String target, String latest) {
        ReleaseVersion targetVersion = ReleaseVersion.parse(target);
        ReleaseVersion latestVersion = ReleaseVersion.parse(latest);
        return rules.subMap(targetVersion, false, latestVersion, true)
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
        String[] columns = row.split("\t", -1);
        if (columns.length != 6) {
            throw new IllegalArgumentException(row);
        }
        RenameMap.Key key = new RenameMap.Key(columns[1], columns[2], columns[3], columns[4]);
        boundary(columns[0]).put(key, columns[5]);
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
                validateTypeRename(oldName, key.owner());
            } else {
                validateMember(key.kind(), oldName, key.name(), key.descriptor());
            }
            entries.put(key, oldName);
        }

        private Stream<String> rows() {
            return entries.entrySet().stream().map(entry -> {
                RenameMap.Key key = entry.getKey();
                return String.join("\t", since, key.kind(), key.owner(), key.name(), key.descriptor(), entry.getValue());
            });
        }

        private static void validateTypeRename(String oldType, String newType) {
            requireQualifiedType(oldType);
            if (!packageName(oldType).equals(packageName(newType))) {
                throw new IllegalArgumentException("Package moves require an overlay: " + oldType + " -> " + newType);
            }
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
