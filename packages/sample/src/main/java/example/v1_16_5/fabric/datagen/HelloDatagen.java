package example.v1_16_5.fabric.datagen;

import example.DatagenRuntime;
import example.datagen.lang.TranslationsBinding;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.data.DataProvider;
import net.minecraft.data.HashCache;

public final class HelloDatagen {
    private HelloDatagen() {}

    public static void generateIfRequested() {
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory == null || directory.trim().isEmpty()) {
            return;
        }
        DatagenRuntime.log();
        JsonObject entries = new JsonObject();
        entries.addProperty("hello_multiver.greeting", TranslationsBinding.create().greeting());
        Path output = Paths.get(directory);
        try {
            DataProvider.save(new GsonBuilder().setPrettyPrinting().create(), new HashCache(output, "cache"),
                    entries, output.resolve("assets/hello_multiver/lang/en_us.json"));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        if (Boolean.getBoolean("hello_multiver.datagen.only")) {
            System.exit(0);
        }
    }
}
