package example.v26_4_1.entrypoint;

import example.datagen.lang.Translations;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod("hello_multiver")
public final class HelloMultiver {
    public HelloMultiver(IEventBus bus) {
        Translations.install(bus);
        ResourceKey<?> key = ResourceKey.createRegistryKey(Identifier.parse("hello_multiver:example"));
        Identifier id = key.identifier();
        System.getLogger("hello_multiver").log(System.Logger.Level.INFO, "Hello from " + id);
    }

    public static void logDatagenRuntime() {
        System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
    }
}
