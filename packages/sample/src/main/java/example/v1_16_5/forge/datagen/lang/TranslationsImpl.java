package example.v1_16_5.forge.datagen.lang;

import example.datagen.lang.Translations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

import net.minecraft.SharedConstants;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.HashCache;
import net.minecraftforge.common.data.LanguageProvider;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.GatherDataEvent;

public final class TranslationsImpl implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            if (event.includeClient()) {
                event.getGenerator().addProvider(language(event.getGenerator(), key, value, onGenerate));
            }
        });
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.trim().isEmpty()) {
            try {
                Path output = Paths.get(directory);
                DataGenerator generator = new DataGenerator(output, Collections.emptyList());
                language(generator, key, value, onGenerate).run(new HashCache(output, "cache"));
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
    }

    private LanguageProvider language(DataGenerator generator, String key, String value, Runnable onGenerate) {
        return new LanguageProvider(generator, "hello_multiver", "en_us") {
            @Override
            protected void addTranslations() {
                onGenerate.run();
                add(key, String.format(value, SharedConstants.getCurrentVersion().getName()));
            }
        };
    }
}
