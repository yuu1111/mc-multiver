package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.access.AccessSetup;
import io.github.yuu1111.mcmultiver.internal.loader.FabricAdapter;
import io.github.yuu1111.mcmultiver.internal.loader.FabricDatagen;
import io.github.yuu1111.mcmultiver.internal.loader.NeoForgeDatagen;
import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;
import io.github.yuu1111.mcmultiver.internal.source.SourcePipeline;

import java.util.List;

import net.neoforged.moddevgradle.dsl.ModDevExtension;
import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.Delete;
import org.gradle.api.tasks.SourceSet;
import org.gradle.jvm.tasks.Jar;
import org.gradle.language.jvm.tasks.ProcessResources;

record GeneratedNode(Project project, NodeTarget target, NodeProjects projects) {
    void configure(SourcePipeline sources) {
        Nodes nodes = projects.nodes();
        String modId = nodes.getModId();
        project.getPluginManager().apply("java");
        boolean fabric = target.loader() == Loader.FABRIC;
        if (fabric) {
            FabricAdapter.apply(project, target);
        } else if (!target.usesForgeGradle()) {
            project.getPluginManager().apply(target.usesForgeToolchain()
                    ? "net.neoforged.moddev.legacyforge" : "net.neoforged.moddev");
        }
        project.getRepositories().mavenCentral();
        JavaPluginExtension java = NodeProjects.configureToolchain(project, target);
        if (fabric) {
            FabricAdapter.access(project, target, sources.rows(), nodes.modules(target));
        } else if (target.usesForgeGradle()) {
            AccessSetup.configureForgeGradle(project, target, sources.rows(), nodes.modules(target));
            ForgeGradle.compileWithAccess(project, target);
        } else {
            ModDevExtension neo = neoForge();
            if (neo instanceof LegacyForgeExtension forge) {
                forge.enable(NodeProjects.forgeSettings(target));
            } else {
                ((NeoForgeExtension) neo).setVersion(target.dependency());
            }
            AccessSetup.configureTransformer(project, neo, sources.rows(), nodes.modules(target));
        }

        SourceSet main = java.getSourceSets().getByName("main");
        configureTests(java, main);
        sources.configureGenerated(project);

        if (modId != null) {
            configureMod(modId, main);
        }
        configureResources();
        configureArchive(main);
    }

    private ModDevExtension neoForge() {
        if (target.usesForgeToolchain()) {
            return project.getExtensions().getByType(LegacyForgeExtension.class);
        }
        return project.getExtensions().getByType(NeoForgeExtension.class);
    }

    private void configureMod(String modId, SourceSet main) {
        if (target.loader() == Loader.FABRIC) {
            FabricAdapter.metadata(project, target, modId);
            FabricDatagen.configure(project, target, modId);
        } else if (ForgeDevelopment.supports(target)) {
            ForgeDevelopment.datagen(project, target, modId, main);
        } else if (!target.usesForgeGradle()) {
            ModDevExtension neo = neoForge();
            neo.getMods().create(modId, mod -> mod.sourceSet(main));
            NeoForgeDatagen.configure(project, target, modId, neo);
        }
    }

    private void configureResources() {
        project.getTasks().named("processResources", ProcessResources.class, task -> {
            task.getInputs().property("minecraft", target.minecraft());
            if (target.usesForgeToolchain()) {
                task.exclude("META-INF/neoforge.mods.toml");
            }
            String metadata = target.usesForgeToolchain() ? "META-INF/mods.toml" : "META-INF/neoforge.mods.toml";
            task.filesMatching(metadata, file ->
                    file.filter(line -> line.replace("${minecraft}", target.minecraft())));
        });
    }

    private void configureTests(JavaPluginExtension java, SourceSet main) {
        Project root = project.getRootProject();
        SourceSet test = java.getSourceSets().getByName("test");
        test.getJava().setSrcDirs(List.of(root.file("src/test/java")));
        test.getResources().setSrcDirs(List.of(root.file("src/test/resources")));
        if (target.loader() != Loader.FABRIC) {
            test.setCompileClasspath(test.getCompileClasspath().plus(main.getCompileClasspath()));
            test.setRuntimeClasspath(test.getRuntimeClasspath().plus(main.getCompileClasspath()));
        }
    }

    private void configureArchive(SourceSet main) {
        Project root = project.getRootProject();
        String archive = root.getName() + "-" + target.id() + ".jar";
        project.getTasks().named("clean", Delete.class, task ->
                task.delete(root.getLayout().getBuildDirectory().file("libs/" + archive)));
        String artifact = target.remapped() ? "remapJar" : "jar";
        if (target.usesForgeToolchain()) {
            artifact = "reobfJar";
        }
        project.getTasks().named(artifact, Jar.class, task -> {
            task.getArchiveFileName().set(archive);
            task.getDestinationDirectory().set(root.getLayout().getBuildDirectory().dir("libs"));
        });
        Artifacts.register(project, target, projects, main, artifact);
    }
}
