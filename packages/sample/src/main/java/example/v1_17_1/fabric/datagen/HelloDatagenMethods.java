package example.v1_17_1.fabric.datagen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.data.DataProvider;

class HelloDatagenMethods {
    private static DataProvider language(FabricDataGenerator generator) {
        return new DataProvider() {
            @Override
            public void run(HashCache cache) throws IOException {
                System.out.println("hello_multiver datagen pid=" + ProcessHandle.current().pid()
                        + " java=" + Runtime.version() + " home=" + System.getProperty("java.home"));
                JsonObject entries = new JsonObject();
                entries.addProperty("hello_multiver.greeting", TranslationsBinding.create().greeting());
                DataProvider.save(new GsonBuilder().setPrettyPrinting().create(), cache, entries,
                        generator.getOutputFolder().resolve("assets/hello_multiver/lang/en_us.json"));
            }

            @Override
            public String getName() {
                return "Hello Multiver translations";
            }
        };
    }
}
