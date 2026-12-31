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
    sourcePackage("example")
    modId = "hello_multiver"
    baseVersion = "26.4.1"
    val fabric = listOf("v26_4_1_fabric")
    val fabric120 = listOf("v1_20_1_fabric") + fabric
    val fabric119 = listOf("v1_19_2_fabric") + fabric120
    val fabric118 = listOf("v1_18_2_fabric") + fabric119
    val fml = listOf("v26_4_1_fml")
    val forge119 = listOf("v1_19_2_forge", "v1_20_1_entrypoint") + fml
    val forge118 = listOf("v1_18_2_forge") + forge119
    val fabric115 = listOf("v1_15_2", "v1_15_2_fabric", "v1_16_5", "v1_16_5_fabric") + fabric120
    val forge115 = listOf("v1_15_2", "v1_15_2_forge", "v1_16_5", "v1_16_5_forge", "v1_20_1_entrypoint") + fml
    val forge111 = listOf("v1_11_2", "v1_12_2", "v1_20_1_entrypoint")
    val versions = listOf("1.14.4", "1.15.2", "1.16.5", "1.17.1", "1.18.2", "1.19.2", "1.20.1", "1.21.1", "26.4.1")
    node("1.10.2", Loader.FORGE)
    node("1.11.2", Loader.FORGE)
    node("1.12.2", Loader.FORGE)
    node("1.13.2", Loader.FORGE)
    for (version in versions) {
        node(version, forgeLoader(version))
        node(version, Loader.FABRIC)
    }
    modules("1.14.4", Loader.FABRIC, fabric115)
    modules("1.15.2", Loader.FABRIC, fabric115)
    modules("1.16.5", Loader.FABRIC, listOf("v1_16_5", "v1_16_5_fabric", "v1_17_1_fabric") + fabric120 + "v1_19_2")
    modules("1.17.1", Loader.FABRIC, listOf("v1_17_1_fabric") + fabric118 + "v1_19_2")
    modules("1.18.2", Loader.FABRIC, fabric118 + "v1_19_2")
    modules("1.19.2", Loader.FABRIC, fabric119 + "v1_19_2")
    modules("1.20.1", Loader.FABRIC, fabric120 + "v1_21_1")
    modules("1.21.1", Loader.FABRIC, fabric + "v1_21_1")
    modules("26.4.1", Loader.FABRIC, fabric + "v26_4_1")
    modules("1.10.2", Loader.FORGE, listOf("v1_10_2") + forge111)
    modules("1.11.2", Loader.FORGE, forge111)
    modules("1.12.2", Loader.FORGE, listOf("v1_12_2", "v1_15_2", "v1_20_1_entrypoint"))
    modules("1.13.2", Loader.FORGE, listOf("v1_13_2", "v1_14_4_forge") + forge115)
    modules("1.14.4", Loader.FORGE, listOf("v1_14_4_forge") + forge115)
    modules("1.15.2", Loader.FORGE, forge115)
    modules("1.16.5", Loader.FORGE, listOf("v1_16_5", "v1_16_5_forge", "v1_20_1_entrypoint", "v1_19_2") + fml)
    modules("1.17.1", Loader.FORGE, listOf("v1_17_1_forge") + forge118 + "v1_19_2")
    modules("1.18.2", Loader.FORGE, forge118 + "v1_19_2")
    modules("1.19.2", Loader.FORGE, forge119 + "v1_19_2")
    modules("1.20.1", Loader.NEOFORGE, listOf("v1_20_1_neoforge", "v1_20_1_entrypoint", "v1_21_1") + fml)
    modules("1.21.1", Loader.NEOFORGE, listOf("v1_21_1_neoforge", "v26_4_1_entrypoint", "v1_21_1") + fml)
    modules("26.4.1", Loader.NEOFORGE, listOf("v26_4_1_neoforge", "v26_4_1_entrypoint", "v26_4_1") + fml)
    active = "26.4.1-neoforge"
    compat("example.platform.LoaderInfo") {
        bind("1.10.2", Loader.FORGE, "example.platform.v1_11_2.LoaderInfoImpl")
        bind("1.11.2", Loader.FORGE, "example.platform.v1_11_2.LoaderInfoImpl")
        bind("1.12.2", Loader.FORGE, "example.platform.v1_12_2.LoaderInfoImpl")
        bind("1.13.2", Loader.FORGE, "example.platform.v26_4_1_fml.LoaderInfoImpl")
        for (version in versions) {
            bind(version, forgeLoader(version), "example.platform.v26_4_1_fml.LoaderInfoImpl")
            bind(version, Loader.FABRIC, "example.platform.v26_4_1_fabric.LoaderInfoImpl")
        }
    }
    compat("example.client.screen.GreetingScreen") {
        bind("1.10.2", Loader.FORGE, "example.client.screen.v1_11_2.GreetingScreenImpl")
        bind("1.11.2", Loader.FORGE, "example.client.screen.v1_11_2.GreetingScreenImpl")
        bind("1.12.2", Loader.FORGE, "example.client.screen.v1_12_2.GreetingScreenImpl")
        bind("1.13.2", Loader.FORGE, "example.client.screen.v1_13_2.GreetingScreenImpl")
        for (version in versions) {
            val screen = when (version) {
                "26.4.1" -> "v26_4_1"
                "1.21.1", "1.20.1" -> "v1_21_1"
                "1.19.2", "1.18.2", "1.17.1", "1.16.5" -> "v1_19_2"
                "1.15.2", "1.14.4" -> "v1_15_2"
                else -> error("Missing screen for $version")
            }
            bindVersion(version, "example.client.screen.$screen.GreetingScreenImpl")
        }
    }
    compat("example.datagen.lang.Translations") {
        bind("1.10.2", Loader.FORGE, "example.datagen.lang.v1_11_2.TranslationsImpl")
        bind("1.11.2", Loader.FORGE, "example.datagen.lang.v1_11_2.TranslationsImpl")
        bind("1.12.2", Loader.FORGE, "example.datagen.lang.v1_12_2.TranslationsImpl")
        bind("1.13.2", Loader.FORGE, "example.datagen.lang.v1_13_2.TranslationsImpl")
        for (version in versions) {
            val translations = when (version) {
                "26.4.1" -> "v26_4_1_neoforge"
                "1.21.1" -> "v1_21_1_neoforge"
                "1.20.1" -> "v1_20_1_neoforge"
                "1.19.2", "1.18.2", "1.17.1" -> "v1_19_2_forge"
                "1.16.5", "1.15.2", "1.14.4" -> "v1_16_5_forge"
                else -> error("Missing translations for $version")
            }
            bind(version, forgeLoader(version), "example.datagen.lang.$translations.TranslationsImpl")
            val fabricTranslations = when (version) {
                "1.16.5", "1.15.2", "1.14.4" -> "v1_16_5_fabric"
                else -> "v26_4_1_fabric"
            }
            bind(version, Loader.FABRIC, "example.datagen.lang.$fabricTranslations.TranslationsImpl")
        }
    }
}

renames {
    since("1.21.1") {
        type("net.minecraftforge.fml.ModList", "net.neoforged.fml.ModList")
        type("net.minecraftforge.eventbus.api.IEventBus", "net.neoforged.bus.api.IEventBus")
    }
}
