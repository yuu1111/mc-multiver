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

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "hello-multiver"
nodes {
    modId = "hello_multiver"
    versionGroup("legacy", listOf("1.19.2", "1.20.1"))
    node("1.21.1", Loader.NEOFORGE)
    node("1.19.2", Loader.FORGE)
    node("1.20.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    node("1.21.1", Loader.FABRIC)
    node("1.19.2", Loader.FABRIC)
    node("1.20.1", Loader.FABRIC)
    node("26.4.1", Loader.FABRIC)
    active = "26.4.1-neoforge"
    compat("example.platform.LoaderInfo") {
        bind("1.21.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("1.19.2", Loader.FORGE, "example.platform.NeoForgeInfo")
        bind("1.20.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("26.4.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("1.21.1", Loader.FABRIC, "example.platform.FabricInfo")
        bind("1.19.2", Loader.FABRIC, "example.platform.FabricInfo")
        bind("1.20.1", Loader.FABRIC, "example.platform.FabricInfo")
        bind("26.4.1", Loader.FABRIC, "example.platform.FabricInfo")
    }
    compat("example.client.screen.GreetingScreen") {
        bind("1.21.1", Loader.FABRIC, "example.client.screen.LegacyGreetingScreen")
        bind("1.19.2", Loader.FABRIC, "example.client.screen.LegacyGreetingScreen")
        bind("1.20.1", Loader.FABRIC, "example.client.screen.LegacyGreetingScreen")
        bind("26.4.1", Loader.FABRIC, "example.client.screen.ClientGreetingScreen")
        bind("1.21.1", Loader.NEOFORGE, "example.client.screen.LegacyGreetingScreen")
        bind("1.19.2", Loader.FORGE, "example.client.screen.LegacyGreetingScreen")
        bind("1.20.1", Loader.NEOFORGE, "example.client.screen.LegacyGreetingScreen")
        bind("26.4.1", Loader.NEOFORGE, "example.client.screen.ClientGreetingScreen")
    }
    compat("example.datagen.lang.Translations") {
        bind("1.21.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("1.19.2", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("1.20.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("26.4.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("1.21.1", Loader.NEOFORGE, "example.datagen.lang.LegacyTranslations")
        bind("1.19.2", Loader.FORGE, "example.datagen.lang.LegacyTranslations")
        bind("1.20.1", Loader.NEOFORGE, "example.datagen.lang.LegacyTranslations")
        bind("26.4.1", Loader.NEOFORGE, "example.datagen.lang.ClientTranslations")
    }
}

renames {
    since("1.21.11") {
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
    }
}
