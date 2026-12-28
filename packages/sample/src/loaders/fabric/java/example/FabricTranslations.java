package example;

import net.fabricmc.loader.api.FabricLoader;

final class FabricTranslations implements Translations {
    @Override
    public String greeting() {
        var minecraft = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow();
        return "Hello from Minecraft " + minecraft.getMetadata().getVersion().getFriendlyString() + "!";
    }
}
