package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.Loader;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.gradle.api.GradleException;
import org.gradle.api.file.FileTreeElement;
import org.gradle.api.file.SourceDirectorySet;

final class Overlay {
    private final List<List<File>> layers;
    private final int groupWidth;
    private final int scopedLayerCount;

    Overlay(File src, NodeTarget target, List<String> groups, List<String> roles) {
        List<File> trees = roles.isEmpty() ? List.of(src)
                : roles.stream().map(role -> new File(src, "role/" + role)).toList();
        List<String> paths = new ArrayList<>();
        paths.add("node/" + target.id());
        paths.add("version/" + target.minecraft());
        List<Loader> loaders = target.loader() == Loader.FORGE
                ? List.of(Loader.FORGE, Loader.NEOFORGE) : List.of(target.loader());
        for (String group : groups) {
            String root = "version-group/" + group;
            loaders.forEach(loader -> paths.add(root + "/loader/" + loader.id()));
            paths.add(root);
        }
        groupWidth = loaders.size() + 1;
        scopedLayerCount = paths.size();
        loaders.forEach(loader -> paths.add("loader/" + loader.id()));
        paths.add("main");
        layers = trees.stream().map(tree -> paths.stream().map(path -> new File(tree, path)).toList()).toList();
    }

    void scopedSources(SourceDirectorySet sources) {
        sources.setSrcDirs(layers.stream().flatMap(tree -> tree.stream().limit(scopedLayerCount))
                .map(layer -> new File(layer, "java")).toList());
        sources.include("**/*.java");
    }

    boolean hasMethods() {
        return layers.stream().flatMap(Collection::stream).anyMatch(layer -> new File(layer, "methods").isDirectory());
    }

    void inheritedMethods(SourceDirectorySet sources, int depth) {
        int start = 2 + depth * groupWidth;
        sources.setSrcDirs(layers.stream().flatMap(tree -> tree.subList(start, start + groupWidth).stream())
                .map(layer -> new File(layer, "methods")).toList());
        sources.exclude(entry -> !entry.isDirectory() && layers.stream().noneMatch(tree -> inherits(tree, entry, start)));
    }

    private boolean inherits(List<File> tree, FileTreeElement entry, int start) {
        String path = entry.getPath();
        File node = tree.getFirst();
        if (new File(node, "methods/" + path).isFile() || new File(node, "java/" + path).isFile()) {
            return false;
        }
        boolean overridden = false;
        for (int i = 1; i < start + groupWidth; i++) {
            File root = new File(tree.get(i), "methods");
            File candidate = new File(root, path);
            if (hasFullSource(root, path, candidate)) {
                return false;
            }
            if (candidate.isFile()) {
                if (i >= start) {
                    return overridden && candidate.equals(entry.getFile());
                }
                overridden = true;
            }
        }
        return false;
    }

    void apply(SourceDirectorySet sources, String kind) {
        List<List<File>> roots = layers.stream()
                .map(tree -> tree.stream().map(layer -> new File(layer, kind)).toList()).toList();
        sources.setSrcDirs(roots.stream().flatMap(Collection::stream).toList());
        sources.exclude(entry -> !entry.isDirectory() && isOverridden(entry, roots, kind.equals("methods")));
    }

    private static boolean hasFullSource(File layer, String path, File candidate) {
        if (!new File(layer.getParentFile(), "java/" + path).isFile()) {
            return false;
        }
        if (candidate.isFile()) {
            throw new GradleException("Method and full overlay at the same layer: " + candidate);
        }
        return true;
    }

    private static boolean isOverridden(FileTreeElement entry, List<List<File>> roots, boolean methods) {
        String relativePath = entry.getPath();
        File winner = null;
        for (List<File> tree : roots) {
            for (File layer : tree) {
                File candidate = new File(layer, relativePath);
                if (methods && hasFullSource(layer, relativePath, candidate)) {
                    break;
                }
                if (candidate.isFile()) {
                    if (winner != null) {
                        throw new GradleException("Conflicting role files: " + winner + " and " + candidate);
                    }
                    winner = candidate;
                    if (methods && tree.stream().noneMatch(root -> new File(root.getParentFile(), "java/" + relativePath).isFile())) {
                        throw new GradleException("Missing base source in the same role: " + candidate);
                    }
                    break;
                }
            }
        }
        return winner == null ? methods : !winner.equals(entry.getFile());
    }
}
