package example.datagen.lang;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

final class FabricTranslations implements Translations {
    @Override
    public String greeting() {
        ModContainer minecraft = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow();
        return "Hello from Minecraft " + minecraft.getMetadata().getVersion().getFriendlyString() + "!";
    }
}
