package example.datagen.lang;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

final class ClientTranslations implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent.Client event) -> {
            onGenerate.run();
            event.addProvider(output -> new LanguageProvider(output, "en_us") {
                @Override
                protected void addTranslations() {
                    add(key, value.formatted("26.4.1"));
                }
            });
        });
    }
}
