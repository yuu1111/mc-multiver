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
        return tree("java", roles);
    }

    private SourceDirectorySet tree(String kind, String... roles) {
        var target = NodeTarget.forVersion("1.21.1", Loader.NEOFORGE);
        var files = ProjectBuilder.builder().build().getObjects().sourceDirectorySet("java", "sources");
        var roots = roles.length == 0 ? List.of(src.toFile())
                : List.of(roles).stream().map(role -> file("role/" + role)).toList();
        new Overlay(roots, target, List.of("subset", "legacy")).apply(files, kind);
        return files;
    }

    private File file(String name) {
        return src.resolve(name).toFile();
    }

    @Test
    void moreSpecificLayersWinAtTheSamePath() throws IOException {
        var files = sources();
        for (String layer : List.of("main", "loader/neoforge", "version-group/legacy",
                "version-group/legacy/loader/neoforge", "version-group/subset", "version-group/subset/loader/neoforge",
                "version/1.21.1", "node/1.21.1-neoforge")) {
            String path = layer + "/java/example/A.java";
            write(path, layer);
            assertEquals(Set.of(file(path)), files.getFiles(), layer);
        }
    }

    @Test
    void higherFileShadowsMethodsButEqualPriorityIsAmbiguous() throws IOException {
        write("main/java/A.java", "base");
        write("version-group/legacy/methods/A.java", "partial");
        var methods = tree("methods");
        assertEquals(file("version-group/legacy/methods/A.java"), methods.getSingleFile());
        write("version-group/subset/methods/A.java", "more specific");
        assertEquals(file("version-group/subset/methods/A.java"), methods.getSingleFile());
        write("version/1.21.1/java/A.java", "full");
        assertTrue(methods.isEmpty());
        write("version/1.21.1/methods/A.java", "conflict");
        assertThrows(GradleException.class, methods::getFiles);
    }

    @Test
    void forgeResourcesPreferForgeWithinEachLayerAndFallBackToNeoForge() throws IOException {
        var files = ProjectBuilder.builder().build().getObjects().sourceDirectorySet("resources", "resources");
        var target = NodeTarget.forVersion("1.19.2", Loader.FORGE);
        new Overlay(List.of(src.toFile()), target, List.of("legacy")).apply(files, "resources");
        for (String layer : List.of("loader/neoforge", "loader/forge", "version-group/legacy",
                "version-group/legacy/loader/neoforge", "version-group/legacy/loader/forge")) {
            String path = layer + "/resources/META-INF/mods.toml";
            write(path, layer);
            assertEquals(file(path), files.getSingleFile());
        }
    }

    @Test
    void methodsCannotModifyAnotherRole() throws IOException {
        write("role/shared/main/java/A.java", "base");
        write("role/client/version/1.21.1/methods/A.java", "wrong role");
        assertThrows(GradleException.class, () -> tree("methods", "shared", "client").getFiles());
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
