package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.source.GenerateCompat;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static io.github.yuu1111.mcmultiver.Loader.NEOFORGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CompatTest {
    @TempDir
    Path root;

    @Test
    void groupAndVersionCoverOnlyTheirRegisteredLoaders() {
        var nodes = new Nodes();
        nodes.versionGroup("mc1182To1211", List.of("1.18.2", "1.19.2", "1.20.1", "1.21.1"));
        nodes.versionSubgroup("mc1182To1201", "mc1182To1211", List.of("1.18.2", "1.19.2", "1.20.1"));
        nodes.versionSubgroup("mc1182To1192", "mc1182To1201", List.of("1.18.2", "1.19.2"));
        nodes.node("1.18.2", Loader.FORGE);
        nodes.node("1.19.2", Loader.FABRIC);
        nodes.node("1.20.1", NEOFORGE);
        nodes.node("1.20.1", Loader.FABRIC);
        nodes.node("1.21.1", Loader.FABRIC);
        nodes.compat("mod.Port", api -> {
            api.bindGroup("mc1182To1192", "mod.Early");
            api.bindVersion("1.20.1", "mod.Middle");
            api.bind("1.21.1", Loader.FABRIC, "mod.Recent");
        });
        nodes.compat("mod.Engine", api -> api.bindGroup("mc1182To1211", "mod.Shared"));
        assertEquals("mod.Shared", nodes.bindings("1.18.2-forge").get("mod.Engine"));
        assertEquals("mod.Early", nodes.bindings("1.18.2-forge").get("mod.Port"));
        assertEquals("mod.Early", nodes.bindings("1.19.2-fabric").get("mod.Port"));
        assertEquals("mod.Middle", nodes.bindings("1.20.1-neoforge").get("mod.Port"));
        assertEquals("mod.Middle", nodes.bindings("1.20.1-fabric").get("mod.Port"));
        assertEquals("mod.Recent", nodes.bindings("1.21.1-fabric").get("mod.Port"));
        assertThrows(GradleException.class, () -> nodes.bindings("1.18.2-fabric"));
    }

    @Test
    void unmatchedAndOverlappingSelectorsFail() {
        var nodes = new Nodes();
        nodes.node("1.21.1", NEOFORGE);
        nodes.versionGroup("mc1211", List.of("1.21.1"));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Unknown",
                api -> api.bindGroup("other", "mod.Old")));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Absent",
                api -> api.bindVersion("1.20.1", "mod.Old")));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Overlap", api -> {
            api.bindGroup("mc1211", "mod.Old");
            api.bindVersion("1.21.1", "mod.New");
        }));
        assertThrows(GradleException.class, () -> nodes.compat("mod.Mixed", api -> {
            api.bind("1.21.1", NEOFORGE, "mod.Old");
            api.bindGroup("mc1211", "mod.New");
        }));
    }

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
