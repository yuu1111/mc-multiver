package example.datagen.lang;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

final class LegacyTranslations implements Translations {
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
