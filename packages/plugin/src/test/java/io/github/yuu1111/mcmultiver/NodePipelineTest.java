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
                include 'v110', 'v111', 'v114', 'fabric114', 'snapshot', 'snapshotFabric', 'classic', 'forge', 'neoforge', 'current', 'fabric'
                nodes {
                    baseVersion = '26.4.1'
                    node('1.10.2', forgeLoader('1.10.2'), [':v110'])
                    node('1.11.2', forgeLoader('1.11.2'), [':v111'])
                    node('1.14.4', forgeLoader('1.14.4'), [':v114'])
                    node('1.14.4', Loader.FABRIC, [':fabric114'])
                    node('1.15.2', forgeLoader('1.15.2'), [':snapshot'])
                    node('1.15.2', Loader.FABRIC, [':snapshotFabric'])
                    node('1.16.5', forgeLoader('1.16.5'), [':classic'])
                    node('1.18.2', forgeLoader('1.18.2'), [':forge'])
                    node('1.20.1', forgeLoader('1.20.1'), [':neoforge'])
                    node('26.4.1', forgeLoader('26.4.1'), '26.4.1.7-beta', ':current')
                    node('1.16.5', Loader.FABRIC, [':fabric'])
                }
                """);
        write("build.gradle", "subprojects { apply plugin: 'java' }");
        write("v110/build.gradle", """
                assert nodeLoader == 'forge' && nodeLoaderMajor == '12'
                assert nodeDependency == '1.10.2-12.18.3.2511'
                afterEvaluate { assert tasks.names.contains('renameMcpMembers') }
                assert java.toolchain.languageVersion.get().asInt() == 8
                assert tasks.forgeGradleWrapper.gradleVersion == '2.14'
                """);
        write("v111/build.gradle", """
                assert nodeLoader == 'forge' && nodeLoaderMajor == '13'
                """);
        write("v114/build.gradle", """
                assert nodeLoader == 'forge' && nodeLoaderMajor == '28'
                assert nodeDependency == '1.14.4-28.2.26'
                assert nodeForgeGradle && !hasProperty('nodeForgeToolchain')
                assert java.toolchain.languageVersion.get().asInt() == 8
                assert tasks.forgeGradleWrapper.gradleVersion == '4.9'
                """);
        write("fabric114/build.gradle", """
                assert nodeLoader == 'fabric' && nodeDependency == '0.28.5+1.14'
                assert !tasks.names.contains('forgeGradleWrapper')
                """);
        write("snapshot/build.gradle", """
                assert nodeLoader == 'forge' && nodeLoaderMajor == '31'
                assert nodeDependency == '1.15.2-31.2.57'
                assert nodeForgeGradle && !hasProperty('nodeForgeToolchain')
                assert java.toolchain.languageVersion.get().asInt() == 8
                assert tasks.forgeGradleWrapper.gradleVersion == '4.10.3'
                """);
        write("snapshotFabric/build.gradle", """
                assert nodeLoader == 'fabric' && nodeDependency == '0.28.5+1.15'
                assert !tasks.names.contains('forgeGradleWrapper')
                """);
        write("classic/build.gradle", """
                assert nodeLoader == 'forge' && nodeLoaderMajor == '36'
                assert tasks.forgeGradleWrapper.gradleVersion == '7.3.3'
                assert nodeDependency == '1.16.5-36.2.34'
                assert nodeForgeGradle && !hasProperty('nodeForgeToolchain')
                assert java.toolchain.languageVersion.get().asInt() == 8
                assert tasks.names.containsAll(['prepareForgeGradle', 'reobfJar'])
                """);
        write("forge/build.gradle", "assert !nodeForgeGradle && nodeLoader == 'forge' && nodeLoaderMajor == '40'");
        write("neoforge/build.gradle", "assert nodeLoader == 'neoforge' && nodeLoaderMajor == '47'");
        write("current/build.gradle", "assert nodeLoader == 'neoforge' && nodeLoaderMajor == '26'");
        write("fabric/build.gradle", """
                assert nodeLoader == 'fabric' && !hasProperty('nodeLoaderMajor')
                assert nodeDependency == '0.42.0+1.16' && !nodeForgeGradle
                assert java.toolchain.languageVersion.get().asInt() == 8
                assert !tasks.names.contains('prepareForgeGradle')
                """);
        GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("help", "--offline").build();
    }

    @Test
    void referenceIndexFollowsClasspathOrderAcrossBuilds() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'mod'
                nodes.baseVersion = '1.21.1'
                nodes.node('1.21.1', Loader.NEOFORGE, '21.1.269', ':mod')
                """);
        write("mod/build.gradle", """
                plugins { id 'java' }
                sourceSets.main.compileClasspath = files(providers.gradleProperty('order').get().split(','))
                """);
        write("mod/a/game/T.class", "first");
        write("mod/b/game/T.class", "second");
        var runner = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath();
        var index = root.resolve("build/mod/multiver/reference.txt");
        runner.withArguments(":mod:multiverReference", "-Porder=a,b", "--offline").build();
        var original = readAllLines(index);
        assertEquals(2, original.size());
        runner.withArguments(":mod:multiverReference", "-Porder=b,a", "--offline").build();
        assertEquals(original.reversed(), readAllLines(index));
    }

    @Test
    void modulesRenameFromTheirOwnVersionAndComposeInReversePriorityOrder() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                include 'old', 'reference', 'current', 'middle', 'other'
                nodes {
                    baseVersion = '26.4.1'
                    node('1.18.2', Loader.FABRIC, [':old'])
                    node('1.19.2', Loader.FABRIC, [':middle'])
                    node('1.20.1', Loader.FABRIC, [':other'])
                    node('1.21.1', Loader.FABRIC, [':reference'])
                    node('26.4.1', Loader.FABRIC, [':current'])
                    modules('1.18.2', Loader.FABRIC, ['v1_18_2', 'v1_19_2', 'v1_20_1', 'v1_21_1'])
                    modules('1.19.2', Loader.FABRIC, ['v1_19_2', 'v1_20_1', 'v1_21_1'])
                    modules('1.20.1', Loader.FABRIC, ['v1_20_1', 'v1_21_1'])
                }
                renames {
                    since('1.21.1') { method('java.lang.String#trim', 'strip', '()Ljava/lang/String;') }
                    since('1.21.11') { method('java.lang.String#stripTrailing', 'strip', '()Ljava/lang/String;') }
                }
                """);
        write("build.gradle", "subprojects { apply plugin: 'java' }");
        for (String name : java.util.List.of("old", "reference", "current", "middle", "other")) {
            createDirectories(root.resolve(name));
        }
        write("src/main/java/example/Global.java", "package example; class Global { String clean(String s) { return s.strip(); } }");
        write("src/main/java/example/v1_21_1/Text.java",
                "package example.v1_21_1; @New class Text { int count; String clean(CharSequence s) { return s.strip(); } }");
        write("src/main/java/example/v1_18_2/TextMethods.java",
                "package example.v1_18_2; class TextMethods { int value() { return width(); } }");
        write("src/main/java/example/v1_19_2/TextMethods.java",
                "package example.v1_19_2; class TextMethods { int width() { return count; } }");
        write("src/main/java/example/Shared.java", "package example; class Shared {}");
        write("src/main/java/example/v1_20_1/SharedMethods.java",
                "package example.v1_20_1; class SharedMethods { int value() { return 17; } }");
        write("src/main/java/example/v1_19_2/SharedMethods.java",
                "package example.v1_19_2; class SharedMethods { int twice() { return value() * 2; } }");
        write("src/main/java/example/Cut.java", "package example; class Cut {}");
        write("src/main/java/example/v1_20_1/CutMethods.java",
                "package example.v1_20_1; class CutMethods { int removed() { return 20; } }");
        write("src/main/java/example/v1_19_2/Cut.java",
                "package example.v1_19_2; class Cut {}");
        write("src/main/java/example/v1_18_2/CutMethods.java",
                "package example.v1_18_2; class CutMethods { int value() { return 18; } }");
        write("src/main/java/example/v1_20_1/TextMethods.java",
                "package example.v1_20_1; @Deprecated class TextMethods { String clean(String s); }");
        var result = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments(":old:jar", "--offline").build();
        assertNotNull(result.task(":reference:multiverReference"));
        assertNotNull(result.task(":current:multiverReference"));
        var output = root.resolve("build/old/generated/renames/java/example");
        assertTrue(readString(output.resolve("Global.java")).contains("s.stripTrailing()"));
        var text = readString(output.resolve("Text.java"));
        assertTrue(text.contains("s.trim()"));
        assertTrue(text.contains("int value()"));
        assertTrue(text.contains("int count;"));
        assertTrue(text.contains("@Deprecated"));
        var cut = readString(output.resolve("Cut.java"));
        assertTrue(cut.contains("int value()"));
        assertFalse(cut.contains("removed()"));
        try (var jar = new ZipFile(root.resolve("build/old/libs/old.jar").toFile())) {
            assertNotNull(jar.getEntry("example/Text.class"));
            assertNull(jar.getEntry("example/v1_21_1/Text.class"));
            assertTrue(jar.stream().noneMatch(entry -> entry.getName().endsWith("Methods.class")));
        }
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
                    baseVersion = '26.4.1'
                    node("1.21.1", Loader.FABRIC, [":oldClient": ["common", "ui"], ":oldServer": ["common", "backend"]])
                    node("26.4.1", Loader.FABRIC, "custom", [":client": ["common", "ui"], ":server": ["common", "backend"]])
                    modules("1.21.1", Loader.FABRIC, ["v1_21_1_fabric", "v1_21_1"])
                    roleSource("backend", "packages/agent-server/src")
                    compat("example.Api") {
                        bindVersion("1.21.1", "example.v1_21_1_fabric.ApiImpl")
                        bindVersion("26.4.1", "example.v26_4_1.ApiImpl")
                    }
                }
                renames { since("1.21.11") { type("game.Classic", "game.Modern") } }
                """);
        write("build.gradle", """
                subprojects { apply plugin: 'java' }
                project(':oldApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(21) }
                project(':server').dependencies.add('implementation', project(':currentApi').sourceSets.main.output)
                project(':oldServer').dependencies.add('implementation', project(':oldApi').sourceSets.main.output)
                """);
        write("oldApi/src/main/java/game/Classic.java", "package game; public class Classic {}");
        write("currentApi/src/main/java/game/Modern.java", "package game; public class Modern {}");
        write("src/main/java/example/Unassigned.java", "package example; public class Unassigned {}");
        write("common/src/main/java/example/Shared.java", "package example; public class Shared {}");
        write("common/src/main/resources/flavor", "general");
        write("common/src/main/resources/v1_21_1/flavor", "standard");
        write("common/src/main/resources/v1_21_1/fabric/flavor", "fabric");
        write("ui/src/main/java/example/Api.java", "package example; public interface Api {}");
        write("ui/src/main/java/example/v1_21_1/fabric/ApiImpl.java",
                "package example.v1_21_1.fabric; public class ApiImpl implements example.Api {}");
        write("ui/src/main/java/example/v26_4_1/ApiImpl.java",
                "package example.v26_4_1; public class ApiImpl implements example.Api {}");
        write("backend/src/main/java/example/Unused.java", "package example; public class Unused {}");
        write("packages/agent-server/src/main/java/example/Server.java", "package example; public class Server { game.Modern api; }");
        write("packages/agent-server/src/main/java/example/v1_21_1/Extra.java",
                "package example.v1_21_1; public class Extra {}");
        write("packages/agent-server/src/main/resources/server-only", "server");
        write("oldServer/src/main/java/example/Local.java", "package example; class Local {}");
        GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("verifyAll", "--offline", "--max-workers=2", "--warning-mode=fail",
                        "-Dorg.gradle.java.installations.fromEnv=JDK21,JAVA_HOME_21_X64,JAVA_HOME").build();
        for (String name : modules) {
            boolean old = name.startsWith("old");
            boolean server = name.equals("server") || name.equals("oldServer");
            try (var jar = new ZipFile(root.resolve("build/" + name + "/libs/" + name + ".jar").toFile())) {
                assertNotNull(jar.getEntry("example/Shared.class"));
                assertNull(jar.getEntry("example/Unassigned.class"));
                assertNull(jar.getEntry("example/Unused.class"));
                assertEquals(server, jar.getEntry("example/Server.class") != null, name);
                assertEquals(server, jar.getEntry("server-only") != null, name);
                assertEquals(server && old, jar.getEntry("example/Extra.class") != null, name);
                assertEquals(server && old, jar.getEntry("example/Local.class") != null, name);
                String implementation = old ? "example/v1_21_1_fabric/ApiImpl.class" : "example/v26_4_1/ApiImpl.class";
                assertEquals(!server, jar.getEntry(implementation) != null, name);
                assertEquals(!server, jar.getEntry("example/ApiBinding.class") != null, name);
                assertNull(jar.getEntry("v1_21_1/fabric/flavor"));
                assertNull(jar.getEntry("v1_21_1/flavor"));
                try (var in = jar.getInputStream(jar.getEntry("flavor"))) {
                    assertEquals(old ? "fabric" : "general", new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
    }

    @Test
    void existingProjectsCompileSelectedModulesWithBindingsAndKeepIdeHeadersOutOfTheJar() throws IOException {
        write("settings.gradle", """
                import io.github.yuu1111.mcmultiver.Loader
                plugins { id 'io.github.yuu1111.mcmultiver' }
                rootProject.name = 'consumer'
                include 'old', 'current', 'support', 'oldApi', 'currentApi'
                nodes {
                    baseVersion = '26.4.1'
                    node('1.21.1', Loader.NEOFORGE, [':old', ':support'])
                    node('26.4.1', Loader.NEOFORGE, '26.4.1.5-beta', ':current')
                    compat('example.Api') {
                        bind('1.21.1', Loader.NEOFORGE, 'example.v1_21_1.ApiImpl')
                        bind('26.4.1', Loader.NEOFORGE, 'example.v26_4_1.ApiImpl')
                    }
                }
                renames { since('1.21.11') { type('game.Classic', 'game.Modern') } }
                """);
        write("build.gradle", """
                subprojects { apply plugin: 'java' }
                project(':currentApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(25) }
                project(':oldApi') { java.toolchain.languageVersion = JavaLanguageVersion.of(21) }
                [project(':current'), project(':old')].each { mod ->
                    mod.dependencies.add('implementation', project(':' + mod.name + 'Api').sourceSets.main.output)
                }
                """);
        write("oldApi/src/main/java/game/Classic.java", "package game; public class Classic {}");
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
        write("src/main/resources/v1_21_1/edition", "older");
        write("src/main/java/example/v1_21_1/ApiImpl.java",
                "package example.v1_21_1; public class ApiImpl implements example.Api {}");
        write("src/main/java/example/v26_4_1/ApiImpl.java",
                "package example.v26_4_1; public class ApiImpl implements example.Api {}");
        var result = GradleRunner.create().withProjectDir(root.toFile()).withPluginClasspath()
                .withArguments("verifyAll", "switchNode", "-Pmultiver.active=1.21.1-neoforge", "--offline",
                        "--parallel", "--no-configuration-cache", "--max-workers=2", "--warning-mode=fail", "-Dorg.gradle.java.installations.fromEnv=JDK21,JAVA_HOME_21_X64,JAVA_HOME")
                .build();
        assertNotNull(result.task(":old:verifyFixtureJar"));
        assertTrue(isRegularFile(root.resolve("build/old/ide/multiver-stubs/game/Modern.class")));
        assertTrue(readString(root.resolve("build/old/generated/renames/java/example/Shared.java")).contains("game.Classic"));
        for (String name : java.util.List.of("old", "current", "support")) {
            try (var jar = new ZipFile(root.resolve("build/" + name + "/libs/" + name + ".jar").toFile())) {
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
                assertEquals(old, jar.getEntry("example/v1_21_1/ApiImpl.class") != null);
                assertEquals(!old, jar.getEntry("example/v26_4_1/ApiImpl.class") != null);
                assertNull(jar.getEntry("example/ApiImpl.class"));
                try (var in = jar.getInputStream(jar.getEntry("edition"))) {
                    assertEquals(old ? "older" : "current", new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
    }
}
