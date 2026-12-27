package dev.mce2e.legacy.mixin;

import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemInHandRenderer.class)
public interface HandHeights {
    @Accessor("mainHandHeight") float mce2e$mainHandHeight();
    @Accessor("oMainHandHeight") float mce2e$oMainHandHeight();
    @Accessor("offHandHeight") float mce2e$offHandHeight();
    @Accessor("oOffHandHeight") float mce2e$oOffHandHeight();
}
