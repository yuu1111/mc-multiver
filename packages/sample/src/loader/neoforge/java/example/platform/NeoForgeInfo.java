package example.platform;

import net.neoforged.fml.ModList;

final class NeoForgeInfo implements LoaderInfo {
    @Override
    public boolean isLoaded(String id) {
        return ModList.get().isLoaded(id);
    }
}
