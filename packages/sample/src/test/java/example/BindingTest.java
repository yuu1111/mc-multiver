package example;

import example.client.screen.GreetingScreenBinding;
import example.platform.LoaderInfoBinding;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BindingTest {
    @Test
    void selectsTheDeclaredLoaderAndScreenForThisNode() {
        String node = System.getProperty("node");
        String loader = node.endsWith("-fabric") ? "fabric" : "forge";
        String screen = switch (node.split("-")[0]) {
            case "26.4.1" -> "v26_4_1";
            case "1.21.1", "1.20.1" -> "v1_21_1";
            default -> "v1_19_2";
        };
        assertEquals("example.platform.v26_4_1_" + loader + ".LoaderInfoImpl",
                LoaderInfoBinding.create().getClass().getName());
        assertEquals("example.client.screen." + screen + ".GreetingScreenImpl",
                GreetingScreenBinding.create().getClass().getName());
    }
}
