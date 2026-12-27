package example;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod("hello_multiver")
public final class Hello {
    static void logDatagenRuntime() {
        System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
    }

    public Hello(IEventBus bus) {
        bus.addListener(Translations::generate);
        var key = ResourceKey.createRegistryKey(Identifier.parse("hello_multiver:example"));
        Identifier id = key.identifier();
        System.getLogger("hello_multiver").log(System.Logger.Level.INFO, "Hello from " + id);
    }
}
