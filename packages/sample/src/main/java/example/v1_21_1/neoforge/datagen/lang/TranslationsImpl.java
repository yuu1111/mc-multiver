package example.v1_21_1.neoforge.datagen.lang;

import example.datagen.lang.Translations;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

public final class TranslationsImpl implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            onGenerate.run();
            event.createProvider(output -> new LanguageProvider(output, "hello_multiver", "en_us") {
                @Override
                protected void addTranslations() {
                    add(key, value.formatted("1.21.1"));
                }
            });
        });
    }
}
