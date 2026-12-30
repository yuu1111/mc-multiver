package example.datagen.v1_20_1_fabric;

import example.datagen.lang.TranslationsBinding;

import java.nio.file.Path;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.data.CachedOutput;

public final class HelloDatagen implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        generator.createPack().addProvider(HelloDatagen::language);
    }

    public static void generateIfRequested() {
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            ModContainer mod = FabricLoader.getInstance().getModContainer("hello_multiver").orElseThrow();
            language(new FabricDataOutput(mod, Path.of(directory), false)).run(CachedOutput.NO_CACHE).join();
        }
    }

    private static FabricLanguageProvider language(FabricDataOutput output) {
        return new FabricLanguageProvider(output) {
            @Override
            public void generateTranslations(TranslationBuilder translations) {
                System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                        + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
                translations.add("hello_multiver.greeting", TranslationsBinding.create().greeting());
            }
        };
    }
}
