package dev.mce2e.legacy;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

@Mod(value = "mce2e", dist = Dist.CLIENT)
public final class TitleAgent {
    public TitleAgent(ModContainer mod) {
        TitleBridge.start(FMLPaths.GAMEDIR.get(), mod.getModId(), mod.getModInfo().getVersion().toString());
    }
}
