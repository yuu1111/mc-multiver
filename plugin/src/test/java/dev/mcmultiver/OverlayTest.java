package dev.mcmultiver;

import static java.nio.file.Files.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OverlayTest {
    @TempDir Path src;

    private void write(String path, String value) throws IOException {
        Path file = src.resolve(path);
        createDirectories(file.getParent());
        writeString(file, value);
    }

    @Test void sharedDirectoriesKeepSiblingsAndResolveEachPathIndependently() throws IOException {
        var nodes = new Nodes();
        nodes.node("1.21.1", Loader.NEOFORGE);
        var target = nodes.targets.get("1.21.1-neoforge");
        var files = ProjectBuilder.builder().build().getObjects().sourceDirectorySet("java", "sources");
        new Overlay(src.toFile(), target).apply(files, "java");
        String name = "/java/example/A.java";
        write("main/java/example/B.java", "sibling");
        write("nodes/26.4.1-neoforge" + name, "other node");
        var layers = List.of("main", "loaders/neoforge", "versions/1.21.1", "nodes/1.21.1-neoforge");
        for (String layer : layers) {
            write(layer + name, layer);
            var selected = new ArrayList<String>();
            for (var file : files) selected.add(readString(file.toPath()));
            assertEquals(2, selected.size());
            assertTrue(selected.containsAll(List.of(layer, "sibling")));
        }
        delete(src.resolve("nodes/1.21.1-neoforge" + name));
        assertTrue(files.contains(src.resolve("versions/1.21.1" + name).toFile()));
    }
}
