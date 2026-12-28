package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.source.GenerateCompat;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.yuu1111.mcmultiver.Loader.NEOFORGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CompatTest {
    @TempDir
    Path root;

    @Test
    void factoriesCompileAgainstOnlyTheSelectedImplementation() throws IOException {
        var nodes = new Nodes();
        nodes.compat("mod.Port", api -> {
            api.bind("1.21.1", NEOFORGE, "mod.Legacy");
            api.bind("26.4.1", NEOFORGE, "mod.Modern");
        });
        nodes.setActive("26.4.1-neoforge");
        var files = root.resolve("generated");
        GenerateCompat.write(files, nodes.bindings("1.21.1-neoforge"));
        var source = Files.writeString(root.resolve("Use.java"), """
                package mod;
                interface Port {}
                final class Legacy implements Port {}
                class Use { Port instance = PortBinding.create(); }
                """);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", root.toString(), source.toString(), files.resolve("mod/PortBinding.java").toString()));
    }

    @Test
    void missingImplementationDoesNotFallBackToAnotherNode() {
        var nodes = new Nodes();
        nodes.compat("mod.Port", api -> api.bind("1.21.1", NEOFORGE, "mod.Old"));
        assertThrows(GradleException.class, () -> nodes.bindings("26.4.1-neoforge"));
    }

    @Test
    void duplicateApiAndDuplicateNodeAreRejected() {
        var nodes = new Nodes();
        nodes.compat("mod.Port", api -> api.bind("1.21.1", NEOFORGE, "mod.Old"));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Port", api -> {
        }));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Other", api -> {
            api.bind("1.21.1", NEOFORGE, "mod.First");
            api.bind("1.21.1", NEOFORGE, "mod.Second");
        }));
    }

    @Test
    void bindingNamesMustBeJavaTypesNotPathsOrExpressions() {
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.compat("../Port", api -> {
        }));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Port",
                api -> api.bind("1.21.1", NEOFORGE, "mod.Factory.make()")));
    }
}
