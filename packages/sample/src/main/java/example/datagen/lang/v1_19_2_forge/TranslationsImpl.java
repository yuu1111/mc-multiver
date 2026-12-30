package example.datagen.lang.v1_19_2_forge;

import example.datagen.lang.Translations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataGenerator;
import net.minecraftforge.common.data.LanguageProvider;
import net.minecraftforge.data.event.GatherDataEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class TranslationsImpl implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            event.getGenerator().addProvider(event.includeClient(),
                    language(event.getGenerator(), key, value, onGenerate));
        });
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            try {
                DataGenerator generator = new DataGenerator(Path.of(directory), List.of(),
                        SharedConstants.getCurrentVersion(), true);
                language(generator, key, value, onGenerate).run(CachedOutput.NO_CACHE);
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
                add(key, value.formatted(SharedConstants.VERSION_STRING));
            }
        };
    }
}
