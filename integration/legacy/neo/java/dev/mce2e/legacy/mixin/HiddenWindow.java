package dev.mce2e.legacy.mixin;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
abstract class HiddenWindow {
    // NeoForge replaces the vanilla glfwCreateWindow call with its early-window provider.
    @Inject(method = "<init>", at = @At("RETURN"))
    private void mce2e$hide(CallbackInfo ci) {
        if (Boolean.parseBoolean(System.getenv("MCE2E_HEADLESS"))) {
            GLFW.glfwHideWindow(((Window) (Object) this).getWindow());
        }
    }
}
