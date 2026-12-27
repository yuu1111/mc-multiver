package example;

import net.neoforged.fml.common.Mod;

@Mod("hello_multiver")
public final class Hello {
    public Hello() {
        System.getLogger("hello_multiver").log(System.Logger.Level.INFO, "Hello from mc-multiver");
    }
}
