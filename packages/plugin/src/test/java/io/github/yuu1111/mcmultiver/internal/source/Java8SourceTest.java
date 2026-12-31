package io.github.yuu1111.mcmultiver.internal.source;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Java8SourceTest {
    @Test
    void stripsOnlyTypeArgumentsMissingFromForge25(@TempDir Path root) throws Exception {
        Path file = root.resolve("Queries.java");
        Files.writeString(file, """
                import net.minecraft.world.item.crafting.Recipe;
                import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
                record Queries(java.util.List<Recipe<?>> recipes, AbstractContainerScreen<?> screen) {}
                """);
        var types = Map.of("net.minecraft.world.item.crafting.Recipe", "net.minecraft.item.crafting.IRecipe",
                "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen", "net.minecraft.client.gui.inventory.GuiContainer");
        var inputs = List.of(file.toFile());
        String mcpOnly = Java8Source.lower(inputs, List.of(), types, true).get(file);
        String generic = Java8Source.lower(inputs, List.of(), types, false).get(file);
        assertEquals("record Queries(java.util.List<IRecipe> recipes, GuiContainer screen) {}",
                mcpOnly.lines().toList().getLast());
        assertEquals("record Queries(java.util.List<IRecipe<?>> recipes, GuiContainer<?> screen) {}",
                generic.lines().toList().getLast());
    }

    @Test
    void preservesShortCircuitAndSingleEvaluationOnJava8(@TempDir Path root) throws Exception {
        Path file = root.resolve("Example.java");
        Files.writeString(file, """
                import java.util.*;
                public class Example {
                    static int calls;
                    static Object next() { calls++; return "ok"; }
                    public static String check() {
                        if (!(next() instanceof String value) || value.isBlank()) throw new AssertionError();
                        int n = switch (value) {
                            case "ok", "yes" -> { yield calls; }
                            default -> throw new AssertionError();
                        };
                        return switch (n) {
                            case 1 -> Map.of("k", value).get("k");
                            default -> "evaluated twice";
                        };
                    }
                }
                """);
        String code = Java8Source.lower(List.of(file.toFile()), List.of(), Map.of(), false).get(file);
        Files.writeString(file, code);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "8", file.toString()));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()})) {
            assertEquals("ok", loader.loadClass("Example").getMethod("check").invoke(null));
        }
    }
}
