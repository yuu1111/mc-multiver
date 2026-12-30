package example.datagen.v26_4_1_neoforge;

import example.HelloMultiver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;

@EventBusSubscriber(modid = "hello_multiver")
public record ServerRecipes(PackOutput output) implements DataProvider {
    @SubscribeEvent
    public static void generate(GatherDataEvent.Server event) {
        HelloMultiver.logDatagenRuntime();
        event.addProvider(ServerRecipes::new);
    }

    @Override
    public String getName() {
        return "hello_multiver recipes";
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        Path path = output.createPathProvider(PackOutput.Target.DATA_PACK, "recipe")
                .json(Identifier.parse("hello_multiver:sticks_from_bamboo"));
        JsonObject recipe = new JsonObject();
        recipe.addProperty("type", "minecraft:crafting_shapeless");
        JsonArray ingredients = new JsonArray();
        ingredients.add("minecraft:bamboo");
        ingredients.add("minecraft:bamboo");
        recipe.add("ingredients", ingredients);
        JsonObject result = new JsonObject();
        result.addProperty("id", "minecraft:stick");
        result.addProperty("count", 1);
        recipe.add("result", result);
        return DataProvider.saveStable(cache, recipe, path);
    }
}
