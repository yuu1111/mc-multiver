package example;

import net.neoforged.bus.api.IEventBus;

interface Translations {
    static void install(IEventBus bus) {
        TranslationsBinding.create().register(bus, "hello_multiver.greeting",
                "Hello from Minecraft %s!", Hello::logDatagenRuntime);
    }

    void register(IEventBus bus, String key, String value, Runnable onGenerate);
}
