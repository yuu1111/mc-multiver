package example;

import example.datagen.lang.Translations;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod("hello_multiver")
public final class HelloMultiver {
    public HelloMultiver() {
        Translations.install(FMLJavaModLoadingContext.get().getModEventBus());
        ResourceKey<?> key = ResourceKey.createRegistryKey(new Identifier("hello_multiver:example"));
        Identifier id = key.identifier();
        if (FMLEnvironment.production) {
            try {
                Object field = ResourceKey.class.getField("f_135777_").get(key);
                if (!id.equals(field)) {
                    throw new IllegalStateException("AT field mismatch");
                }
                System.out.println("hello_multiver " + loaderName() + " AT applied: " + field);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("ResourceKey.location was not made public", ex);
            }
        }
        System.getLogger("hello_multiver").log(System.Logger.Level.INFO, "Hello from " + id);
    }

    private static String loaderName() {
        return "NeoForge";
    }

    public static void logDatagenRuntime() {
        System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
    }
}
