package dev.mce2e.legacy.mixin;

import dev.mce2e.legacy.FrameCapture;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class RenderFrame {
    @Inject(method = "render", at = @At("RETURN"))
    private void mce2e$frame(CallbackInfo ci) {
        FrameCapture.rendered();
    }
}
