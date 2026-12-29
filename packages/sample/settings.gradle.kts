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
    val forgeLoaders = mapOf(
        "1.18.2" to Loader.FORGE,
        "1.19.2" to Loader.FORGE,
        "1.20.1" to Loader.NEOFORGE,
        "1.21.1" to Loader.NEOFORGE,
        "26.4.1" to Loader.NEOFORGE,
    )
    versionGroup("legacy", listOf("1.18.2", "1.19.2", "1.20.1"))
    versionSubgroup("poseStack", "legacy", listOf("1.18.2", "1.19.2"))
    referenceGroup("legacy")
    for ((version, forge) in forgeLoaders) {
        node(version, forge)
        node(version, Loader.FABRIC)
    }
    active = "26.4.1-neoforge"
    compat("example.platform.LoaderInfo") {
        for ((version, forge) in forgeLoaders) {
            bind(version, forge, "example.platform.NeoForgeInfo")
            bind(version, Loader.FABRIC, "example.platform.FabricInfo")
        }
    }
    compat("example.client.screen.GreetingScreen") {
        for ((version, forge) in forgeLoaders) {
            val screen = if (version == "26.4.1") "ClientGreetingScreen" else "LegacyGreetingScreen"
            bind(version, forge, "example.client.screen.$screen")
            bind(version, Loader.FABRIC, "example.client.screen.$screen")
        }
    }
    compat("example.datagen.lang.Translations") {
        for ((version, forge) in forgeLoaders) {
            val translations = if (version == "26.4.1") "ClientTranslations" else "LegacyTranslations"
            bind(version, forge, "example.datagen.lang.$translations")
            bind(version, Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        }
    }
}

renames {
    since("1.21.11") {
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
    }
}
