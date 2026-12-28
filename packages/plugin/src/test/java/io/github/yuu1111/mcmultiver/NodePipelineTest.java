package io.github.yuu1111.mcmultiver;

import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static java.nio.file.Files.*;
import static org.junit.jupiter.api.Assertions.*;

class NodePipelineTest {
    @TempDir
    Path root;

    private void write(String relative, String text) throws IOException {
        var file = root.resolve(relative);
        createDirectories(file.getParent());
        writeString(file, text);
    }

    @Test
    void referenceIndexFollowsClasspathOrderAcrossBuilds() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'mod'
                nodes.node('1.21.1', Loader.NEOFORGE, '21.1.269', ':mod')
                """);
        write("mod/build.gradle", """
                plugins { id 'java' }
                sourceSets.main.compileClasspath = files(providers.gradleProperty('order').get().split(','))
                """);
        write("mod/a/game/T.class", "first");
        write("mod/b/game/T.class", "second");
        var runner = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath();
        var index = root.resolve("mod/build/multiver/reference.txt");
        runner.withArguments(":mod:multiverReference", "-Porder=a,b", "--offline").build();
        var original = readAllLines(index);
        assertEquals(2, original.size());
        runner.withArguments(":mod:multiverReference", "-Porder=b,a", "--offline").build();
        assertEquals(original.reversed(), readAllLines(index));
    }

    @Test
    void existingModulesCompileOverlayWithCorrectBindingsAndKeepIdeHeadersOutOfTheJar() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                rootProject.name = 'consumer'
                include 'old', 'current', 'support', 'oldApi', 'currentApi'
                nodes {
                    node('1.21.1', Loader.NEOFORGE, '21.1.269', ':old', ':support')
                    node('26.4.1', Loader.NEOFORGE, '26.4.1.5-beta', ':current')
                    compat('example.Api') {
                        bind('1.21.1', Loader.NEOFORGE, 'example.Older')
                        bind('26.4.1', Loader.NEOFORGE, 'example.Newer')
                    }
                }
                renames { since('1.21.11') { type('game.Legacy', 'game.Modern') } }
                """);
        write("build.gradle", """
                subprojects { apply plugin: 'java' }
                project(':currentApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(25) }
                project(':oldApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(21) }
                [project(':current'), project(':old')].each { mod ->
                    mod.dependencies.add('implementation', project(':' + mod.name + 'Api').sourceSets.main.output)
                }
                """);
        write("oldApi/src/main/java/game/Legacy.java", "package game; public class Legacy {}");
        write("currentApi/src/main/java/game/Modern.java", "package game; public class Modern {}");
        write("support/src/main/java/example/Support.java", "package example; public class Support {}");
        write("current/src/main/java/example/Local.java", "package example; public class Local {}");
        write("old/src/main/java/example/Local.java", "package example; public class Local {}");
        write("old/build.gradle", """
                sourceSets { fixture }
                tasks.register('fixtureJar', Jar) { archiveClassifier.set('fixture'); from sourceSets.fixture.output }
                multiverArtifacts.verify('fixtureJar', 'fixture')
                """);
        write("old/src/fixture/java/test/Fixture.java", "package test; public class Fixture {}");
        write("src/main/java/example/Api.java", "package example; public interface Api {}");
        write("src/main/java/example/Shared.java", """
                package example;
                public class Shared {
                    public game.Modern game;
                    public Local local;
                    public Api api = ApiBinding.create();
                }
                """);
        write("src/main/resources/edition", "current");
        write("src/version/1.21.1/resources/edition", "older");
        write("src/node/1.21.1-neoforge/java/example/Older.java", "package example; public class Older implements Api {}");
        write("src/node/26.4.1-neoforge/java/example/Newer.java", "package example; public class Newer implements Api {}");
        var result = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("verifyAll", "switchNode", "-Pmultiver.active=1.21.1-neoforge", "--offline",
                        "--parallel", "--no-configuration-cache", "--max-workers=2", "--warning-mode=fail", "-Dorg.gradle.java.installations.fromEnv=JDK21,JAVA_HOME_21_X64,JAVA_HOME")
                .build();
        assertNotNull(result.task(":old:verifyFixtureJar"));
        assertTrue(isRegularFile(root.resolve("old/build/ide/multiver-stubs/game/Modern.class")));
        assertTrue(readString(root.resolve("old/build/generated/renames/java/example/Shared.java")).contains("game.Legacy"));
        for (String name : java.util.List.of("old", "current", "support")) {
            try (var jar = new ZipFile(root.resolve(name + "/build/libs/" + name + ".jar").toFile())) {
                assertNull(jar.getEntry("game/Modern.class"));
                if (name.equals("support")) {
                    assertNotNull(jar.getEntry("example/Support.class"));
                    assertNull(jar.getEntry("example/ApiBinding.class"));
                    continue;
                }
                assertNotNull(jar.getEntry("example/Local.class"));
                assertNotNull(jar.getEntry("example/Shared.class"));
                assertNotNull(jar.getEntry("example/ApiBinding.class"));
                boolean old = name.equals("old");
                assertNotNull(jar.getEntry(old ? "example/Older.class" : "example/Newer.class"));
                try (var in = jar.getInputStream(jar.getEntry("edition"))) {
                    assertEquals(old ? "older" : "current", new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
    }
}
