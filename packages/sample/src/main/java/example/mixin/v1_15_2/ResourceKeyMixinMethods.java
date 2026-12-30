package example.mixin.v1_15_2;

import net.minecraft.resources.ResourceLocation;

@Mixin(ResourceLocation.class)
class ResourceKeyMixinMethods {
    @Inject(method = "getPath()Ljava/lang/String;",
            at = @At(value = "FIELD", target = "Lnet/minecraft/resources/ResourceLocation;path:Ljava/lang/String;"),
            require = 1)
    private void hello_multiver$observe(CallbackInfoReturnable<String> callback) {
        if (!hello_multiver$reported) {
            hello_multiver$reported = true;
            System.out.println("hello_multiver ResourceLocation Mixin applied");
        }
    }
}
