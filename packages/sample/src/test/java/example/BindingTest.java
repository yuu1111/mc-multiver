package example;

import example.client.screen.GreetingScreenBinding;
import example.platform.LoaderInfoBinding;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BindingTest {
    @Test
    void selectsTheDeclaredLoaderAndScreenForThisNode() {
        String node = System.getProperty("node");
        String loader = switch (node) {
            case "1.10.2-forge", "1.11.2-forge" -> "v1_11_2";
            case "1.12.2-forge" -> "v1_12_2";
            default -> node.endsWith("-fabric") ? "v26_4_1_fabric" : "v26_4_1_fml";
        };
        String screen = switch (node.split("-")[0]) {
            case "26.4.1" -> "v26_4_1";
            case "1.21.1", "1.20.1" -> "v1_21_1";
            case "1.19.2", "1.18.2", "1.17.1", "1.16.5" -> "v1_19_2";
            case "1.15.2", "1.14.4" -> "v1_15_2";
            case "1.13.2" -> "v1_13_2";
            case "1.12.2" -> "v1_12_2";
            case "1.11.2", "1.10.2" -> "v1_11_2";
            default -> throw new AssertionError("Unexpected node: " + node);
        };
        assertEquals("example.platform." + loader + ".LoaderInfoImpl",
                LoaderInfoBinding.create().getClass().getName());
        assertEquals("example.client.screen." + screen + ".GreetingScreenImpl",
                GreetingScreenBinding.create().getClass().getName());
    }
}
