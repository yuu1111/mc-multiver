import dev.mcmultiver.Loader

pluginManagement {
    includeBuild("..")
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("dev.mcmultiver") }

rootProject.name = "hello-multiver"
nodes {
    modId = "hello_multiver"
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    active = "26.4.1-neoforge"
    compat("example.GreetingScreen") {
        bind("1.21.1", Loader.NEOFORGE, "example.LegacyGreetingScreen")
        bind("26.4.1", Loader.NEOFORGE, "example.ClientGreetingScreen")
    }
    compat("example.Translations") {
        bind("1.21.1", Loader.NEOFORGE, "example.LegacyTranslations")
        bind("26.4.1", Loader.NEOFORGE, "example.ClientTranslations")
    }
}

renames {
    since("1.21.11") {
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
    }
}
