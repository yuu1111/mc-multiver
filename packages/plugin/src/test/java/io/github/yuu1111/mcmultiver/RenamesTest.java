package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenamesTest {
    @Test
    void upgradesThroughTheCatalogInChronologicalOrder() {
        var rules = new Renames();
        var upgrade = new RenameMap(rules.rows("26.4.1", "1.20.1"));
        String owner = "net/minecraft/client/renderer/LevelRenderer";
        String descriptor = "()Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher;";
        assertEquals("sectionRenderDispatcher", upgrade.member(owner, "getChunkRenderDispatcher", descriptor));
        assertEquals("()Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;", upgrade.descriptor(descriptor));
    }

    @Test
    void inversesUseTheOldOwnerAndDescriptorEvenWhenTypesAreDeclaredLast() {
        var rules = new Renames();
        rules.since("30.0", b -> b.type("api.Before", "api.Old"));
        rules.since("30.1", b -> {
            b.method("api.New#read", "load", "([[Lapi/Item;)Lapi/New;");
            b.method("api.New#read", "count", "()I");
            b.field("api.New#data", "items", "[Lapi/Item;");
            b.type("api.Old", "api.New");
            b.type("api.Value", "api.Item");
        });
        rules.since("30.2", b -> b.type("api.New", "api.After"));
        var upgrade = new RenameMap(rules.rows("30.1", "30.0"));
        assertEquals("api/New", upgrade.type("api/Old"));
        assertEquals("api/Before", upgrade.type("api/Before"));
        assertEquals("load", upgrade.member("api/Old", "read", "([[Lapi/Value;)Lapi/Old;"));
        assertEquals("count", upgrade.member("api/Old", "read", "()I"));
        assertEquals("items", upgrade.member("api/Old", "data", "[Lapi/Value;"));
        var downgrade = new RenameMap(rules.rows("30.0", "30.1"));
        assertEquals("read", downgrade.member("api/New", "load", "([[Lapi/Item;)Lapi/New;"));
        assertTrue(rules.rows("30.1", "30.1").isEmpty());
    }

    @Test
    void rejectsAmbiguousInversesOnlyWhenCrossingThatBoundaryForwards() {
        var rules = new Renames();
        rules.since("30.1", b -> {
            b.type("api.Old", "api.First");
            b.type("api.Old", "api.Second");
        });
        rules.since("30.2", b -> {
            b.method("api.First#read", "load", "()I");
            b.method("api.First#read", "fetch", "()I");
        });
        assertEquals(4, rules.rows("30.0", "30.2").size());
        var type = assertThrows(IllegalArgumentException.class, () -> rules.rows("30.1", "30.0"));
        assertTrue(type.getMessage().contains("api.Old"));
        var method = assertThrows(IllegalArgumentException.class, () -> rules.rows("30.2", "30.1"));
        assertTrue(method.getMessage().contains("read"));
    }
}
