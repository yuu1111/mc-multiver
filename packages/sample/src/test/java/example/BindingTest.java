package example;

import example.client.screen.GreetingScreenBinding;
import example.platform.LoaderInfoBinding;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BindingTest {
    @Test
    void selectsTheDeclaredLoaderAndScreenForThisNode() {
        String node = System.getProperty("node");
        assertEquals(node.endsWith("-fabric") ? "FabricInfo" : "NeoForgeInfo",
                LoaderInfoBinding.create().getClass().getSimpleName());
        assertEquals(node.startsWith("1.21.1-") ? "LegacyGreetingScreen" : "ClientGreetingScreen",
                GreetingScreenBinding.create().getClass().getSimpleName());
    }
}
