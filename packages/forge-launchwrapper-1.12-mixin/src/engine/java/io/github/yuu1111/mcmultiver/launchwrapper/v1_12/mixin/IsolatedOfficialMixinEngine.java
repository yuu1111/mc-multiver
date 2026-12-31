package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.mixin;

import io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher.MixinBytecodeEngine;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.service.MixinService;

import java.util.Set;

public final class IsolatedOfficialMixinEngine implements MixinBytecodeEngine {
    private LaunchWrapperMixinService service;
    private IMixinTransformer transformer;

    @Override
    public void start(ClassLoader game, BytecodeSource source, String side, Set<String> configs) {
        MixinBootstrap.init();
        service = (LaunchWrapperMixinService) MixinService.getService();
        MixinEnvironment.getDefaultEnvironment().setSide(MixinEnvironment.Side.valueOf(side));
        transformer = service.start(game, source);
        for (String config : configs) {
            Mixins.addConfiguration(config);
            if (Mixins.getConfigs().stream().noneMatch(entry -> config.equals(entry.getName()))) {
                throw new IllegalStateException("Mixin could not register " + config);
            }
        }
    }

    @Override
    public synchronized byte[] transform(String original, String mapped, byte[] bytes) {
        byte[] result = transformer.transformClassBytes(original, mapped, bytes);
        if (result != null) {
            service.recordLoad(mapped);
        }
        return result;
    }
}
