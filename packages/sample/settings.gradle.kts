import io.github.yuu1111.mcmultiver.Loader

pluginManagement {
    includeBuild("../..") { name = "mc-multiver" }
    repositories {
        maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("io.github.yuu1111.mcmultiver") }

rootProject.name = "hello-multiver"
nodes {
    modId = "hello_multiver"
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    node("1.21.1", Loader.FABRIC)
    node("26.4.1", Loader.FABRIC)
    active = "26.4.1-neoforge"
    compat("example.LoaderInfo") {
        bind("1.21.1", Loader.NEOFORGE, "example.NeoForgeInfo")
        bind("26.4.1", Loader.NEOFORGE, "example.NeoForgeInfo")
        bind("1.21.1", Loader.FABRIC, "example.FabricInfo")
        bind("26.4.1", Loader.FABRIC, "example.FabricInfo")
    }
    compat("example.GreetingScreen") {
        bind("1.21.1", Loader.FABRIC, "example.LegacyGreetingScreen")
        bind("26.4.1", Loader.FABRIC, "example.ClientGreetingScreen")
        bind("1.21.1", Loader.NEOFORGE, "example.LegacyGreetingScreen")
        bind("26.4.1", Loader.NEOFORGE, "example.ClientGreetingScreen")
    }
    compat("example.Translations") {
        bind("1.21.1", Loader.FABRIC, "example.FabricTranslations")
        bind("26.4.1", Loader.FABRIC, "example.FabricTranslations")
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
