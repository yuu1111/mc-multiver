package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher;

import java.io.IOException;
import java.util.Set;

public interface MixinBytecodeEngine {
    interface BytecodeSource {
        byte[] read(String mapped, boolean transform) throws IOException;
    }

    void start(ClassLoader game, BytecodeSource source, String side, Set<String> configs);

    byte[] transform(String original, String mapped, byte[] bytes);
}
