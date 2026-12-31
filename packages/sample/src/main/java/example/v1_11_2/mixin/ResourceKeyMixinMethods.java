package example.v1_11_2.mixin;

import net.minecraft.util.ResourceLocation;

@Mixin(ResourceLocation.class)
class ResourceKeyMixinMethods {
    @Inject(method = "getResourcePath()Ljava/lang/String;",
            at = @At(value = "FIELD", target = "Lnet/minecraft/util/ResourceLocation;resourcePath:Ljava/lang/String;"),
            require = 1)
    private void hello_multiver$observe(CallbackInfoReturnable<String> callback) {
        if (!hello_multiver$reported) {
            hello_multiver$reported = true;
            System.out.println("hello_multiver ResourceLocation Mixin applied");
        }
    }
}
