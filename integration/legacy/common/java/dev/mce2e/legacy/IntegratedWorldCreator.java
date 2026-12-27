package dev.mce2e.legacy;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.mce2e.protocol.BridgeException;
import dev.mce2e.protocol.MainThreadExecutor;
import dev.mce2e.protocol.Protocol;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

final class IntegratedWorldCreator {
    private final Minecraft minecraft;
    private final MainThreadExecutor mainThread;

    IntegratedWorldCreator(Minecraft minecraft) {
        this.minecraft = minecraft;
        this.mainThread = new MainThreadExecutor(minecraft::execute, 120_000L);
    }

    JsonObject create(JsonObject request) {
        if (request.has("dataPacks")) throw invalid("dataPacks");
        String name = string(request, "worldName");
        if (!name.matches("[A-Za-z0-9._-]+") || name.endsWith(".")) {
            throw invalid("worldName");
        }
        String mode = string(request, "gameMode");
        boolean hardcore = mode.equals("HARDCORE");
        GameType gameType = switch (mode) {
            case "SURVIVAL", "HARDCORE" -> GameType.SURVIVAL;
            case "CREATIVE" -> GameType.CREATIVE;
            case "ADVENTURE" -> GameType.ADVENTURE;
            case "SPECTATOR" -> GameType.SPECTATOR;
            default -> throw invalid("gameMode");
        };
        Difficulty difficulty = Difficulty.byName(string(request, "difficulty"));
        if (difficulty == null) {
            throw invalid("difficulty");
        }
        String type = string(request, "worldType");
        ResourceKey<WorldPreset> preset = switch (type) {
            case "NORMAL" -> WorldPresets.NORMAL;
            case "FLAT", "VOID" -> WorldPresets.FLAT;
            case "LARGE_BIOMES" -> WorldPresets.LARGE_BIOMES;
            case "AMPLIFIED" -> WorldPresets.AMPLIFIED;
            default -> throw invalid("worldType");
        };
        long seed = seed(request);
        boolean structures = flag(request, "structures");
        boolean bonusChest = flag(request, "bonusChest");
        boolean allowCheats = flag(request, "allowCheats");
        return mainThread.call(() -> {
            if (!(minecraft.screen instanceof TitleScreen title) || minecraft.level != null
                    || minecraft.getSingleplayerServer() != null) {
                throw BridgeException.conflict("WORLD_NOT_IDLE", "World creation requires an idle title screen");
            }
            WorldOptions options = new WorldOptions(seed, structures, bonusChest);
            Path saves = minecraft.getLevelSource().getBaseDir();
            if (Files.isSymbolicLink(saves)) {
                throw BridgeException.conflict("UNSAFE_SAVE_DIRECTORY", "Refusing a linked saves directory");
            }
            try {
                Files.createDirectory(saves.resolve(name));
            } catch (FileAlreadyExistsException e) {
                throw BridgeException.conflict("WORLD_EXISTS", "World directory already exists");
            } catch (IOException e) {
                throw BridgeException.internal("Cannot reserve a new world directory");
            }
            LevelSettings settings = new LevelSettings(name, gameType, hardcore,
                    hardcore ? Difficulty.HARD : difficulty, allowCheats, new GameRules(), WorldDataConfiguration.DEFAULT);
            minecraft.createWorldOpenFlows().createFreshLevel(name, settings, options,
                    registries -> dimensions(registries, preset, type.equals("VOID")), title);
            if (minecraft.getSingleplayerServer() == null) {
                throw BridgeException.internal("Integrated world creation failed; check the client log");
            }
            JsonObject result = new JsonObject();
            result.addProperty("created", true);
            return result;
        });
    }

    private static WorldDimensions dimensions(RegistryAccess registries, ResourceKey<WorldPreset> preset, boolean empty) {
        WorldDimensions dimensions = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).value().createWorldDimensions();
        if (!empty) {
            return dimensions;
        }
        FlatLevelGeneratorSettings flat = ((FlatLevelSource) dimensions.overworld()).settings();
        FlatLevelGeneratorSettings settings = flat.withBiomeAndLayers(List.of(new FlatLayerInfo(1, Blocks.AIR)),
                flat.structureOverrides(), registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_VOID));
        return dimensions.replaceOverworldGenerator(registries, new FlatLevelSource(settings));
    }

    private static String string(JsonObject request, String key) {
        if (!(request.get(key) instanceof JsonPrimitive value) || !value.isString()) {
            throw invalid(key);
        }
        return value.getAsString();
    }

    private static boolean flag(JsonObject request, String key) {
        if (!(request.get(key) instanceof JsonPrimitive value) || !value.isBoolean()) {
            throw invalid(key);
        }
        return value.getAsBoolean();
    }

    private static long seed(JsonObject request) {
        if (!(request.get("seed") instanceof JsonPrimitive value) || !value.isNumber()) {
            throw invalid("seed");
        }
        try {
            return Long.parseLong(value.getAsString());
        } catch (NumberFormatException e) {
            throw invalid("seed");
        }
    }

    private static BridgeException invalid(String key) {
        return BridgeException.badRequest(Protocol.INVALID_REQUEST, "Invalid or missing world creation field: " + key);
    }
}
