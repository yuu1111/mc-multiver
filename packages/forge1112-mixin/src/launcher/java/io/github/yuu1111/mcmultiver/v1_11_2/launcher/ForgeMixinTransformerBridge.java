package io.github.yuu1111.mcmultiver.v1_11_2.launcher;

import net.minecraft.launchwrapper.IClassTransformer;

public final class ForgeMixinTransformerBridge implements IClassTransformer {
    @Override
    public byte[] transform(String name, String mapped, byte[] bytes) {
        return Forge1112MixinTweaker.engine.transform(name, mapped, bytes);
    }
}
