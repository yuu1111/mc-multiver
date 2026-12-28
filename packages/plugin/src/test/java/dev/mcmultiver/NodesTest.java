package dev.mcmultiver;

import static dev.mcmultiver.Loader.*;
import static org.junit.jupiter.api.Assertions.*;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;

class NodesTest {
    @Test void selectionFallsBackToFirstAndRespectsOverride() {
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

    @Test void projectNodesCannotShareAProjectAcrossToolchains() {
        var nodes = new Nodes();
        nodes.projectNode("26.4.1", NEOFORGE, "26.4.1.5-beta", ":mods:client", ":mods:server");
        assertEquals("26.4.1-neoforge", nodes.select(null));
        assertThrows(GradleException.class, () ->
                nodes.projectNode("1.21.1", FABRIC, "0.116.19+1.21.1", ":mods:server"));
    }

    @Test void rejectsDuplicateAndUnavailableProfiles() {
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
