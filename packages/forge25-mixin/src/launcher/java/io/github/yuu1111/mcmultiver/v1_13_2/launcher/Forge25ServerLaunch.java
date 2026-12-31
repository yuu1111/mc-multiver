package io.github.yuu1111.mcmultiver.v1_13_2.launcher;

import cpw.mods.modlauncher.api.ITransformingClassLoaderBuilder;
import net.minecraftforge.fml.loading.FMLServerLaunchProvider;

public final class Forge25ServerLaunch extends FMLServerLaunchProvider {
    @Override
    public String name() {
        return "forge25server";
    }

    @Override
    public void configureTransformationClassLoader(ITransformingClassLoaderBuilder builder) {
        super.configureTransformationClassLoader(builder);
        builder.addTransformationPath(Forge25TransformationService.mixinJar());
    }
}
