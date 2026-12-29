package example;

import example.datagen.HelloDatagen;
import example.datagen.lang.TranslationsBinding;
import example.platform.LoaderInfo;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

public final class HelloMultiver implements ModInitializer {
    @Override
    public void onInitialize() {
        ResourceKey<?> key = ResourceKey.createRegistryKey(new Identifier("hello_multiver:example"));
        if (!key.identifier.equals(key.identifier())) {
            throw new IllegalStateException("AW field mismatch");
        }
        if (!LoaderInfo.installed("fabric-api")) {
            throw new IllegalStateException("Fabric API not loaded");
        }
        System.out.println(TranslationsBinding.create().greeting());
        System.out.println("hello_multiver Fabric AW applied: " + key.identifier);
        HelloDatagen.generateIfRequested();
    }
}
