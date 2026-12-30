package example.v1_17_1_fabric;

class HelloMultiverMethods {
    @Override
    public void onInitialize() {
        ResourceKey<?> key = ResourceKey.createRegistryKey(new ResourceLocation("hello_multiver:example"));
        if (!key.location.equals(key.location())) {
            throw new IllegalStateException("AW field mismatch");
        }
        if (!LoaderInfo.installed("fabric")) {
            throw new IllegalStateException("Fabric API not loaded");
        }
        System.out.println(TranslationsBinding.create().greeting());
        System.out.println("hello_multiver Fabric AW applied: " + key.location);
        if (System.getProperty("hello_multiver.datagen") != null) {
            HelloDatagen.generateIfRequested();
        }
    }
}
