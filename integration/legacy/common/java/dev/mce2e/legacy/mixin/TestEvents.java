package dev.mce2e.legacy.mixin;

import dev.mce2e.protocol.GameEvents;
import java.util.Map;
import net.minecraft.gametest.framework.GameTestInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameTestInfo.class)
abstract class TestEvents {
    @Unique private boolean mce2e$reported;

    @Inject(method = "tick", at = @At("RETURN"))
    private void mce2e$completed(CallbackInfo ci) {
        var test = (GameTestInfo) (Object) this;
        if (!test.isDone() || mce2e$reported) return;
        mce2e$reported = true;
        GameEvents.emit("gametest", Map.of("test", test.getTestName(), "passed", !test.hasFailed()));
    }
}
