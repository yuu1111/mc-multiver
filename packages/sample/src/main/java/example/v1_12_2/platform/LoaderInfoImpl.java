package example.v1_12_2.platform;

import example.platform.LoaderInfo;

import net.minecraftforge.fml.common.Loader;

public final class LoaderInfoImpl implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return Loader.isModLoaded(id);
    }
}
