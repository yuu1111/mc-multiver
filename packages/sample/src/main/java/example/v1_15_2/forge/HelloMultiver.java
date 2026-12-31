package example.v1_15_2.forge;

import example.DatagenRuntime;
import example.datagen.lang.Translations;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod("hello_multiver")
public final class HelloMultiver {
    public HelloMultiver() {
        Translations.install(FMLJavaModLoadingContext.get().getModEventBus());
        ResourceLocation id = new ResourceLocation("hello_multiver:example");
        if (!id.path.equals(id.getPath())) {
            throw new IllegalStateException("AT field mismatch");
        }
        System.out.println("hello_multiver Forge AT applied: " + id);
    }

    public static void logDatagenRuntime() {
        DatagenRuntime.log();
    }
}
