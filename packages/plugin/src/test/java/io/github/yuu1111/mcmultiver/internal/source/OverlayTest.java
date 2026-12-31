package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.SourceLayout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OverlayTest {
    private final SourceLayout.Layout layout = SourceLayout.Layout.of("mod", Set.of());

    @TempDir
    Path root;

    private void source(String file) throws IOException {
        Path path = root.resolve(file);
        Files.createDirectories(path.getParent());
        Files.createFile(path);
    }

    @Test
    void rejectsAmbiguousRolesAndMissingMethodTargets() throws IOException {
        source("a/main/java/mod/v1_21_1/XMethods.java");
        var roles = List.of(root.resolve("a"), root.resolve("b"));
        var modules = List.of("v1_21_1");
        assertThrows(GradleException.class, () -> new Overlay(layout, roles, modules, Set.of()));
        source("a/main/java/mod/X.java");
        source("b/main/java/mod/X.java");
        assertThrows(GradleException.class, () -> new Overlay(layout, roles, modules, Set.of()));
    }

    @Test
    void onlyBoundImplementationSurvivesEvenWhenBothModulesSupplyOtherFiles() throws IOException {
        source("main/java/mod/v1_21_1/XImpl.java");
        source("main/java/mod/v1_20_1/XImpl.java");
        source("main/java/mod/v1_20_1/XImplMethods.java");
        var modules = List.of("v1_20_1", "v1_21_1");
        var selection = new Overlay(layout, List.of(root), modules, Set.of("mod.v1_21_1.XImpl"));
        assertEquals(Set.of("java/mod/v1_21_1/XImpl.java"), selection.files().keySet());
        assertEquals(2, selection.files().values().iterator().next().size());
        assertThrows(GradleException.class, () -> new Overlay(layout, List.of(root), modules, Set.of("mod.v1_21_1.YImpl")));
    }
}
