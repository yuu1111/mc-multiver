package example.datagen.lang.v1_18_2_forge;

import net.minecraft.data.HashCache;

class TranslationsImplMethods {
    @Override
    public void register(IEventBus bus, String key, String value, Runnable onGenerate) {
        bus.addListener((GatherDataEvent event) -> {
            if (event.includeClient()) {
                event.getGenerator().addProvider(language(event.getGenerator(), key, value, onGenerate));
            }
        });
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            try {
                Path output = Path.of(directory);
                DataGenerator generator = new DataGenerator(output, List.of());
                language(generator, key, value, onGenerate).run(new HashCache(output, "cache"));
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
    }
}
