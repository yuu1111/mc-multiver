package example.datagen.lang;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.data.LanguageProvider;
import net.minecraftforge.data.event.GatherDataEvent;

final class LegacyTranslations implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            onGenerate.run();
            event.getGenerator().addProvider(event.includeClient(),
                    new LanguageProvider(event.getGenerator().getPackOutput(), "hello_multiver", "en_us") {
                @Override
                protected void addTranslations() {
                    add(key, value.formatted("1.20.1"));
                }
            });
        });
    }
}
