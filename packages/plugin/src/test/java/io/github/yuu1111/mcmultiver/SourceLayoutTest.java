package io.github.yuu1111.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceLayoutTest {
    private static final Set<String> VERSIONS = Set.of("1.9", "1.10", "1.21.1");

    @TempDir Path project;

    @Test
    void validatesProjectAndRoleRootsWithNumericReleaseBoundaries() throws IOException {
        Path src = project.resolve("src");
        Files.createDirectories(src.resolve("main/access"));
        Files.createDirectories(src.resolve("loader/neoforge/resources/assets/example"));
        Files.createDirectories(src.resolve("test/java"));
        Files.createDirectories(src.resolve("role/client/main/java/example"));
        Files.createDirectories(src.resolve("role/client/since/1.9/loader/forge/methods/example"));
        Path layer = Files.createDirectories(src.resolve("before/1.10/loader/fabric"));
        Files.writeString(layer.resolve("remove.txt"), "java/A.java\n\nresources/assets/a.json\nmethods/b/C.java\n");

        SourceLayout.validate(src, VERSIONS);
        assertEquals(Set.of("java/A.java", "resources/assets/a.json", "methods/b/C.java"),
                SourceLayout.removals(layer.toFile()));
        assertEquals(Set.of(), SourceLayout.removals(layer.getParent().toFile()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"version/1.10", "version-group/shared", "node/1.10-forge", "before/1.9",
            "since/1.11", "loader/farbic", "loader/forge/methods", "main/methods", "main/remove.txt",
            "before/1.10/loader/fabric/loader", "since/1.10/loader/forge/access", "since/1.10/resouces",
            "since/1.10/remove.txt", "role/client/version/1.10", "test/node"})
    void rejectsUnsupportedEntriesEvenWhenEmpty(String entry) throws IOException {
        Path src = project.resolve("src");
        Files.createDirectories(src.resolve(entry));
        GradleException failure = assertThrows(GradleException.class, () -> SourceLayout.validate(src, VERSIONS));
        assertTrue(failure.getMessage().contains(src.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"foo/A.java", "java", "java/A.json", "resources/", "resources//x",
            "resources/../x", "resources/./x", "resources/C:/a", "methods/..\\A.java", "/java/A.java"})
    void rejectsMalformedRemovalWithFileAndLine(String invalid) throws IOException {
        Path root = project.resolve("src/multiver");
        Path layer = Files.createDirectories(root.resolve("since/1.21.1"));
        Files.writeString(layer.resolve("remove.txt"), "resources/file\n\n" + invalid);
        GradleException failure = assertThrows(GradleException.class, () -> SourceLayout.validate(root, VERSIONS));
        assertTrue(failure.getMessage().contains("remove.txt:3"));
    }
}
