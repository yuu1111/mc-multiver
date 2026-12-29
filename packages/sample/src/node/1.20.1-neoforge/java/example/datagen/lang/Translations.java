package example.datagen.lang;

import example.HelloMultiver;

import net.minecraftforge.eventbus.api.IEventBus;

public interface Translations {
    static void install(IEventBus bus) {
        TranslationsBinding.create().register(bus, "hello_multiver.greeting",
                "Hello from Minecraft %s!", HelloMultiver::logDatagenRuntime);
    }

    void register(IEventBus bus, String key, String value, Runnable onGenerate);
}
