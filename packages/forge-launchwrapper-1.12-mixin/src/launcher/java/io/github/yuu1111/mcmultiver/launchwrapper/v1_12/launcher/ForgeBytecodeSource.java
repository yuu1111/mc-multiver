package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher;

import net.minecraft.launchwrapper.IClassNameTransformer;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class ForgeBytecodeSource implements MixinBytecodeEngine.BytecodeSource {
    private final LaunchClassLoader game;
    private final List<IClassTransformer> transformers;
    private final IClassNameTransformer names;

    ForgeBytecodeSource(LaunchClassLoader game) {
        this.game = game;
        // A live list would invoke Mixin again while preparing its targets.
        transformers = new ArrayList<>(game.getTransformers());
        names = transformers.stream().filter(IClassNameTransformer.class::isInstance)
                .map(IClassNameTransformer.class::cast).findFirst().orElse(null);
    }

    @Override
    public byte[] read(String mapped, boolean transform) throws IOException {
        String original = names == null ? mapped : names.unmapClassName(mapped);
        byte[] bytes = game.getClassBytes(original);
        if (transform && mapped.startsWith("net.minecraft.")) {
            for (IClassTransformer transformer : transformers) {
                bytes = transformer.transform(original, mapped, bytes);
            }
        }
        return bytes;
    }
}
