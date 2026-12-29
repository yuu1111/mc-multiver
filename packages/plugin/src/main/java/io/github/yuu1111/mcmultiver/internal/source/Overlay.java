package io.github.yuu1111.mcmultiver.internal.source;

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

    Overlay(File src, NodeTarget target, String group, List<String> roles) {
        List<File> trees = roles.isEmpty() ? List.of(src)
                : roles.stream().map(role -> new File(src, "role/" + role)).toList();
        List<String> paths = new ArrayList<>();
        paths.add("node/" + target.id());
        paths.add("version/" + target.minecraft());
        if (group != null) {
            paths.add("version-group/" + group);
        }
        paths.add("loader/" + target.loader().id());
        paths.add("main");
        layers = trees.stream().map(tree -> paths.stream().map(path -> new File(tree, path)).toList()).toList();
    }

    void scopedSources(SourceDirectorySet sources) {
        sources.setSrcDirs(layers.stream().flatMap(tree -> tree.stream().limit(3))
                .map(layer -> new File(layer, "java")).toList());
        sources.include("**/*.java");
    }

    boolean hasMethods() {
        return layers.stream().flatMap(Collection::stream).anyMatch(layer -> new File(layer, "methods").isDirectory());
    }

    void apply(SourceDirectorySet sources, String kind) {
        List<List<File>> roots = layers.stream()
                .map(tree -> tree.stream().map(layer -> new File(layer, kind)).toList()).toList();
        sources.setSrcDirs(roots.stream().flatMap(Collection::stream).toList());
        sources.exclude(entry -> !entry.isDirectory() && isOverridden(entry, roots, kind.equals("methods")));
    }

    private static boolean isOverridden(FileTreeElement entry, List<List<File>> roots, boolean methods) {
        String relativePath = entry.getPath();
        File winner = null;
        for (List<File> tree : roots) {
            for (File layer : tree) {
                File candidate = new File(layer, relativePath);
                if (methods && new File(layer.getParentFile(), "java/" + relativePath).isFile()) {
                    if (candidate.isFile()) {
                        throw new GradleException("Method and full overlay at the same layer: " + candidate);
                    }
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
