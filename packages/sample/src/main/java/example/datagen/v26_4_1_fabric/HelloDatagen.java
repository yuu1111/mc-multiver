package example.datagen.v26_4_1_fabric;

import example.datagen.lang.TranslationsBinding;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.minecraft.core.HolderLookup;

public final class HelloDatagen implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        generator.createPack().addProvider((output, registries) -> new FabricLanguageProvider(output, registries) {
            @Override
            public void generateTranslations(HolderLookup.Provider lookup, TranslationBuilder translations) {
                System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                        + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
                translations.add("hello_multiver.greeting", TranslationsBinding.create().greeting());
            }
        });
    }
}
