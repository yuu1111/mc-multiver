package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.launcher;

import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;

public final class ForgeMixinTweaker implements ITweaker {
    static MixinBytecodeEngine engine;
    private final Set<String> configs = new LinkedHashSet<>();
    private LaunchClassLoader game;

    @Override
    public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        String property = System.getProperty("mcmultiver.mixinConfigs");
        if (property != null) {
            for (String config : property.split(",", -1)) {
                addConfig(config);
            }
        }
        for (int i = 0; i < args.size(); i++) {
            if ("--mixin".equals(args.get(i))) {
                if (++i == args.size()) {
                    throw new IllegalArgumentException("Missing --mixin value");
                }
                addConfig(args.get(i));
            } else if (args.get(i).startsWith("--mixin=")) {
                addConfig(args.get(i).substring("--mixin=".length()));
            }
        }
        if (configs.isEmpty()) {
            throw new IllegalArgumentException("Expected --mixin or -Dmcmultiver.mixinConfigs");
        }
        Object launchArgs = Launch.blackboard.get("launchArgs");
        if (launchArgs instanceof Map) {
            ((Map<?, ?>) launchArgs).remove("--mixin");
        }
    }

    private void addConfig(String value) {
        String name = value.trim();
        if (name.isEmpty() || name.startsWith("-")) {
            throw new IllegalArgumentException("Invalid Mixin config: " + value);
        }
        configs.add(name);
    }

    @Override
    public void injectIntoClassLoader(LaunchClassLoader loader) {
        if (loader != Launch.classLoader) {
            throw new IllegalStateException("Game loader mismatch");
        }
        game = loader;
    }

    @Override
    public String getLaunchTarget() {
        throw new IllegalStateException("The Forge tweaker must launch first");
    }

    @Override
    public String[] getLaunchArguments() {
        // During injectIntoClassLoader FML has not yet registered its deobfuscation transformer.
        String side = System.getProperty("mcmultiver.side");
        if (!"SERVER".equals(side) && !"CLIENT".equals(side)) {
            throw new IllegalArgumentException("Expected -Dmcmultiver.side=SERVER or CLIENT");
        }
        try {
            URL location = getClass().getProtectionDomain().getCodeSource().getLocation();
            File libs = new File(location.toURI()).getParentFile();
            URL mixin = new File(libs, "mixin-0.8.5.jar").toURI().toURL();
            URL[] urls = {
                    new File(libs, "forge-launchwrapper-1.12-engine.jar").toURI().toURL(), mixin,
                    new File(libs, "guava-21.0.jar").toURI().toURL(),
                    new File(libs, "asm-debug-all-5.2.jar").toURI().toURL()
            };
            ClassLoader host = new MixinClassLoader(urls, getClass().getClassLoader());
            // A file URL would make FML scan Mixin as a mod with Forge's Java 8-only ASM reader.
            game.addURL(new URL("jar:" + mixin.toExternalForm() + "!/"));
            game.addTransformerExclusion("org.spongepowered.asm.");
            engine = ServiceLoader.load(MixinBytecodeEngine.class, host).iterator().next();
            engine.start(game, new ForgeBytecodeSource(game), side, configs);
            game.registerTransformer(ForgeMixinTransformerBridge.class.getName());
            if (game.getTransformers().stream().noneMatch(ForgeMixinTransformerBridge.class::isInstance)) {
                throw new IllegalStateException("LaunchWrapper did not register the Mixin bridge");
            }
            return new String[0];
        } catch (MalformedURLException | URISyntaxException ex) {
            throw new IllegalStateException("Cannot locate isolated Mixin runtime", ex);
        }
    }
}
