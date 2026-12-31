package example.v1_15_2.fabric;

class HelloMultiverMethods {
    @Override
    public void onInitialize() {
        ResourceLocation id = new ResourceLocation("hello_multiver:example");
        if (!id.path.equals(id.getPath())) {
            throw new IllegalStateException("AW field mismatch");
        }
        if (!LoaderInfo.installed("fabric")) {
            throw new IllegalStateException("Fabric API not loaded");
        }
        System.out.println(TranslationsBinding.create().greeting());
        System.out.println("hello_multiver Fabric AW applied: " + id);
        HelloDatagen.generateIfRequested();
    }
}
