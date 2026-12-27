package dev.mce2e.legacy;

import com.google.gson.JsonObject;
import dev.mce2e.protocol.Api;
import dev.mce2e.protocol.BridgeException;
import dev.mce2e.protocol.BridgeHttpServer;
import dev.mce2e.protocol.BridgeSettings;
import dev.mce2e.protocol.GameEvents;
import dev.mce2e.protocol.MainThreadExecutor;
import dev.mce2e.protocol.Protocol;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;

final class IntegratedBridge {
    private static final Map<String, GameRules.Key<GameRules.BooleanValue>> RULES = Map.of(
            "spawn_mobs", GameRules.RULE_DOMOBSPAWNING, "advance_weather", GameRules.RULE_WEATHER_CYCLE,
            "advance_time", GameRules.RULE_DAYLIGHT, "mob_griefing", GameRules.RULE_MOBGRIEFING,
            "keep_inventory", GameRules.RULE_KEEPINVENTORY);

    static void start(Path gameDir, String id, String version, MinecraftServer server) throws IOException {
        var settings = BridgeSettings.fromEnvironment("server", Protocol.ENV_SERVER_PREFIX,
                gameDir.resolve(Protocol.SERVER_DISCOVERY_FILE));
        var bridge = new BridgeHttpServer(settings, id, version);
        var thread = new MainThreadExecutor(server::execute, Protocol.SERVER_TIMEOUT_MS);
        bridge.register("GET", "/state", request -> thread.call(() -> state(server)));
        bridge.register("POST", "/fixture/apply", request -> thread.call(() -> apply(server, request)));
        bridge.register("POST", "/command", request -> thread.call(() -> executeCommand(server, request.get("command").getAsString())));
        bridge.register("POST", "/read", request -> thread.call(() -> {
            if (!"gametest".equals(request.get("target").getAsString()) || request.size() != 1) {
                throw invalid("Expected gametest read without projection options");
            }
            var tests = GameTestRegistry.getAllTestFunctions().stream().map(TestFunction::testName).sorted().toList();
            return Map.of("success", true, "truncated", false, "state", Map.of("matches", tests.size(), "tests", tests));
        }));
        GameEvents.register(bridge, false);
        try {
            bridge.start();
        } catch (IOException e) {
            bridge.stop();
            throw e;
        }
    }

    private static JsonObject state(MinecraftServer server) {
        var data = server.getWorldData();
        var options = data.worldGenOptions();
        var state = new JsonObject();
        state.addProperty("seed", options.seed());
        state.addProperty("generateStructures", options.generateStructures());
        state.addProperty("bonusChest", options.generateBonusChest());
        state.addProperty("hardcore", data.isHardcore());
        state.addProperty("difficulty", data.getDifficulty().getSerializedName());
        state.addProperty("allowCommands", data.isAllowCommands());
        state.addProperty("defaultGameMode", data.getGameType().getName());
        state.addProperty("tickFrozen", server.tickRateManager().isFrozen());
        var rules = new JsonObject();
        RULES.forEach((name, key) -> rules.addProperty(name, Boolean.toString(server.getGameRules().getBoolean(key))));
        state.add("gameRules", rules);
        var players = new com.google.gson.JsonArray();
        for (var player : server.getPlayerList().getPlayers()) {
            var item = new JsonObject();
            item.addProperty("name", player.getGameProfile().getName());
            item.addProperty("x", player.getX());
            item.addProperty("y", player.getY());
            item.addProperty("z", player.getZ());
            item.addProperty("yaw", player.getYRot());
            item.addProperty("pitch", player.getXRot());
            item.addProperty("gameMode", player.gameMode.getGameModeForPlayer().getName());
            item.addProperty("selectedSlot", player.getInventory().selected);
            players.add(item);
        }
        state.add("players", players);
        return state;
    }

    private static Map<String, Boolean> apply(MinecraftServer server, JsonObject request) {
        if (!Set.of("difficulty", "allowCommands", "defaultGameMode", "commands", "tickFreeze", "gamerules", "player")
                .containsAll(request.keySet())) throw invalid("Unsupported legacy fixture fields");
        var current = state(server);
        for (String key : List.of("difficulty", "defaultGameMode", "allowCommands")) {
            if (request.has(key) && !request.get(key).equals(current.get(key))) throw invalid("Cannot change " + key);
        }
        if (request.has("gamerules")) {
            request.getAsJsonObject("gamerules").entrySet().forEach(entry -> {
                var key = RULES.get(entry.getKey());
                String value = entry.getValue().getAsString();
                if (key == null || !Set.of("true", "false").contains(value)) throw invalid("Invalid rule " + entry.getKey());
                server.getGameRules().getRule(key).set(Boolean.parseBoolean(value), server);
            });
        }
        if (request.has("commands")) {
            for (var command : request.getAsJsonArray("commands")) {
                var result = executeCommand(server, command.getAsString());
                if (!result.success()) throw invalid("Command failed: " + result.output());
            }
        }
        if (request.has("player")) {
            var player = server.getPlayerList().getPlayers().getFirst();
            var input = request.getAsJsonObject("player");
            if (!Set.of("gameMode", "position", "rotation", "clearInventory", "selectedSlot").containsAll(input.keySet())) {
                throw invalid("Unsupported player fields");
            }
            if (input.has("gameMode") && !player.gameMode.getGameModeForPlayer().getName().equals(input.get("gameMode").getAsString())) {
                throw invalid("Cannot change game mode");
            }
            if (input.has("clearInventory") && input.get("clearInventory").getAsBoolean()) player.getInventory().clearContent();
            if (input.has("selectedSlot")) {
                int slot = input.get("selectedSlot").getAsInt();
                if (slot < 0 || slot > 8) throw invalid("Invalid selectedSlot");
                player.getInventory().selected = slot;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(slot));
            }
            var pos = input.getAsJsonObject("position");
            var rot = input.getAsJsonObject("rotation");
            if (pos != null || rot != null) player.teleportTo(player.serverLevel(),
                    pos == null ? player.getX() : pos.get("x").getAsDouble(),
                    pos == null ? player.getY() : pos.get("y").getAsDouble(),
                    pos == null ? player.getZ() : pos.get("z").getAsDouble(),
                    rot == null ? player.getYRot() : rot.get("yaw").getAsFloat(),
                    rot == null ? player.getXRot() : rot.get("pitch").getAsFloat());
        }
        if (request.has("tickFreeze")) server.tickRateManager().setFrozen(request.get("tickFreeze").getAsBoolean());
        return Map.of("applied", true);
    }

    private static BridgeException invalid(String message) {
        return BridgeException.badRequest(Protocol.INVALID_REQUEST, message);
    }

    private static Api.CommandResult executeCommand(MinecraftServer server, String command) {
        List<String> output = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean success = new AtomicBoolean(false);
        AtomicInteger result = new AtomicInteger(0);
        CommandSourceStack base = server.createCommandSourceStack();
        if (base == null) {
            throw BridgeException.conflict(Protocol.NO_SERVER, "Server command source is not available");
        }
        CommandSource collector = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = base.withSource(collector)
                .withCallback((ok, value) -> {
                    success.set(ok);
                    result.set(value);
                });
        server.getCommands().performPrefixedCommand(source, command);
        return new Api.CommandResult(success.get(), result.get(), List.copyOf(output));
    }
}
