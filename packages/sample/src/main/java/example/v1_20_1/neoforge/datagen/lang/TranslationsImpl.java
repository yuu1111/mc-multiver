package example.v1_20_1.neoforge.datagen.lang;

import example.datagen.lang.Translations;

import java.nio.file.Path;

import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraftforge.common.data.LanguageProvider;
import net.minecraftforge.data.event.GatherDataEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class TranslationsImpl implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            event.getGenerator().addProvider(event.includeClient(),
                    language(event.getGenerator().getPackOutput(), key, value, onGenerate));
        });
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            language(new PackOutput(Path.of(directory)), key, value, onGenerate).run(CachedOutput.NO_CACHE).join();
        }
    }

    private LanguageProvider language(PackOutput output, String key, String value, Runnable onGenerate) {
        return new LanguageProvider(output, "hello_multiver", "en_us") {
            @Override
            protected void addTranslations() {
                onGenerate.run();
                add(key, value.formatted("1.20.1"));
            }
        };
    }
}
