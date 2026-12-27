package dev.mce2e.legacy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public final class TitleAgent implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var loader = FabricLoader.getInstance();
        var mod = loader.getModContainer("mce2e").orElseThrow().getMetadata();
        TitleBridge.start(loader.getGameDir(), mod.getId(), mod.getVersion().getFriendlyString());
    }
}
