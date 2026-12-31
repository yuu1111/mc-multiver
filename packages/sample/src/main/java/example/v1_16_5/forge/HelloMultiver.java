package example.v1_16_5.forge;

import example.DatagenRuntime;
import example.datagen.lang.Translations;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod("hello_multiver")
public final class HelloMultiver {
    public HelloMultiver() {
        Translations.install(FMLJavaModLoadingContext.get().getModEventBus());
        ResourceKey<?> key = ResourceKey.createRegistryKey(new ResourceLocation("hello_multiver:example"));
        ResourceLocation id = key.location();
        if (!key.location.equals(id)) {
            throw new IllegalStateException("AT field mismatch");
        }
        System.out.println("hello_multiver Forge AT applied: " + key.location);
    }

    public static void logDatagenRuntime() {
        DatagenRuntime.log();
    }
}
