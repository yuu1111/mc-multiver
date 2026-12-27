package example;

import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

final class Translations {
    static void generate(GatherDataEvent event) {
        Hello.logDatagenRuntime();
        event.createProvider(output -> new LanguageProvider(output, "hello_multiver", "en_us") {
            @Override protected void addTranslations() {
                add("hello_multiver.greeting", "Hello from Minecraft 1.21.1!");
            }
        });
    }
}
