package example.datagen;

import example.datagen.lang.TranslationsBinding;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;

public final class HelloDatagen implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        generator.createPack().addProvider((FabricDataOutput output) -> new FabricLanguageProvider(output) {
            @Override
            public void generateTranslations(TranslationBuilder translations) {
                System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                        + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
                translations.add("hello_multiver.greeting", TranslationsBinding.create().greeting());
            }
        });
    }
}
