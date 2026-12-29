package example;

import example.datagen.lang.Translations;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.common.Mod;

@Mod("hello_multiver")
public final class HelloMultiver {
    public HelloMultiver() {
        Translations.install(FMLJavaModLoadingContext.get().getModEventBus());
        ResourceKey<?> key = ResourceKey.createRegistryKey(new Identifier("hello_multiver:example"));
        Identifier id = key.identifier();
        System.getLogger("hello_multiver").log(System.Logger.Level.INFO, "Hello from " + id);
    }

    public static void logDatagenRuntime() {
        System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
    }
}
