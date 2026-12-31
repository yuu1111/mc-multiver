package example.v1_11_2;

import example.datagen.lang.TranslationsBinding;
import example.platform.LoaderInfo;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;

@Mod(modid = "hello_multiver", name = "Hello Multiver", version = "1.0", acceptedMinecraftVersions = "[" + Loader.MC_VERSION + "]")
public final class HelloMultiver {
    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) {
        if (!LoaderInfo.installed("hello_multiver")) {
            throw new IllegalStateException("Missing hello_multiver registration");
        }
        ResourceLocation id = new ResourceLocation("hello_multiver:example");
        if (!id.resourcePath.equals(id.getResourcePath())) {
            throw new IllegalStateException("AT field mismatch");
        }
        System.out.println("hello_multiver Forge AT applied: " + id);
        if (event.getSide().isClient()) {
            String greeting = TranslationsBinding.create().greeting(Loader.MC_VERSION);
            System.out.println("hello_multiver lang applied: " + greeting);
        }
    }
}
