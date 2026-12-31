package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ForgeNamesTest {
    @Test
    void followsAdjacentMovesOnlyToTheTargetSnapshot(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("client_mappings.txt"), "net.minecraft.world.level.levelgen.FlatLevelSource -> byy:\n");
        Files.writeString(root.resolve("server_mappings.txt"), "");
        Files.writeString(root.resolve("joined.tsrg"), "byy net/minecraft/world/gen/FlatChunkGenerator\n");
        var forge110 = ForgeNames.read(root, "1.10.2");
        assertEquals("net.minecraft.world.gen.ChunkProviderFlat", forge110.get("net.minecraft.world.level.levelgen.FlatLevelSource"));
        assertEquals("net.minecraft.util.math.Vec4b", forge110.get("net.minecraft.world.storage.MapDecoration"));
        var names = ForgeNames.read(root, "1.11.2");
        assertNull(names.get("net.minecraft.world.storage.MapDecoration"));
        assertEquals("net.minecraft.world.gen.ChunkProviderFlat", names.get("net.minecraft.world.level.levelgen.FlatLevelSource"));
        assertEquals("net.minecraft.world.gen.ChunkProviderFlat", names.get("net.minecraft.world.gen.ChunkGeneratorFlat"));
        assertEquals("net.minecraft.world.gen.ChunkGeneratorFlat",
                ForgeNames.read(root, "1.12.2").get("net.minecraft.world.level.levelgen.FlatLevelSource"));
    }

    @Test
    void joinsSnapshotByOwnerAndObfuscatedSignature(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("client_mappings.txt"), """
                game.Key -> a:
                    java.lang.String path -> b
                    java.lang.String getPath() -> a
                    java.lang.String getPath(game.Key) -> a
                """);
        Files.writeString(root.resolve("server_mappings.txt"), """
                game.Server -> b:
                    game.Key key() -> a
                """);
        Files.writeString(root.resolve("joined.tsrg"), "a old/Key\n\tb field_1_b\n"
                + "\ta ()Ljava/lang/String; func_2_a\n\ta (La;)Ljava/lang/String; func_3_a\n"
                + "b old/Server\n\ta ()La; func_4_a\n");
        Files.writeString(root.resolve("methods.csv"), "func_2_a,name,2,\nfunc_4_a,id,2,\n");
        Files.writeString(root.resolve("fields.csv"), "field_1_b,value,2,\n");
        RenameMap map = new RenameMap(ForgeNames.rows(root, "1.14.4"));
        assertEquals("old/Key", map.type("game/Key"));
        assertEquals("value", map.member("game/Key", "path", "Ljava/lang/String;"));
        assertEquals("name", map.member("game/Key", "getPath", "()Ljava/lang/String;"));
        assertEquals("func_3_a", map.member("game/Key", "getPath", "(Lgame/Key;)Ljava/lang/String;"));
        assertEquals("id", map.member("game/Server", "key", "()Lgame/Key;"));
    }
}
