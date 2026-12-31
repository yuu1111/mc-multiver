package example.datagen.lang.v1_13_2;

import example.datagen.lang.Translations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.google.gson.JsonObject;
import net.minecraft.data.DirectoryCache;
import net.minecraft.data.IDataProvider;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.versions.mcp.MCPVersion;

public final class TranslationsImpl implements Translations {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory == null || directory.trim().isEmpty()) {
            return;
        }
        Path output = Paths.get(directory);
        IDataProvider language = new IDataProvider() {
            @Override
            public void act(DirectoryCache cache) throws IOException {
                onGenerate.run();
                JsonObject entries = new JsonObject();
                entries.addProperty(key, String.format(value, MCPVersion.getMCVersion()));
                byte[] data = entries.toString().getBytes(StandardCharsets.UTF_8);
                Path file = output.resolve("assets/hello_multiver/lang/en_us.json");
                Files.createDirectories(file.getParent());
                Files.write(file, data);
                cache.func_208316_a(file, HASH_FUNCTION.hashBytes(data).toString());
            }

            @Override
            public String getName() {
                return "Hello Multiver en_us";
            }
        };
        try {
            language.act(new DirectoryCache(output, "cache"));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
