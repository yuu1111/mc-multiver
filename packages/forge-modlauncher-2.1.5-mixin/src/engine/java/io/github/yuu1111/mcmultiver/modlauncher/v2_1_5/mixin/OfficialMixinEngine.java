package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.mixin;

import io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher.MixinEngine;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.service.MixinService;

import java.util.Set;

public final class OfficialMixinEngine implements MixinEngine {
    private MixinHost host;
    private IMixinTransformer transformer;

    @Override
    public void initialize(ClassLoader game, String side, Set<String> configs) {
        MixinBootstrap.init();
        host = (MixinHost) MixinService.getService();
        MixinEnvironment.getDefaultEnvironment().setSide(MixinEnvironment.Side.valueOf(side));
        transformer = host.start(game);
        for (String config : configs) {
            Mixins.addConfiguration(config);
            if (Mixins.getConfigs().stream().noneMatch(entry -> entry.getName().equals(config))) {
                throw new IllegalStateException("Mixin could not register " + config);
            }
        }
    }

    @Override
    public boolean generates(String name) {
        return transformer.getExtensions().getSyntheticClassRegistry().findSyntheticClass(name) != null;
    }

    @Override
    public boolean transform(String name, ClassNode node) {
        MixinEnvironment env = MixinEnvironment.getCurrentEnvironment();
        boolean changed = generates(name) ? transformer.generateClass(env, name, node)
                : transformer.transformClass(env, name, node);
        host.recordLoad(name);
        return changed;
    }
}
