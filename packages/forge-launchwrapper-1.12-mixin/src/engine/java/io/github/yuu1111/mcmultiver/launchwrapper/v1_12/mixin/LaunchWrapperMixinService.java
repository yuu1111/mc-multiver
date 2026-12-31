package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.mixin;

import com.google.common.collect.ImmutableList;
import io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher.MixinBytecodeEngine;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.logging.LoggerAdapterConsole;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.IClassBytecodeProvider;
import org.spongepowered.asm.service.IClassProvider;
import org.spongepowered.asm.service.IClassTracker;
import org.spongepowered.asm.service.IMixinAuditTrail;
import org.spongepowered.asm.service.ITransformerProvider;
import org.spongepowered.asm.service.MixinServiceAbstract;
import org.spongepowered.asm.util.IConsumer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class LaunchWrapperMixinService extends MixinServiceAbstract implements IClassProvider, IClassBytecodeProvider, IClassTracker {
    private final Set<String> loaded = new HashSet<>();
    private final Set<String> invalid = new HashSet<>();
    private final ClassLoader host = getClass().getClassLoader();
    private IConsumer<MixinEnvironment.Phase> phase;
    private ClassLoader game;
    private MixinBytecodeEngine.BytecodeSource source;

    @Override
    public String getName() {
        return "MultiverLaunchWrapperMixinService";
    }

    @Override
    public boolean isValid() {
        return host instanceof URLClassLoader && host == MixinServiceAbstract.class.getClassLoader();
    }

    @Override
    public void checkEnv(Object environment) {
        if (!isValid() || !(environment instanceof MixinEnvironment) || environment.getClass().getClassLoader() != host
                || host != IMixinTransformer.class.getClassLoader() || host != ClassReader.class.getClassLoader()
                || host != ImmutableList.class.getClassLoader() || host == MixinBytecodeEngine.class.getClassLoader()
                || host == Thread.currentThread().getContextClassLoader()) {
            throw new IllegalStateException("Unexpected Mixin service environment: " + environment);
        }
    }

    @Override
    public void wire(MixinEnvironment.Phase initial, IConsumer<MixinEnvironment.Phase> consumer) {
        super.wire(initial, consumer);
        phase = consumer;
    }

    IMixinTransformer start(ClassLoader loader, MixinBytecodeEngine.BytecodeSource source) {
        this.source = source;
        game = loader;
        IMixinTransformer engine = getInternal(IMixinTransformerFactory.class).createTransformer();
        phase.accept(MixinEnvironment.Phase.DEFAULT);
        return engine;
    }

    @Override
    protected ILogger createLogger(String name) {
        return new LoggerAdapterConsole(name);
    }

    @Override
    public Collection<String> getPlatformAgents() {
        return Collections.emptyList();
    }

    @Override
    public IContainerHandle getPrimaryContainer() {
        return new ContainerHandleVirtual(getName());
    }

    @Override
    public IClassProvider getClassProvider() {
        return this;
    }

    @Override
    public IClassBytecodeProvider getBytecodeProvider() {
        return this;
    }

    @Override
    public ITransformerProvider getTransformerProvider() {
        return null;
    }

    @Override
    public IClassTracker getClassTracker() {
        return this;
    }

    @Override
    public void registerInvalidClass(String name) {
        invalid.add(name);
    }

    @Override
    public boolean isClassLoaded(String name) {
        return loaded.contains(name);
    }

    @Override
    public String getClassRestrictions(String name) {
        return "";
    }

    void recordLoad(String name) {
        if (invalid.contains(name)) {
            throw new NoClassDefFoundError("Invalid mixin class: " + name);
        }
        loaded.add(name);
    }

    @Override
    public IMixinAuditTrail getAuditTrail() {
        return null;
    }

    @Override
    @Deprecated
    public URL[] getClassPath() {
        return ((URLClassLoader) host).getURLs();
    }

    @Override
    public Class<?> findClass(String name) throws ClassNotFoundException {
        return findClass(name, false);
    }

    @Override
    public Class<?> findClass(String name, boolean init) throws ClassNotFoundException {
        return Class.forName(name, init, game == null || name.startsWith("org.spongepowered.asm.") ? host : game);
    }

    @Override
    public Class<?> findAgentClass(String name, boolean init) throws ClassNotFoundException {
        return Class.forName(name, init, host);
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        InputStream in = host.getResourceAsStream(name);
        return in != null || game == null ? in : game.getResourceAsStream(name);
    }

    @Override
    public ClassNode getClassNode(String name) throws IOException, ClassNotFoundException {
        return getClassNode(name, true);
    }

    @Override
    public ClassNode getClassNode(String name, boolean transform) throws IOException, ClassNotFoundException {
        String mapped = name.replace('/', '.');
        byte[] bytes = source == null ? null : source.read(mapped, transform);
        ClassNode node = new ClassNode();
        if (bytes != null) {
            new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        } else {
            try (InputStream in = getResourceAsStream(mapped.replace('.', '/') + ".class")) {
                if (in == null) {
                    throw new ClassNotFoundException(name);
                }
                new ClassReader(in).accept(node, ClassReader.EXPAND_FRAMES);
            }
        }
        return node;
    }
}
