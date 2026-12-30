package example.platform.v26_4_1_forge;

import example.platform.LoaderInfo;

import net.neoforged.fml.ModList;

public final class LoaderInfoImpl implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return ModList.get().isLoaded(id);
    }
}
