package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.Loader;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import org.gradle.api.GradleException;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static java.nio.file.Files.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverlayTest {
    @TempDir
    Path src;

    private void write(String path, String value) throws IOException {
        Path file = src.resolve(path);
        createDirectories(file.getParent());
        writeString(file, value);
    }

    private SourceDirectorySet sources(String... roles) {
        var target = NodeTarget.forVersion("1.21.1", Loader.NEOFORGE);
        var files = ProjectBuilder.builder().build().getObjects().sourceDirectorySet("java", "sources");
        new Overlay(src.toFile(), target, "legacy", List.of(roles)).apply(files, "java");
        return files;
    }

    private File file(String name) {
        return src.resolve(name).toFile();
    }

    @Test
    void moreSpecificLayersWinAtTheSamePath() throws IOException {
        var files = sources();
        for (String layer : List.of("main", "loader/neoforge", "version-group/legacy",
                "version/1.21.1", "node/1.21.1-neoforge")) {
            String path = layer + "/java/example/A.java";
            write(path, layer);
            assertEquals(Set.of(file(path)), files.getFiles(), layer);
        }
    }

    @Test
    void roleCollisionsFailEvenAcrossDifferentLayers() throws IOException {
        write("role/shared/main/java/example/A.java", "common");
        write("role/client/version-group/legacy/java/example/A.java", "client");
        var files = sources("client", "shared");
        var failure = assertThrows(GradleException.class, files::getFiles);
        assertTrue(failure.getMessage().contains("Conflicting role files"));
    }

    @Test
    void replacingOneFilePreservesItsSiblings() throws IOException {
        write("main/java/example/A.java", "a");
        write("main/java/example/B.java", "b");
        write("version/1.21.1/java/example/A.java", "new");
        assertEquals(Set.of(file("main/java/example/B.java"), file("version/1.21.1/java/example/A.java")),
                sources().getFiles());
    }

    @Test
    void otherNodesAreIsolated() throws IOException {
        write("node/26.4.1-neoforge/java/Other.java", "unrelated");
        assertTrue(sources().isEmpty());
    }

    @Test
    void removingAnOverrideRevealsTheLowerLayer() throws IOException {
        var files = sources();
        String path = "node/1.21.1-neoforge/java/A.java";
        write("main/java/A.java", "fallback");
        write(path, "override");
        assertEquals(file(path), files.getSingleFile());
        delete(src.resolve(path));
        assertEquals(file("main/java/A.java"), files.getSingleFile());
    }
}
