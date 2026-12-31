package io.github.yuu1111.mcmultiver.v1_13_2.userdev;

import cpw.mods.modlauncher.api.ITransformingClassLoaderBuilder;
import io.github.yuu1111.mcmultiver.v1_13_2.launcher.Forge25TransformationService;
import net.minecraftforge.userdev.FMLUserdevServerLaunchProvider;

public final class Forge25UserdevServerLaunch extends FMLUserdevServerLaunchProvider {
    @Override
    public String name() {
        return "forge25userdevserver";
    }

    @Override
    public void configureTransformationClassLoader(ITransformingClassLoaderBuilder builder) {
        super.configureTransformationClassLoader(builder);
        builder.addTransformationPath(Forge25TransformationService.mixinJar());
    }
}
