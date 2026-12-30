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
    void existingProjectsExposeLoaderAndMajorFromTheEffectiveDependency() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'forge', 'legacy', 'current', 'fabric'
                nodes {
                    node('1.18.2', forgeLoader('1.18.2'), [':forge'])
                    node('1.20.1', forgeLoader('1.20.1'), [':legacy'])
                    node('26.4.1', forgeLoader('26.4.1'), '26.4.1.7-beta', ':current')
                    node('1.18.2', Loader.FABRIC, [':fabric'])
                }
                """);
        write("build.gradle", "subprojects { apply plugin: 'java' }");
        write("forge/build.gradle", "assert nodeLoader == 'forge' && nodeLoaderMajor == '40'");
        write("legacy/build.gradle", "assert nodeLoader == 'neoforge' && nodeLoaderMajor == '47'");
        write("current/build.gradle", "assert nodeLoader == 'neoforge' && nodeLoaderMajor == '26'");
        write("fabric/build.gradle", "assert nodeLoader == 'fabric' && !hasProperty('nodeLoaderMajor')");
        GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("help", "--offline").build();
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
    void groupReferenceAppliesRenamesThroughTheGroupLatestButNotBeyondIt() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'old', 'legacy', 'current'
                nodes {
                    versionGroup('mc1182To1211', ['1.18.2', '1.19.2', '1.20.1', '1.21.1'])
                    versionSubgroup('mc1182To1201', 'mc1182To1211', ['1.18.2', '1.19.2', '1.20.1'])
                    versionSubgroup('mc1182To1192', 'mc1182To1201', ['1.18.2', '1.19.2'])
                    referenceGroup('mc1182To1211')
                    node('1.18.2', Loader.FABRIC, [':old'])
                    node('1.21.1', Loader.FABRIC, [':legacy'])
                    node('26.4.1', Loader.FABRIC, [':current'])
                }
                renames {
                    since('1.21.1') { method('java.lang.String#trim', 'strip', '()Ljava/lang/String;') }
                    since('1.21.11') { method('java.lang.String#stripTrailing', 'strip', '()Ljava/lang/String;') }
                }
                """);
        write("build.gradle", "subprojects { apply plugin: 'java' }");
        for (String name : java.util.List.of("old", "legacy", "current")) {
            createDirectories(root.resolve(name));
        }
        write("src/main/java/Global.java", "class Global { String clean(String s) { return s.strip(); } }");
        write("src/version-group/mc1182To1211/java/Text.java", "@New class Text { int count; String clean(CharSequence s) { return s.strip(); } }");
        write("src/version/1.18.2/methods/Text.java", "class Text { int value() { return early(); } }");
        write("src/version-group/mc1182To1192/methods/Text.java", "class Text { int early() { return count; } }");
        write("src/main/java/Shared.java", "class Shared {}");
        write("src/version-group/mc1182To1201/methods/Shared.java", "class Shared { int value() { return 17; } }");
        write("src/version-group/mc1182To1192/methods/Shared.java", "class Shared { int twice() { return value() * 2; } }");
        write("src/version-group/mc1182To1201/methods/Cut.java", "invalid");
        write("src/version-group/mc1182To1192/java/Cut.java", "class Cut {}");
        write("src/version/1.18.2/methods/Cut.java", "class Cut { int value() { return 18; } }");
        write("src/version-group/mc1182To1201/methods/Text.java", "@Deprecated class Text { String clean(String s); }");
        var result = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments(":old:jar", "--offline").build();
        assertNotNull(result.task(":legacy:multiverReference"));
        assertNotNull(result.task(":current:multiverReference"));
        assertTrue(readString(root.resolve("old/build/generated/renames/java/Global.java")).contains("s.stripTrailing()"));
        var text = readString(root.resolve("old/build/generated/renames/java/Text.java"));
        assertTrue(text.contains("s.trim()"));
        assertTrue(text.contains("int value()"));
        assertTrue(text.contains("int count;"));
        assertTrue(text.contains("@Deprecated"));
    }

    @Test
    void rolesShareOnlyAssignedFilesAndRenameAgainstTheMatchingProject() throws IOException {
        var modules = java.util.List.of("oldClient", "oldServer", "client", "server");
        for (String name : modules) {
            createDirectories(root.resolve(name));
        }
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'client', 'server', 'oldClient', 'oldServer', 'oldApi', 'currentApi'
                nodes {
                    versionGroup("mc1201To1211", ["1.20.1", "1.21.1"])
                    node("1.21.1", Loader.FABRIC, [":oldClient": ["common", "client"], ":oldServer": ["common", "server"]])
                    node("26.4.1", Loader.FABRIC, "custom", [":client": ["common", "client"], ":server": ["common", "server"]])
                    roleSource("server", "packages/agent-server/src/multiver")
                    compat("example.Api") {
                        bind("1.21.1", Loader.FABRIC, "example.Client")
                        bind("26.4.1", Loader.FABRIC, "example.Client")
                    }
                }
                renames { since("1.21.11") { type("game.Legacy", "game.Modern") } }
                """);
        write("build.gradle", """
                subprojects { apply plugin: 'java' }
                project(':oldApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(21) }
                project(':server').dependencies.add('implementation', project(':currentApi').sourceSets.main.output)
                project(':oldServer').dependencies.add('implementation', project(':oldApi').sourceSets.main.output)
                """);
        write("oldApi/src/main/java/game/Legacy.java", "package game; public class Legacy {}");
        write("currentApi/src/main/java/game/Modern.java", "package game; public class Modern {}");
        write("src/main/java/Unassigned.java", "invalid");
        write("src/role/common/main/java/example/Shared.java", "package example; public class Shared {}");
        write("src/role/common/loader/fabric/resources/flavor", "fabric");
        write("src/role/common/version-group/mc1201To1211/resources/flavor", "legacy");
        write("src/role/client/main/java/example/Api.java", "package example; public interface Api {}");
        write("src/role/client/main/java/example/Client.java", "package example; public class Client implements Api {}");
        write("src/role/server/main/java/Unused.java", "invalid");
        write("packages/agent-server/src/multiver/main/java/example/Server.java", "package example; public class Server { game.Modern api; }");
        write("packages/agent-server/src/multiver/version-group/mc1201To1211/java/example/Extra.java", "package example; public class Extra {}");
        write("packages/agent-server/src/multiver/main/resources/server-only", "server");
        write("oldServer/src/main/java/Local.java", "class Local {}");
        GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("verifyAll", "--offline", "--max-workers=2", "--warning-mode=fail",
                        "-Dorg.gradle.java.installations.fromEnv=JDK21,JAVA_HOME_21_X64,JAVA_HOME").build();
        for (String name : modules) {
            boolean old = name.startsWith("old");
            boolean server = name.equals("server") || name.equals("oldServer");
            try (var jar = new ZipFile(root.resolve(name + "/build/libs/" + name + ".jar").toFile())) {
                assertNotNull(jar.getEntry("example/Shared.class"));
                assertEquals(server, jar.getEntry("example/Server.class") != null, name);
                assertEquals(server, jar.getEntry("server-only") != null, name);
                assertEquals(server && old, jar.getEntry("example/Extra.class") != null, name);
                assertEquals(server && old, jar.getEntry("Local.class") != null, name);
                assertEquals(!server, jar.getEntry("example/Client.class") != null, name);
                assertEquals(!server, jar.getEntry("example/ApiBinding.class") != null, name);
                try (var in = jar.getInputStream(jar.getEntry("flavor"))) {
                    assertEquals(old ? "legacy" : "fabric", new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
    }

    @Test
    void existingModulesCompileOverlayWithCorrectBindingsAndKeepIdeHeadersOutOfTheJar() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                rootProject.name = 'consumer'
                include 'old', 'current', 'support', 'oldApi', 'currentApi'
                nodes {
                    node('1.21.1', Loader.NEOFORGE, [':old', ':support'])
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
