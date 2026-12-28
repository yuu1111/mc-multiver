package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.util.List;
import java.util.Locale;

import org.gradle.api.file.FileTreeElement;
import org.gradle.api.file.SourceDirectorySet;

final class Overlay {
    private final List<File> layersByPriority;

    Overlay(File src, NodeTarget target) {
        String loader = target.loader().name().toLowerCase(Locale.ROOT);
        layersByPriority = List.of(
                new File(src, "node/" + target.id()),
                new File(src, "version/" + target.minecraft()),
                new File(src, "loader/" + loader),
                new File(src, "main"));
    }

    void apply(SourceDirectorySet sources, String kind) {
        List<File> roots = layersByPriority.stream().map(layer -> new File(layer, kind)).toList();
        sources.setSrcDirs(roots);
        sources.exclude(entry -> !entry.isDirectory() && isOverridden(entry, roots));
    }

    private static boolean isOverridden(FileTreeElement entry, List<File> roots) {
        String relativePath = entry.getPath();
        File file = entry.getFile();
        for (File root : roots) {
            File candidate = new File(root, relativePath);
            if (candidate.equals(file)) {
                return false;
            }
            if (candidate.isFile()) {
                return true;
            }
        }
        return false;
    }
}
