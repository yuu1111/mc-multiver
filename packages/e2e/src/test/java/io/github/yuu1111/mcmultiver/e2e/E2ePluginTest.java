package io.github.yuu1111.mcmultiver.e2e;

import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.*;

class E2ePluginTest {
    @TempDir
    Path root;

    @BeforeEach
    void fixture() throws IOException {
        Files.writeString(root.resolve("settings.gradle"), "include '1.21.1-fabric', '26.4.1-neoforge', '1.19.2-forge'");
        for (String node : new String[]{"1.21.1-fabric", "26.4.1-neoforge", "1.19.2-forge"})
            Files.createDirectory(root.resolve(node));
        Files.writeString(root.resolve("build.gradle"), """
                plugins { id 'io.github.yuu1111.mcmultiver.e2e' }
                subprojects {
                    apply plugin: 'java'
                    tasks.jar {
                        archiveFileName = project.name + '.jar'
                        destinationDirectory = rootProject.layout.buildDirectory.dir('libs')
                    }
                }
                project(':1.19.2-forge') {
                    tasks.register('reobfJar', Jar) {
                        archiveFileName = 'reobfuscated.jar'
                        destinationDirectory = rootProject.layout.buildDirectory.dir('libs')
                    }
                }
                project(':1.21.1-fabric') {
                    tasks.register('remapJar', Jar) {
                        archiveFileName = 'mapped.jar'
                        destinationDirectory = rootProject.layout.buildDirectory.dir('libs')
                    }
                }
                """);
        Files.writeString(root.resolve("scenario file.json"), "{}");
        var repo = Files.createDirectory(root.resolve("runner root"));
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, Probe.class.getName());
        String path = Probe.class.getName().replace('.', '/') + ".class";
        try (var jar = new JarOutputStream(Files.newOutputStream(repo.resolve("runner.jar")), manifest);
             var bytes = Probe.class.getResourceAsStream("/" + path)) {
            jar.putNextEntry(new JarEntry(path));
            bytes.transferTo(jar);
        }
    }

    private GradleRunner run(String node, boolean dev) {
        return GradleRunner.create().withPluginClasspath().withProjectDir(root.toFile()).withArguments(
                "mcE2e", "-PmcE2e.node=" + node, "-PmcE2e.devJar=" + dev, "-PmcE2e.repoRoot=runner root",
                "-PmcE2e.runnerJar=runner root/runner.jar", "-PmcE2e.scenario=scenario file.json", "--offline");
    }

    @Test
    void runnerReceivesOnlyTheSelectedArchiveAcrossSwitches() throws IOException {
        var libs = Files.createDirectories(root.resolve("build/libs"));
        Files.writeString(libs.resolve("stale.jar"), "old");
        assertTrue(run("1.21.1-fabric", false).build().getOutput().contains("fabric: [mapped.jar]"));
        assertFalse(Files.exists(libs.resolve("26.4.1-neoforge.jar")));
        assertTrue(run("1.21.1-fabric", true).build().getOutput().contains("fabric: [1.21.1-fabric.jar]"));
        assertTrue(run("26.4.1-neoforge", false).build().getOutput().contains("neoforge: [26.4.1-neoforge.jar]"));
        assertEquals("old", Files.readString(libs.resolve("stale.jar")));
    }

    @Test
    void forgeUsesNamedClassesForDevelopmentAndReobfuscatedClassesForProduction() throws IOException {
        var runner = run("1.19.2-forge", false);
        assertTrue(runner.build().getOutput().contains("1.19.2-forge: [1.19.2-forge.jar]"));
        Files.createFile(root.resolve("client.json"));
        var args = new java.util.ArrayList<>(runner.getArguments());
        args.add("-PmcE2e.productionClient=client.json");
        assertTrue(runner.withArguments(args).build().getOutput().contains("1.19.2-forge: [reobfuscated.jar]"));
    }

    @Test
    void taskDiscoveryRequiresNoLocalRunnerSettings() {
        var runner = GradleRunner.create().withPluginClasspath().withProjectDir(root.toFile());
        assertTrue(runner.withArguments("tasks", "--all", "--offline").build().getOutput().contains("mcE2e"));
        String failure = run("", false).buildAndFail().getOutput();
        assertTrue(failure.contains("-PmcE2e.node"), failure);
    }

    @Test
    void unknownNodeWithValidLoaderReportsTheRequestedId() {
        String failure = run("missing-fabric", false).buildAndFail().getOutput();
        assertTrue(failure.contains("Unknown mcE2e node: missing-fabric"), failure);
    }

    @Test
    void runnerFailureFailsGradle() throws IOException {
        Files.writeString(root.resolve("scenario file.json"), "fail");
        assertTrue(run("1.21.1-fabric", false).buildAndFail().getOutput().contains("non-zero exit value 42"));
    }

    public static class Probe {
        public static void main(String[] args) throws IOException {
            var values = java.util.List.of(args);
            if (!values.getFirst().equals("run") || !values.contains("--headless")
                    || !Path.of(values.get(values.indexOf("--repo-root") + 1)).equals(Path.of("").toAbsolutePath()))
                throw new IllegalArgumentException(values.toString());
            String loader = values.get(values.indexOf("--loader") + 1);
            try (var files = Files.list(Path.of(System.getenv("MCE2E_MODS_DIR")))) {
                System.out.println(System.getenv("MCE2E_MINECRAFT") + "-" + loader + ": " + files.map(Path::getFileName).toList());
            }
            if (Files.readString(Path.of(values.get(values.indexOf("--scenario") + 1))).equals("fail")) System.exit(42);
        }
    }
}
