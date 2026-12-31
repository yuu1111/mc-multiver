package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.userdev;

import cpw.mods.modlauncher.api.ITransformingClassLoaderBuilder;
import io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher.ForgeTransformationService;
import net.minecraftforge.userdev.FMLUserdevServerLaunchProvider;

public final class ForgeUserdevServerLaunch extends FMLUserdevServerLaunchProvider {
    @Override
    public String name() {
        return "forgeModLauncher215userdevserver";
    }

    @Override
    public void configureTransformationClassLoader(ITransformingClassLoaderBuilder builder) {
        super.configureTransformationClassLoader(builder);
        builder.addTransformationPath(ForgeTransformationService.mixinJar());
    }
}
