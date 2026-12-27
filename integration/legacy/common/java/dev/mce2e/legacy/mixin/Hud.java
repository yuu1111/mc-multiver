package dev.mce2e.legacy.mixin;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface Hud {
    @Accessor("toolHighlightTimer") int mce2e$toolHighlightTimer();
}
