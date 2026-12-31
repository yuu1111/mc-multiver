package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher;

import java.net.URL;
import java.net.URLClassLoader;

final class MixinClassLoader extends URLClassLoader {
    MixinClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }

    @Override
    protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        // Delegating Minecraft would let Mixin select its built-in LaunchWrapper service instead.
        if (name.startsWith("net.minecraft.") || name.startsWith("net.minecraftforge.")) {
            throw new ClassNotFoundException(name);
        }
        if (!name.startsWith("com.google.common.") && !name.startsWith("com.google.thirdparty.")
                && !name.startsWith("org.objectweb.asm.") && !name.startsWith("org.spongepowered.asm.")
                && !name.startsWith("io.github.yuu1111.mcmultiver.launchwrapper.v1_12.mixin.")) {
            return super.loadClass(name, resolve);
        }
        Class<?> type = findLoadedClass(name);
        if (type == null) {
            type = findClass(name);
        }
        if (resolve) {
            resolveClass(type);
        }
        return type;
    }
}
