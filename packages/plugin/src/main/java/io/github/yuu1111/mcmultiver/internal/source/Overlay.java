package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.Loader;
import io.github.yuu1111.mcmultiver.SourceLayout;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.gradle.api.GradleException;
import org.gradle.api.file.FileTreeElement;
import org.gradle.api.file.SourceDirectorySet;

final class Overlay {
    private final List<List<File>> layers;
    private final Map<File, Set<String>> removals = new HashMap<>();
    private final int width;
    private final int count;

    Overlay(List<File> trees, NodeTarget target, List<String> boundaries) {
        List<String> paths = new ArrayList<>();
        List<Loader> loaders = target.loader() == Loader.FORGE
                ? List.of(Loader.FORGE, Loader.NEOFORGE) : List.of(target.loader());
        for (String root : boundaries) {
            loaders.forEach(loader -> paths.add(root + "/loader/" + loader.id()));
            paths.add(root);
        }
        width = loaders.size() + 1;
        count = paths.size();
        loaders.forEach(loader -> paths.add("loader/" + loader.id()));
        paths.add("main");
        layers = trees.stream().map(tree -> paths.stream().map(path -> new File(tree, path)).toList()).toList();
        layers.stream().flatMap(Collection::stream).forEach(layer -> removals.put(layer, SourceLayout.removals(layer)));
    }

    boolean hasMethods() {
        return layers.stream().flatMap(Collection::stream).anyMatch(layer -> new File(layer, "methods").isDirectory());
    }

    boolean hasJava(int depth) {
        return layers.stream().anyMatch(tree -> tree.subList(depth * width, (depth + 1) * width).stream()
                .anyMatch(layer -> new File(layer, "java").isDirectory()));
    }

    void scopedSources(SourceDirectorySet sources, int depth) {
        select(sources, "java", depth * width, (depth + 1) * width, false);
        sources.include("**/*.java");
    }

    void inheritedMethods(SourceDirectorySet sources, int depth) {
        select(sources, "methods", depth, depth + 1, true);
    }

    int layerCount() {
        return count;
    }

    void apply(SourceDirectorySet sources, String kind) {
        select(sources, kind, 0, count + width, false);
    }

    private void select(SourceDirectorySet sources, String kind, int start, int end, boolean inherited) {
        sources.setSrcDirs(layers.stream().flatMap(tree -> tree.subList(start, end).stream())
                .map(layer -> new File(layer, kind)).toList());
        sources.exclude(entry -> !entry.isDirectory() && !matches(entry, kind, inherited));
    }

    private boolean matches(FileTreeElement entry, String kind, boolean inherited) {
        String path = entry.getPath();
        String relative = kind + "/" + path;
        boolean methods = kind.equals("methods");
        File winner = null;
        boolean match = false;
        boolean managed = false;
        for (List<File> tree : layers) {
            managed |= tree.stream().anyMatch(layer -> new File(layer, relative).equals(entry.getFile()));
            File selected = null;
            for (File layer : tree) {
                Set<String> removed = removals.get(layer);
                File candidate = new File(layer, relative);
                boolean present = candidate.isFile();
                if (methods && new File(layer, "java/" + path).isFile()) {
                    if (present) {
                        throw new GradleException("Method and full overlay at the same layer: " + candidate);
                    }
                    break;
                }
                if (methods && removed.contains("java/" + path)) {
                    if (selected != null) {
                        throw new GradleException("Removed base source for " + selected);
                    }
                    break;
                }
                if (present) {
                    if (selected == null) {
                        if (winner != null) {
                            throw new GradleException("Conflicting role files: " + winner + " and " + candidate);
                        }
                        winner = candidate;
                    }
                    if (candidate.equals(entry.getFile()) && inherited == (selected != null)) {
                        match = true;
                    }
                    selected = candidate;
                    if (!methods) {
                        break;
                    }
                }
                if (removed.contains(relative)) {
                    break;
                }
            }
            if (methods && selected != null && tree.stream().noneMatch(layer -> new File(layer, "java/" + path).isFile())) {
                throw new GradleException("Missing base source in the same role: " + selected);
            }
        }
        return !managed || match;
    }
}
