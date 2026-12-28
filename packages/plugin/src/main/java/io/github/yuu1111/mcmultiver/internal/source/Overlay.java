package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.File;
import java.util.List;
import java.util.Locale;

import org.gradle.api.file.SourceDirectorySet;

final class Overlay {
    private final List<File> layers;

    Overlay(File src, NodeTarget target) {
        layers = List.of(new File(src, "nodes/" + target.id()),
                new File(src, "versions/" + target.minecraft()),
                new File(src, "loaders/" + target.loader().name().toLowerCase(Locale.ROOT)),
                new File(src, "main"));
    }

    void apply(SourceDirectorySet sources, String kind) {
        List<File> roots = layers.stream().map(layer -> new File(layer, kind)).toList();
        sources.setSrcDirs(roots);
        sources.exclude(entry -> {
            if (entry.isDirectory()) {
                return false;
            }
            for (File root : roots) {
                File candidate = new File(root, entry.getPath());
                if (candidate.equals(entry.getFile())) {
                    return false;
                }
                if (candidate.isFile()) {
                    return true;
                }
            }
            return false;
        });
    }
}
