package example.v1_20_1.fabric;

import example.datagen.HelloDatagen;
import example.datagen.lang.TranslationsBinding;
import example.platform.LoaderInfo;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;

public final class HelloMultiver implements ModInitializer {
    @Override
    public void onInitialize() {
        ResourceKey<?> key = ResourceKey.createRegistryKey(new ResourceLocation("hello_multiver:example"));
        if (!key.location.equals(key.location())) {
            throw new IllegalStateException("AW field mismatch");
        }
        if (!LoaderInfo.installed("fabric-api")) {
            throw new IllegalStateException("Fabric API not loaded");
        }
        System.out.println(TranslationsBinding.create().greeting());
        System.out.println("hello_multiver Fabric AW applied: " + key.location);
        HelloDatagen.generateIfRequested();
    }
}
