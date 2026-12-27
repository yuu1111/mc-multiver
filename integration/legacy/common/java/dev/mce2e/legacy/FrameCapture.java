package dev.mce2e.legacy;

import com.google.gson.JsonObject;
import dev.mce2e.protocol.BinaryResponse;
import dev.mce2e.protocol.BridgeException;
import dev.mce2e.protocol.Protocol;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

public final class FrameCapture {
    private static final AtomicReference<FrameCapture> PENDING = new AtomicReference<>();
    private final CompletableFuture<BinaryResponse> result = new CompletableFuture<>();
    private int remaining;

    private FrameCapture(int frames) {
        remaining = frames;
    }

    static BinaryResponse capture(JsonObject body) {
        int frames = body.has("settleFrames") ? body.get("settleFrames").getAsInt() : 0;
        if (frames < 0 || frames > Protocol.MAX_SETTLE_FRAMES || body.has("region") || body.has("stage") && !body.get("stage").getAsString().equals("final")
                || body.has("freezePanorama") && body.get("freezePanorama").getAsBoolean()) {
            throw BridgeException.badRequest(Protocol.INVALID_REQUEST, "Legacy capture requires a full final frame without panorama freeze");
        }
        var capture = new FrameCapture(frames);
        if (!PENDING.compareAndSet(null, capture)) {
            throw BridgeException.conflict(Protocol.SCREENSHOT_IN_PROGRESS, "Capture in progress");
        }
        try {
            return capture.result.get(Protocol.SCREENSHOT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw BridgeException.timeout("No rendered frame");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw BridgeException.screenshotFailed("Interrupted waiting for frame");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof BridgeException failure) throw failure;
            throw BridgeException.screenshotFailed(e.getCause().toString());
        } finally {
            PENDING.compareAndSet(capture, null);
        }
    }

    public static void rendered() {
        var capture = PENDING.get();
        if (capture == null || capture.remaining-- > 0 || capture.result.isDone()) return;
        var client = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            byte[] png = image.asByteArray();
            if (png.length > Protocol.MAX_SCREENSHOT_BYTES) {
                throw BridgeException.unprocessable(Protocol.SCREENSHOT_TOO_LARGE, "Captured PNG exceeds limit");
            }
            var window = client.getWindow();
            var headers = new HashMap<String, String>();
            headers.put("X-Mce2e-Protocol-Version", Protocol.VERSION);
            headers.put("X-Mce2e-Stage", "final");
            headers.put("X-Mce2e-Width", Integer.toString(image.getWidth()));
            headers.put("X-Mce2e-Height", Integer.toString(image.getHeight()));
            headers.put("X-Mce2e-Window-Width", Integer.toString(window.getScreenWidth()));
            headers.put("X-Mce2e-Window-Height", Integer.toString(window.getScreenHeight()));
            headers.put("X-Mce2e-Gui-Scale", Integer.toString((int) window.getGuiScale()));
            headers.put("X-Mce2e-Language", client.getLanguageManager().getSelected());
            headers.put("X-Mce2e-Screen", client.screen == null ? "none" : client.screen.getClass().getSimpleName());
            headers.put("X-Mce2e-Sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)));
            capture.result.complete(new BinaryResponse(png, "image/png", headers));
        } catch (Exception e) {
            capture.result.completeExceptionally(e);
        }
    }
}
