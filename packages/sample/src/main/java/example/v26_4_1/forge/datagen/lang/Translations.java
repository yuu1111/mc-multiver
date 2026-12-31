package example.v26_4_1.forge.datagen.lang;

import example.HelloMultiver;

import net.neoforged.bus.api.IEventBus;

public interface Translations {
    static void install(IEventBus bus) {
        TranslationsBinding.create().register(bus, "hello_multiver.greeting",
                "Hello from Minecraft %s!", HelloMultiver::logDatagenRuntime);
    }

    void register(IEventBus bus, String key, String value, Runnable onGenerate);
}
