package example.v1_19_2.fabric.datagen;

import example.datagen.lang.TranslationsBinding;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.data.CachedOutput;

public final class HelloDatagen implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        generator.addProvider(HelloDatagen::language);
    }

    public static void generateIfRequested() {
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            ModContainer mod = FabricLoader.getInstance().getModContainer("hello_multiver").orElseThrow();
            try {
                language(new FabricDataGenerator(Path.of(directory), mod, false)).run(CachedOutput.NO_CACHE);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
    }

    private static FabricLanguageProvider language(FabricDataGenerator generator) {
        return new FabricLanguageProvider(generator) {
            @Override
            public void generateTranslations(TranslationBuilder translations) {
                System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                        + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
                translations.add("hello_multiver.greeting", TranslationsBinding.create().greeting());
            }
        };
    }
}
