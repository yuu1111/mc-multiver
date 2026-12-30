package example.datagen.v1_18_2_fabric;

import net.minecraft.data.HashCache;

class HelloDatagenMethods {
    public static void generateIfRequested() {
        String directory = System.getProperty("hello_multiver.datagen");
        if (directory != null && !directory.isBlank()) {
            ModContainer mod = FabricLoader.getInstance().getModContainer("hello_multiver").orElseThrow();
            try {
                Path output = Path.of(directory);
                language(new FabricDataGenerator(output, mod, false)).run(new HashCache(output, "cache"));
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
    }
}
