package io.github.yuu1111.mcmultiver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static io.github.yuu1111.mcmultiver.Loader.FABRIC;
import static io.github.yuu1111.mcmultiver.Loader.FORGE;
import static io.github.yuu1111.mcmultiver.Loader.NEOFORGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NodesTest {
    @Test
    void forgeLoaderUsesTheCatalogRatherThanTheArtifactName() {
        var nodes = new Nodes();
        assertEquals(FORGE, nodes.forgeLoader("1.18.2"));
        assertEquals(FORGE, nodes.forgeLoader("1.19.2"));
        assertEquals(NEOFORGE, nodes.forgeLoader("1.20.1"));
        assertEquals(NEOFORGE, nodes.forgeLoader("26.4.1"));
        assertThrows(GradleException.class, () -> nodes.forgeLoader("unknown"));
    }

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
    void existingProjectsInheritTheGeneratedProfileUnlessOverridden() {
        var generated = new Nodes();
        generated.node("26.4.1", NEOFORGE);
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.node("26.4.1", NEOFORGE, List.of()));
        assertThrows(GradleException.class, () -> nodes.node("26.4.1", NEOFORGE, List.of("relative")));
        nodes.node("26.4.1", NEOFORGE, List.of(":client", ":server"));
        assertEquals(generated.registration("26.4.1-neoforge").target(),
                nodes.registration("26.4.1-neoforge").target());
        assertThrows(GradleException.class, () -> nodes.node("1.21.1", FABRIC, List.of(":server")));
        nodes.node("1.21.1", FABRIC, "custom", ":legacy");
        assertEquals("custom", nodes.registration("1.21.1-fabric").target().dependency());
    }

    @Test
    void groupMembershipMustBeUnambiguous() {
        var nodes = new Nodes();
        nodes.versionGroup("mc1201To1211", List.of("1.20.1", "1.21.1"));
        assertThrows(GradleException.class, () -> nodes.versionGroup("mc1201To1211", List.of("26.4.1")));
        assertThrows(GradleException.class, () -> nodes.versionGroup("other", List.of("26.4.1", "1.21.1")));
        nodes.versionGroup("other", List.of("26.4.1"));
        assertThrows(GradleException.class, () -> nodes.versionSubgroup("subset", "mc1201To1211", List.of("1.20.1", "26.4.1")));
        nodes.versionSubgroup("subset", "mc1201To1211", List.of("1.20.1"));
        assertThrows(GradleException.class, () -> nodes.versionSubgroup("duplicate", "mc1201To1211", List.of("1.20.1")));
        assertThrows(GradleException.class, () -> nodes.versionGroup("subset", List.of("1.19.2")));
        assertThrows(GradleException.class, () -> nodes.versionGroup("../escape", List.of("1.19.1")));
    }

    @Test
    void roleAssignmentsRequireDistinctNamesAndExplicitProjects() {
        var nodes = new Nodes();
        for (var roles : List.of(List.<String>of(), List.of("common", "common"), List.of("../main"))) {
            assertThrows(GradleException.class, () -> nodes.node("1.21.1", FABRIC, Map.of(":a", roles)));
        }
        nodes.node("1.21.1", FABRIC, Map.of(":a", List.of("common")));
        assertThrows(GradleException.class, () -> nodes.node("26.4.1", NEOFORGE, List.of(":a")));
    }

    @Test
    void roleSourcesRequireDistinctRolesAndRootRelativePaths() {
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.roleSource("../bad", "client"));
        for (String path : List.of(" ", "/absolute", "C:\\outside", "src/../../escape", "..\\escape")) {
            assertThrows(GradleException.class, () -> nodes.roleSource("client", path), path);
        }
        nodes.roleSource("client", "client");
        assertThrows(GradleException.class, () -> nodes.roleSource("client", "other"));
    }

    @Test
    void explicitSourcesRequireAnAssignedRoleAndExistingDirectory(@TempDir Path root) throws IOException {
        var nodes = new Nodes();
        nodes.roleSource("server", "server");
        java.nio.file.Files.createDirectory(root.resolve("server"));
        nodes.node("1.21.1", FABRIC, Map.of(":client", List.of("client")));
        assertThrows(GradleException.class, () -> nodes.validateRoleSources(root));
        nodes.node("26.4.1", FABRIC, Map.of(":server", List.of("server")));
        nodes.validateRoleSources(root);
        nodes.roleSource("client", "missing");
        assertThrows(GradleException.class, () -> nodes.validateRoleSources(root));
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
        var old = nodes.registration("1.21.1-fabric");
        assertEquals(":1.21.1-fabric", old.sourceProject());
        assertEquals(":mods:fabric", nodes.reference(old.target()).sourceProject());
    }

    @Test
    void referenceGroupLimitsOnlyMembersAndPrefersTheirLoaderAtTheLatestRegisteredVersion() {
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.referenceGroup("mc1201To12111"));
        nodes.versionGroup("mc1201To12111", List.of("1.21.11", "1.21.1", "1.20.1"));
        nodes.node("1.20.1", FABRIC);
        nodes.node("1.21.1", NEOFORGE);
        nodes.node("26.4.1", FABRIC);
        var old = nodes.registration("1.20.1-fabric").target();
        assertEquals(":26.4.1-fabric", nodes.reference(old).sourceProject());
        nodes.referenceGroup("mc1201To12111");
        assertEquals(":1.21.1-neoforge", nodes.reference(old).sourceProject());
        nodes.node("1.21.1", FABRIC);
        assertEquals(":1.21.1-fabric", nodes.reference(old).sourceProject());
        var current = nodes.registration("26.4.1-fabric").target();
        assertEquals(current, nodes.reference(current).target());
    }

    @Test
    void failedRegistrationReservesNeitherNodeNorProjects() {
        var nodes = new Nodes();
        assertThrows(GradleException.class, () -> nodes.node("1.21.1", NEOFORGE, "21.1.269", ":a", ":a"));
        nodes.node("1.21.1", NEOFORGE, "21.1.269", ":a");
        assertEquals("1.21.1-neoforge", nodes.select(null));
    }

    @Test
    void sharedImplementationsAreNotForeign() {
        var nodes = new Nodes();
        nodes.node("1.21.1", NEOFORGE);
        nodes.node("26.4.1", NEOFORGE);
        nodes.compat("mod.Api", api -> {
            api.bind("1.21.1", NEOFORGE, "mod.Legacy");
            api.bind("26.4.1", NEOFORGE, "mod.Modern");
        });
        nodes.compat("mod.Common", api -> {
            api.bind("1.21.1", NEOFORGE, "mod.Shared");
            api.bind("26.4.1", NEOFORGE, "mod.Shared");
        });
        var target = nodes.registration("1.21.1-neoforge").target();
        assertEquals(Set.of("mod.Modern"), nodes.foreignImplementations(target));
    }

    @Test
    void legacyNeoForgeUsesTheNeoForgedDistributionAndJava17() {
        var nodes = new Nodes();
        nodes.node("1.20.1", NEOFORGE);
        nodes.node("1.20.1", FABRIC, List.of(":fabric"));
        var neo = nodes.registration("1.20.1-neoforge").target();
        var fabric = nodes.registration("1.20.1-fabric").target();
        assertEquals(61, neo.profile().classMajor());
        assertEquals("1.20.1-47.1.106", neo.dependency());
        assertEquals("0.92.13+1.20.1", fabric.dependency());
        assertEquals(17, fabric.javaVersion());
    }

    @Test
    void forgeUsesItsOwnDistributionButReferencesNeoForgeRatherThanFabric() {
        var nodes = new Nodes();
        nodes.node("1.19.2", FORGE);
        nodes.node("1.19.2", FABRIC);
        nodes.node("1.20.1", FABRIC);
        nodes.node("1.20.1", NEOFORGE);
        var forge = nodes.registration("1.19.2-forge").target();
        var fabric = nodes.registration("1.19.2-fabric").target();
        assertEquals(61, forge.profile().classMajor());
        assertEquals("1.19.2-43.5.0", forge.dependency());
        assertEquals("0.77.0+1.19.2", fabric.dependency());
        assertEquals(17, fabric.javaVersion());
        assertEquals(":1.20.1-neoforge", nodes.reference(forge).sourceProject());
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
        assertThrows(GradleException.class, () -> nodes.node("1.19.2", NEOFORGE));
        assertThrows(GradleException.class, () -> nodes.node("1.20.1", FORGE));
    }
}
