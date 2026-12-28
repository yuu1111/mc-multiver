package io.github.yuu1111.mcmultiver;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;

import static io.github.yuu1111.mcmultiver.Loader.FABRIC;
import static io.github.yuu1111.mcmultiver.Loader.NEOFORGE;
import static org.junit.jupiter.api.Assertions.*;

class NodesTest {
    @Test
    void selectionFallsBackToFirstAndRespectsOverride() {
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.select(null));
        nodes.node("1.21.1", NEOFORGE);
        nodes.node("26.4.1", NEOFORGE);
        assertEquals("1.21.1-neoforge", nodes.select(null));
        nodes.setActive("26.4.1-neoforge");
        assertEquals("26.4.1-neoforge", nodes.select(null));
        assertEquals("1.21.1-neoforge", nodes.select("1.21.1-neoforge"));
        assertThrows(GradleException.class, () -> nodes.select("other"));
    }

    @Test
    void nodesCannotShareAProjectAcrossToolchains() {
        var nodes = new Nodes();
        nodes.node("26.4.1", NEOFORGE, "26.4.1.5-beta", ":mods:client", ":mods:server");
        assertEquals("26.4.1-neoforge", nodes.select(null));
        assertThrows(GradleException.class, () ->
                nodes.node("1.21.1", FABRIC, "0.116.19+1.21.1", ":mods:server"));
    }

    @Test
    void referenceUsesLatestRealSourceProjectOfTheSameLoader() {
        var nodes = new Nodes();
        nodes.node("1.21.1", FABRIC);
        nodes.node("26.4.1", NEOFORGE);
        nodes.node("26.4.1", FABRIC, "0.170.1+26.4.1", ":mods:fabric", ":mods:other");
        var old = nodes.targets.get("1.21.1-fabric");
        assertEquals(":1.21.1-fabric", nodes.sourceProject(old));
        assertEquals(":mods:fabric", nodes.sourceProject(nodes.reference(old)));
        assertThrows(GradleException.class, () -> nodes.node("1.21.1", NEOFORGE, "21.1.269", ":a", ":a"));
        assertFalse(nodes.targets.containsKey("1.21.1-neoforge"));
    }

    @Test
    void rejectsDuplicateAndUnavailableProfiles() {
        var nodes = new Nodes();
        nodes.node("1.21.1", NEOFORGE);
        assertThrows(GradleException.class, () -> nodes.node("1.21.1", NEOFORGE));
        nodes.node("1.21.1", FABRIC);
        nodes.node("26.4.1", FABRIC);
        assertEquals("1.21.1-fabric", nodes.select("1.21.1-fabric"));
        assertThrows(GradleException.class, () -> nodes.node("26.4.1", FABRIC));
        assertThrows(GradleException.class, () -> nodes.node("unknown", NEOFORGE));
    }
}
