package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher;

import cpw.mods.modlauncher.api.ITransformingClassLoaderBuilder;
import net.minecraftforge.fml.loading.FMLServerLaunchProvider;

public final class ForgeServerLaunch extends FMLServerLaunchProvider {
    @Override
    public String name() {
        return "forgeModLauncher215server";
    }

    @Override
    public void configureTransformationClassLoader(ITransformingClassLoaderBuilder builder) {
        super.configureTransformationClassLoader(builder);
        builder.addTransformationPath(ForgeTransformationService.mixinJar());
    }
}
