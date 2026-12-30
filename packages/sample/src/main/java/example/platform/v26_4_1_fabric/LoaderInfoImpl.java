package example.platform.v26_4_1_fabric;

import example.platform.LoaderInfo;

import net.fabricmc.loader.api.FabricLoader;

public final class LoaderInfoImpl implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }
}
