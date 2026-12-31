package example.platform.v1_12_2;

import example.platform.LoaderInfo;

import net.minecraftforge.fml.common.Loader;

public final class LoaderInfoImpl implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return Loader.isModLoaded(id);
    }
}
