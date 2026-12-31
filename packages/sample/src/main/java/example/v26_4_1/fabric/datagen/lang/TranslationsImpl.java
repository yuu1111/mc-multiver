package example.v26_4_1.fabric.datagen.lang;

import example.datagen.lang.Translations;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class TranslationsImpl implements Translations {
    @Override
    public String greeting() {
        ModContainer minecraft = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow();
        return "Hello from Minecraft " + minecraft.getMetadata().getVersion().getFriendlyString() + "!";
    }
}
