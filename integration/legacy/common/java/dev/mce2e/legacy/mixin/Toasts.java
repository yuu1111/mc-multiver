package dev.mce2e.legacy.mixin;

import java.util.Deque;
import java.util.List;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ToastComponent.class)
public interface Toasts {
    @Accessor("visible") List<?> mce2e$visible();
    @Accessor("queued") Deque<?> mce2e$queued();
}
