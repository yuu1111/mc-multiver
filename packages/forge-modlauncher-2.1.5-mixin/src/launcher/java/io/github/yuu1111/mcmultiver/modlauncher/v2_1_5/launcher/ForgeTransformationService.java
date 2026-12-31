package io.github.yuu1111.mcmultiver.modlauncher.v2_1_5.launcher;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import net.minecraftforge.fml.loading.FMLLoader;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ForgeTransformationService implements ITransformationService {
    private ForgeMixinPlugin plugin;

    static Path sibling(String name) {
        try {
            return Paths.get(ForgeTransformationService.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI()).resolveSibling(name);
        } catch (URISyntaxException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static Path mixinJar() {
        return sibling("mixin-0.8.5.jar");
    }

    @Override
    public String name() {
        return "forgeModLauncher215mixin";
    }

    @Override
    public void onLoad(IEnvironment env, Set<String> services) {
        plugin = (ForgeMixinPlugin) env.findLaunchPlugin(name()).orElseThrow(IllegalStateException::new);
    }

    @Override
    public void initialize(IEnvironment env) {}

    @Override
    public void beginScanning(IEnvironment env) {}

    @Override
    public List<ITransformer> transformers() {
        // During beginScanning the FML mod list may not exist yet.
        Set<String> configs = new LinkedHashSet<>();
        addConfigs(configs, System.getProperty("mcmultiver.mixinConfigs", ""));
        FMLLoader.getLoadingModList().getModFiles().forEach(mod -> mod.getManifest()
                .map(manifest -> manifest.getMainAttributes().getValue("MixinConfigs"))
                .ifPresent(value -> addConfigs(configs, value)));
        plugin.configure(FMLLoader.getDist().isClient() ? "CLIENT" : "SERVER", configs);
        return Collections.emptyList();
    }

    private static void addConfigs(Set<String> configs, String value) {
        for (String name : value.split(",")) {
            if (!name.trim().isEmpty()) {
                configs.add(name.trim());
            }
        }
    }
}
