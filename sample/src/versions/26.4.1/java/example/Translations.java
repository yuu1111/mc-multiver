package example;

import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

final class Translations {
    static void generate(GatherDataEvent.Client event) {
        Hello.logDatagenRuntime();
        event.addProvider(output -> new LanguageProvider(output, "en_us") {
            @Override protected void addTranslations() {
                add("hello_multiver.greeting", "Hello from Minecraft 26.4.1!");
            }
        });
    }
}
