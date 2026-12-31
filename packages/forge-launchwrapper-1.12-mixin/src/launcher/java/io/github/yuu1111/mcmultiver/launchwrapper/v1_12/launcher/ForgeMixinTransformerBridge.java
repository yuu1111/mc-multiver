package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher;

import net.minecraft.launchwrapper.IClassTransformer;

public final class ForgeMixinTransformerBridge implements IClassTransformer {
    @Override
    public byte[] transform(String name, String mapped, byte[] bytes) {
        return ForgeMixinTweaker.engine.transform(name, mapped, bytes);
    }
}
