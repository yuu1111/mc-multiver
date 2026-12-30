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
    val poseStack = listOf("1.18.2", "1.19.2")
    val legacy = poseStack + "1.20.1"
    val versions = legacy + listOf("1.21.1", "26.4.1")
    versionGroup("legacy", legacy)
    versionSubgroup("poseStack", "legacy", poseStack)
    referenceGroup("legacy")
    for (version in versions) {
        node(version, forgeLoader(version))
        node(version, Loader.FABRIC)
    }
    active = "26.4.1-neoforge"
    compat("example.platform.LoaderInfo") {
        for (version in versions) {
            bind(version, forgeLoader(version), "example.platform.NeoForgeInfo")
            bind(version, Loader.FABRIC, "example.platform.FabricInfo")
        }
    }
    compat("example.client.screen.GreetingScreen") {
        bindGroup("legacy", "example.client.screen.LegacyGreetingScreen")
        bindVersion("1.21.1", "example.client.screen.LegacyGreetingScreen")
        bindVersion("26.4.1", "example.client.screen.ClientGreetingScreen")
    }
    compat("example.datagen.lang.Translations") {
        for (version in versions) {
            val translations = if (version == "26.4.1") "ClientTranslations" else "LegacyTranslations"
            bind(version, forgeLoader(version), "example.datagen.lang.$translations")
            bind(version, Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        }
    }
}

renames {
    since("1.21.1") {
        type("net.minecraftforge.fml.ModList", "net.neoforged.fml.ModList")
        type("net.minecraftforge.eventbus.api.IEventBus", "net.neoforged.bus.api.IEventBus")
    }
}
