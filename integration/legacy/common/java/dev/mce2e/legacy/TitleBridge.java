package dev.mce2e.legacy;

import com.google.gson.JsonObject;
import dev.mce2e.legacy.mixin.HandHeights;
import dev.mce2e.legacy.mixin.Hud;
import dev.mce2e.legacy.mixin.TitleFade;
import dev.mce2e.legacy.mixin.Toasts;
import dev.mce2e.protocol.Api;
import dev.mce2e.protocol.BridgeException;
import dev.mce2e.protocol.BridgeHttpServer;
import dev.mce2e.protocol.BridgeSettings;
import dev.mce2e.protocol.MainThreadExecutor;
import dev.mce2e.protocol.Protocol;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class TitleBridge {
    public static void start(Path gameDir, String modId, String version) {
        var settings = BridgeSettings.fromEnvironment("client", Protocol.ENV_CLIENT_PREFIX,
                gameDir.resolve(Protocol.CLIENT_DISCOVERY_FILE));
        var bridge = new BridgeHttpServer(settings, modId, version);
        var thread = new MainThreadExecutor(task -> Minecraft.getInstance().execute(task), Protocol.CLIENT_TIMEOUT_MS);
        bridge.register("GET", "/state", request -> thread.call(() -> state(Minecraft.getInstance())));
        bridge.register("GET", "/screen", request -> thread.call(() -> snapshot(Minecraft.getInstance().screen)));
        bridge.register("POST", "/screenshot", FrameCapture::capture);
        bridge.register("POST", "/world/create", request -> {
            var client = Minecraft.getInstance();
            var result = new IntegratedWorldCreator(client).create(request);
            IntegratedBridge.start(gameDir, modId, version, client.getSingleplayerServer());
            return result;
        });
        bridge.register("POST", "/toasts/clear", request -> thread.call(() -> {
            Minecraft.getInstance().getToasts().clear();
            return Map.of("cleared", true);
        }));
        bridge.register("POST", "/hud/vignette/settle", request -> thread.call(() -> {
            var client = Minecraft.getInstance();
            if (client.level == null || client.player == null) return Map.of("settled", false);
            var level = client.level;
            int light = level.getMaxLocalRawBrightness(BlockPos.containing(client.player.getEyePosition()));
            client.gui.vignetteBrightness = 1 - LightTexture.getBrightness(level.dimensionType(), light);
            return Map.of("settled", true, "vignetteBrightness", client.gui.vignetteBrightness);
        }));
        bridge.register("POST", "/quit", request -> thread.call(() -> {
            Minecraft.getInstance().stop();
            return Map.of("stopping", true);
        }));
        try {
            int port = bridge.start();
            System.out.println("mc-e2e legacy client bridge listening on " + Protocol.HOST + ":" + port);
        } catch (IOException e) {
            bridge.stop();
            throw new UncheckedIOException(e);
        }
    }

    private static JsonObject state(Minecraft client) {
        var state = new JsonObject();
        var screen = client.screen;
        var overlay = client.getOverlay();
        state.addProperty("inWorld", client.level != null);
        state.addProperty("screen", screen == null ? null : screen.getClass().getSimpleName());
        state.addProperty("overlay", overlay == null ? null : overlay.getClass().getSimpleName());
        if (screen instanceof TitleScreen title) {
            state.addProperty("titleFadeComplete", !((TitleFade) title).mce2e$isFading());
        }
        state.addProperty("integratedServer", client.getSingleplayerServer() != null);
        if (client.player != null && client.level != null) {
            var player = client.player;
            state.addProperty("playerX", player.getX());
            state.addProperty("playerY", player.getY());
            state.addProperty("playerZ", player.getZ());
            state.addProperty("yaw", player.getYRot());
            state.addProperty("pitch", player.getXRot());
            int diameter = client.options.getEffectiveRenderDistance() * 2 + 1;
            state.addProperty("chunksLoaded", client.level.getChunkSource().getLoadedChunksCount() >= diameter * diameter);
            var dispatcher = client.levelRenderer.getSectionRenderDispatcher();
            state.addProperty("sectionQueueEmpty", dispatcher == null || dispatcher.isQueueEmpty());
            state.addProperty("playerSectionCompiled", client.levelRenderer.isSectionCompiled(player.blockPosition()));
            var hands = (HandHeights) client.gameRenderer.itemInHandRenderer;
            state.addProperty("firstPersonSettled", hands.mce2e$mainHandHeight() >= .999F
                    && hands.mce2e$oMainHandHeight() >= .999F && hands.mce2e$offHandHeight() >= .999F
                    && hands.mce2e$oOffHandHeight() >= .999F && !player.swinging
                    && player.getAttackStrengthScale(1) >= .999F && ((Hud) client.gui).mce2e$toolHighlightTimer() <= 0);
            var toasts = (Toasts) client.getToasts();
            state.addProperty("notificationsClear", toasts.mce2e$visible().isEmpty() && toasts.mce2e$queued().isEmpty());
        }
        return state;
    }

    private static Api.ScreenSnapshot snapshot(Screen screen) {
        if (screen == null) throw BridgeException.conflict(Protocol.NO_SCREEN, "No open screen");
        return new Api.ScreenSnapshot(screen.getClass().getSimpleName(), screen.getTitle().getString(),
                screen.width, screen.height, node(screen, "screen"));
    }

    private static Api.UiNode node(GuiEventListener element, String path) {
        var children = new ArrayList<Api.UiNode>();
        if (element instanceof ContainerEventHandler container) {
            var entries = container.children();
            for (int i = 0; i < entries.size(); i++) children.add(node(entries.get(i), path + "/" + i));
        }
        var widget = element instanceof AbstractWidget w ? w : null;
        var bounds = element.getRectangle();
        Component text = element instanceof Screen s ? s.getTitle() : widget == null ? null : widget.getMessage();
        String key = text == null ? null : key(text);
        String kind = element instanceof Screen ? "screen" : element instanceof AbstractButton ? "button" : "widget";
        return new Api.UiNode(path, element.getClass().getSimpleName(), kind, text == null ? null : text.getString(),
                key, text == null ? null : key == null ? "literal" : "translatable",
                bounds.left(), bounds.top(), bounds.width(), bounds.height(),
                widget == null || widget.isActive(), widget == null || widget.visible, element.isFocused(),
                null, null, List.copyOf(children));
    }

    private static String key(Component text) {
        if (text.getContents() instanceof TranslatableContents tr) return tr.getKey();
        for (Component part : text.getSiblings()) {
            String found = key(part);
            if (found != null) return found;
        }
        return null;
    }
}
