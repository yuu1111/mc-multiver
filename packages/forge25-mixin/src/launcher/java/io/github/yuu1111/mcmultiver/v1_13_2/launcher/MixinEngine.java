package io.github.yuu1111.mcmultiver.v1_13_2.launcher;

import org.objectweb.asm.tree.ClassNode;

import java.util.Set;

public interface MixinEngine {
    void initialize(ClassLoader game, String side, Set<String> configs);
    boolean generates(String name);
    boolean transform(String name, ClassNode node);
}
