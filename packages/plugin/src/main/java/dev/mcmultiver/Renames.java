package dev.mcmultiver;

import java.io.*;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.lang.model.SourceVersion;

import org.gradle.api.Action;

public final class Renames {
    private final NavigableMap<Version, Boundary> rules = new TreeMap<>();

    public Renames() {
        try (var input = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(Renames.class.getResourceAsStream("renames.tsv")), StandardCharsets.UTF_8))) {
            input.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).forEach(this::read);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Map<Key, String>> layers(List<String> rows) {
        var grouped = new LinkedHashMap<String, Map<Key, String>>();
        for (String row : rows) {
            String[] c = row.split("\t");
            grouped.computeIfAbsent(c[0], ignored -> new HashMap<>())
                    .put(new Key(c[1], c[2], c[3], c[4]), c[5]);
        }
        return List.copyOf(grouped.values());
    }

    private void read(String row) {
        String[] c = row.split("\t", -1);
        if (c.length != 6) throw new IllegalArgumentException(row);
        since(c[0], b -> b.put(c[1], c[2], c[3], c[4], c[5]));
    }

    public void since(String version, groovy.lang.Closure<?> configure) {
        since(version, binding -> {
            var closure = (groovy.lang.Closure<?>) configure.rehydrate(binding, configure.getOwner(), configure.getThisObject());
            closure.setResolveStrategy(groovy.lang.Closure.DELEGATE_FIRST);
            if (closure.getMaximumNumberOfParameters() == 0) closure.call();
            else closure.call(binding);
        });
    }

    public void since(String version, Action<Boundary> action) {
        Version key = Version.parse(version);
        action.execute(rules.computeIfAbsent(key, ignored -> new Boundary(version)));
    }

    List<String> rows(String target, String latest) {
        return rules.subMap(Version.parse(target), false, Version.parse(latest), true)
                .descendingMap().values().stream().flatMap(b -> b.entries.entrySet().stream().map(e -> {
                    Key k = e.getKey();
                    return String.join("\t", b.since, k.kind, k.owner, k.name, k.descriptor, e.getValue());
                })).toList();
    }

    record Version(int major, int minor, int patch) implements Comparable<Version> {
        static Version parse(String text) {
            if (!text.matches("[0-9]+[.][0-9]+([.][0-9]+)?"))
                throw new IllegalArgumentException("Expected a release version: " + text);
            String[] v = text.split("[.]");
            return new Version(Integer.parseInt(v[0]), Integer.parseInt(v[1]),
                    v.length == 3 ? Integer.parseInt(v[2]) : 0);
        }

        public int compareTo(Version other) {
            int result = Integer.compare(major, other.major);
            if (result == 0) result = Integer.compare(minor, other.minor);
            return result == 0 ? Integer.compare(patch, other.patch) : result;
        }
    }

    record Key(String kind, String owner, String name, String descriptor) {
    }

    public static final class Boundary {
        private final String since;
        private final Map<Key, String> entries = new LinkedHashMap<>();

        private Boundary(String since) {
            this.since = since;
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
            if (split < 1) throw new IllegalArgumentException("Expected owner#name: " + oldMember);
            put(kind, oldMember.substring(0, split), newName, descriptor, oldMember.substring(split + 1));
        }

        private void put(String kind, String owner, String name, String desc, String old) {
            if (!SourceVersion.isName(owner) || !owner.contains(".")) throw new IllegalArgumentException(owner);
            if (kind.equals("type")) {
                if (!SourceVersion.isName(old) || !old.contains(".")) throw new IllegalArgumentException(old);
                if (!old.substring(0, old.lastIndexOf('.')).equals(owner.substring(0, owner.lastIndexOf('.'))))
                    throw new IllegalArgumentException("Package moves require an overlay: " + old + " -> " + owner);
            } else {
                if (!SourceVersion.isName(name) || name.contains(".") || !SourceVersion.isName(old) || old.contains("."))
                    throw new IllegalArgumentException("Invalid member: " + old + " / " + name);
                if (kind.equals("method")) MethodTypeDesc.ofDescriptor(desc);
                else if (kind.equals("field") && !desc.equals("V")) ClassDesc.ofDescriptor(desc);
                else throw new IllegalArgumentException(kind + ": " + desc);
            }
            entries.put(new Key(kind, owner, name, desc), old);
        }
    }
}
