package example.datagen.lang.v1_16_5_fabric;

import example.datagen.lang.Translations;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class TranslationsImpl implements Translations {
    @Override
    public String greeting() {
        ModContainer minecraft = FabricLoader.getInstance().getModContainer("minecraft")
                .orElseThrow(() -> new IllegalStateException("Missing Minecraft mod container"));
        return "Hello from Minecraft " + minecraft.getMetadata().getVersion().getFriendlyString() + "!";
    }
}
