package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher;

import cpw.mods.modlauncher.api.ITransformingClassLoaderBuilder;
import net.minecraftforge.fml.loading.FMLClientLaunchProvider;

public final class ForgeClientLaunch extends FMLClientLaunchProvider {
    @Override
    public String name() {
        return "forgeModLauncher215client";
    }

    @Override
    public void configureTransformationClassLoader(ITransformingClassLoaderBuilder builder) {
        super.configureTransformationClassLoader(builder);
        builder.addTransformationPath(ForgeTransformationService.mixinJar());
    }
}
