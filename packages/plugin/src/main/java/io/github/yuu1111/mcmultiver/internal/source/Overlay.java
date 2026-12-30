package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.SourceLayout;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.gradle.api.GradleException;

final class Overlay {
    record Entry(String module, String path, Path file, boolean methods) {
        Entry {
            path = path.replace('\\', '/');
        }
    }

    private final Map<String, List<Entry>> files = new TreeMap<>();

    Overlay(List<Path> roots, List<String> modules, Set<String> bindings) {
        for (Path root : roots) {
            for (String kind : List.of("java", "resources")) {
                Path dir = root.resolve("main").resolve(kind);
                if (Files.isDirectory(dir)) {
                    collect(dir, kind, modules, bindings);
                }
            }
        }
        for (String binding : bindings) {
            if (!files.containsKey("java/" + binding.replace('.', '/') + ".java")) {
                throw new GradleException("Missing selected implementation: " + binding);
            }
        }
    }

    private void collect(Path dir, String kind, List<String> modules, Set<String> bindings) {
        Map<String, List<Entry>> candidates = new LinkedHashMap<>();
        try (java.util.stream.Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                Entry entry = resolve(dir.relativize(file), kind, file, bindings);
                if (entry != null && (entry.module().isEmpty() || modules.contains(entry.module()))) {
                    candidates.computeIfAbsent(kind + "/" + entry.path(), ignored -> new ArrayList<>()).add(entry);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        candidates.forEach((path, options) -> {
            options.sort(Comparator.comparingInt(e -> e.module().isEmpty() ? modules.size() : modules.indexOf(e.module())));
            List<Entry> selected = new ArrayList<>();
            String last = null;
            for (Entry entry : options) {
                if (entry.module().equals(last)) {
                    throw new GradleException("Conflicting module entries: " + options);
                }
                if (!selected.isEmpty() && !selected.getLast().methods()) {
                    break;
                }
                last = entry.module();
                selected.add(entry);
            }
            if (selected.getLast().methods()) {
                throw new GradleException("Missing base for " + selected.getLast().file());
            }
            if (files.putIfAbsent(path, List.copyOf(selected.reversed())) != null) {
                throw new GradleException("Conflicting roles for " + path);
            }
        });
    }

    private static Entry resolve(Path relative, String kind, Path file, Set<String> bindings) {
        boolean isJava = kind.equals("java");
        Path parent = relative.getParent();
        String module = parent == null ? "" : (isJava ? parent.getFileName() : relative.getName(0)).toString();
        if (!SourceLayout.module(module)) {
            return new Entry("", relative.toString(), file, false);
        }
        if (!isJava) {
            return new Entry(module, relative.subpath(1, relative.getNameCount()).toString(), file, false);
        }
        String name = relative.getFileName().toString();
        boolean patch = name.endsWith("Methods.java");
        if (patch) {
            name = name.substring(0, name.length() - "Methods.java".length()) + ".java";
        }
        Path path = parent.resolveSibling(name);
        if (name.endsWith("Impl.java")) {
            String logical = path.toString().replace(java.io.File.separatorChar, '.');
            String prefix = logical.substring(0, logical.length() - name.length());
            for (String binding : bindings) {
                int dot = binding.lastIndexOf('.');
                if (binding.substring(0, binding.lastIndexOf('.', dot - 1) + 1).equals(prefix)
                        && (patch || binding.substring(0, dot).equals(prefix + module))
                        && (binding.substring(dot + 1) + ".java").equals(name)) {
                    return new Entry(module, binding.replace('.', '/') + ".java", file, patch);
                }
            }
            return null;
        }
        return new Entry(module, path.toString(), file, patch);
    }

    Map<String, List<Entry>> files() {
        return files;
    }

    List<String> sources(String module) {
        return files.entrySet().stream().filter(e -> e.getKey().startsWith("java/")
                && e.getValue().getFirst().module().equals(module))
                .map(e -> e.getKey().substring(5).replace('\\', '/')).toList();
    }
}
