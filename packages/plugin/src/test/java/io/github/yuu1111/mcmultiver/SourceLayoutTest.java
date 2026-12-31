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
    private final SourceLayout.Layout layout = SourceLayout.Layout.of("mod", Set.of("v1_21_1_fabric"));

    @ParameterizedTest
    @ValueSource(strings = {"mod/game/server", "mod/game/v1_21_1", "mod/v1_21_1_fabric", "mod/v1_21_1_tests",
            "mod/v1_21_1/fabric/forge", "mod/v1_21_1/v1_21_1", "mod/v1_21_1/tests", "mod/v1_21_1/forge"})
    void rejectsInvalidVariantsEvenWhenThePackageMatches(String pkg, @TempDir Path root) throws IOException {
        Path file = root.resolve("main/java/" + pkg + "/X.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "package " + pkg.replace('/', '.') + "; class X {}");
        assertThrows(GradleException.class, () -> SourceLayout.validate(root,
                Set.of("v1_21_1", "v1_21_1_fabric"), Set.of(), layout));
    }

    @ParameterizedTest
    @ValueSource(strings = {"before/1.21.1/java/X.java", "since/26.4.1/remove.txt", "loader/fabric/java/X.java",
            "main/methods/X.java", "multiver/main/java/X.java", "main/java/mod/Before1211.java",
            "main/java/mod/legacy/X.java", "main/java/mod/v1_20_1/X.java", "main/java/mod/v1_21_1/X.java",
            "main/resources/v1_20_1/config.json", "main/java/mod/common/XImpl.java", "main/java/mod/common/XMethods.java"})
    void rejectsUnregisteredOrMisplacedSources(String file, @TempDir Path root) throws IOException {
        Path path = root.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "package mod; class X {}");
        assertThrows(GradleException.class, () -> SourceLayout.validate(root, Set.of("v1_21_1"), Set.of(), layout));
    }

    @ParameterizedTest
    @ValueSource(strings = {"v1_10_2_fabric", "v1_10_2_neoforge", "v1_20_1_forge", "v26_4_1_forge"})
    void rejectsLoaderSelectorsNotDistributedForTheirSourceVersion(String module) {
        assertThrows(GradleException.class, () -> SourceLayout.version(module));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mod.GuiImpl", "mod.v1_21_1.ScreenImpl", "mod.v1_21_1.early.GuiImpl",
            "other.v1_21_1.GuiImpl", "mod.v1_21_1_legacy.GuiImpl", "mod.v1_21_1to26.GuiImpl"})
    void rejectsImplementationOutsideApiConvention(String type) {
        assertThrows(GradleException.class, () -> SourceLayout.implementation("mod.Gui", type));
    }
}
