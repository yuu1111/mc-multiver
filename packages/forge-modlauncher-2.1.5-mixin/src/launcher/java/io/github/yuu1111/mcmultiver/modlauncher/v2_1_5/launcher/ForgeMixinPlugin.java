package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher;

import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.EnumSet;
import java.util.ServiceLoader;
import java.util.Set;

public final class ForgeMixinPlugin implements ILaunchPluginService {
    private String side;
    private Set<String> configs;
    private MixinEngine engine;

    @Override
    public String name() {
        return "forgeModLauncher215mixin";
    }

    void configure(String side, Set<String> configs) {
        this.side = side;
        this.configs = configs;
    }

    @Override
    public synchronized EnumSet<Phase> handlesClass(Type type, boolean empty) {
        String name = type.getClassName();
        if (empty) {
            return engine != null && engine.generates(name) ? EnumSet.of(Phase.AFTER) : EnumSet.noneOf(Phase.class);
        }
        return name.startsWith("org.spongepowered.asm.") ? EnumSet.noneOf(Phase.class) : EnumSet.of(Phase.AFTER);
    }

    @Override
    public synchronized boolean processClass(Phase phase, ClassNode node, Type type) {
        if (engine == null) {
            // The transforming class loader is not available during service discovery.
            engine = createEngine();
            engine.initialize(Thread.currentThread().getContextClassLoader(), side, configs);
        }
        return engine.transform(type.getClassName(), node);
    }

    private MixinEngine createEngine() {
        // The original JAR registers services for a newer ModLauncher; keep it off the launcher classpath.
        try {
            URL[] path = { ForgeTransformationService.sibling("forge-modlauncher-2.1.5-engine.jar").toUri().toURL(),
                    ForgeTransformationService.mixinJar().toUri().toURL() };
            ClassLoader host = new URLClassLoader(path, getClass().getClassLoader());
            return ServiceLoader.load(MixinEngine.class, host).iterator().next();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
