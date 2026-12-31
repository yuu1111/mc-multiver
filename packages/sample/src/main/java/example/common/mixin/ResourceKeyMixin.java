package example.common.mixin;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ResourceKey.class)
abstract class ResourceKeyMixin {
    @Unique
    private static boolean hello_multiver$reported;

    @Inject(method = "identifier()Lnet/minecraft/resources/Identifier;",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/resources/ResourceKey;identifier:Lnet/minecraft/resources/Identifier;"),
            require = 1)
    private void hello_multiver$observe(CallbackInfoReturnable<Identifier> callback) {
        if (!hello_multiver$reported) {
            hello_multiver$reported = true;
            System.out.println("hello_multiver ResourceKey Mixin applied");
        }
    }
}
