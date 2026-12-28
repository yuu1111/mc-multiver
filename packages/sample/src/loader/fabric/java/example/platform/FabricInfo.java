package example.platform;

import net.fabricmc.loader.api.FabricLoader;

final class FabricInfo implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }
}
