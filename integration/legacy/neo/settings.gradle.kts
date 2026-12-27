import dev.mcmultiver.Loader

pluginManagement {
    includeBuild("..")
    repositories {
        maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("dev.mcmultiver") }

rootProject.name = "mce2e"
nodes {
    modId = "mce2e"
    node("1.21.1", Loader.NEOFORGE)
}
