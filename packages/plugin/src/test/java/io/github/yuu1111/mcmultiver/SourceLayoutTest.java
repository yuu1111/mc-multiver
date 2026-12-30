package io.github.yuu1111.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertThrows;

class SourceLayoutTest {
    @ParameterizedTest
    @ValueSource(strings = {"before/1.21.1/java/X.java", "since/26.4.1/remove.txt", "loader/fabric/java/X.java",
            "main/methods/X.java", "multiver/main/java/X.java", "main/java/mod/Before1211.java",
            "main/java/mod/legacy/X.java", "main/java/mod/v1_20_1/X.java", "main/java/mod/v1_21_1/X.java",
            "main/resources/v1_20_1/config.json", "main/java/mod/XImpl.java", "main/java/mod/XMethods.java"})
    void rejectsUnregisteredOrMisplacedSources(String file, @TempDir Path root) throws IOException {
        Path path = root.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "package mod; class X {}");
        assertThrows(GradleException.class, () -> SourceLayout.validate(root, Set.of("v1_21_1"), Set.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mod.GuiImpl", "mod.v1_21_1.ScreenImpl", "mod.v1_21_1.early.GuiImpl",
            "other.v1_21_1.GuiImpl", "mod.v1_21_1_legacy.GuiImpl", "mod.v1_21_1to26.GuiImpl"})
    void rejectsImplementationOutsideApiConvention(String type) {
        assertThrows(GradleException.class, () -> SourceLayout.implementation("mod.Gui", type));
    }
}
