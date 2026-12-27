package dev.mcmultiver;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InlineBranchesTest {
    @TempDir Path dir;
    private static final String IMPORT = "import dev.mcmultiver.Versions;\n";

    private String select(String version, String source) throws IOException {
        var file = Files.writeString(dir.resolve("Example.java"), source);
        return InlineBranches.select(List.of(file.toFile()), version, List.of(), List.of(), List.of(),
                Files.createTempDirectory(dir, "headers")).get(file);
    }

    @Test void ignoresOtherOwnersWithoutMarkerImport() throws IOException {
        String source = """
                import other.Versions;
                class Example {
                    String s = "Versions.since";
                    void run(boolean flag) {
                        if (flag) { if (Versions.since("26.1")) {} else {} }
                    }
                }
                """;
        assertEquals(source, select("1.21.1", source));
    }

    @Test void preservesRuntimeBranchesScopesAndLinesAcrossNestedSelections() throws IOException {
        String source = IMPORT + """
                class Example {
                    int run(boolean flag) {
                        if (flag)
                            if (Versions.since("1.9")) {
                                if (Versions.since("26.1.0")) { return 25; } else { return 21; }
                            } else { return 8; }
                        else return 0;
                    }
                }
                """;
        assertEquals("class Example { int run(boolean flag) { if (flag) { { return 25; } } else return 0; } }",
                select("26.1", source).strip().replaceAll("\\s+", " "));
        String old = select("1.10", source);
        assertEquals(source.lines().count(), old.lines().count());
        assertEquals("class Example { int run(boolean flag) { if (flag) { { return 21; } } else return 0; } }",
                old.strip().replaceAll("\\s+", " "));
        assertTrue(select("1.8", source).contains("return 8;"));
    }

    @Test void keepsUnrelatedCallsAndTextInAnOptedInFile() throws IOException {
        String source = IMPORT + """
                class Example {
                    static class Other { static boolean since(String v) { return true; } }
                    String run() {
                        if (Other.since("26.1")) { return "Versions.since"; }
                        // if (Versions.since("1.0")) {} else {}
                        if (Versions.since("26.1")) { return "new"; } else { return "old"; }
                    }
                }
                """;
        String result = select("1.21.1", source);
        assertTrue(result.contains("if (Other.since(\"26.1\")) { return \"Versions.since\"; }"));
        assertTrue(result.contains("// if (Versions.since(\"1.0\")) {} else {}"));
        assertFalse(result.contains("return \"new\";"));
    }

    @Test void rejectsShadowedReceiversEvenWithTheMarkerImport() {
        String source = IMPORT + """
                class Example {
                    boolean since(String s) { return false; }
                    void run(Example Versions) { if (Versions.since("26.1")) {} else {} }
                }
                """;
        assertTrue(assertThrows(IllegalArgumentException.class, () -> select("26.1", source))
                .getMessage().contains("Shadowed"));
    }

    @Test void rejectsUnsupportedSyntaxEvenInDiscardedBlocks() {
        for (String statement : List.of("if (Versions.since(v)) {} else {}",
                "if (Versions.since(\"26.1\")) {}", "if (Versions.since(\"26.1\") && true) {} else {}",
                "if (Versions.since(\"26.\" + \"1\")) {} else {}", "if (Versions.since(\"26.x\")) {} else {}")) {
            String source = IMPORT + "class Example { void run(String v) { if (Versions.since(\"26.1\")) {} else {"
                    + statement + "} } }";
            assertThrows(IllegalArgumentException.class, () -> select("26.1", source), statement);
        }
    }

    @Test void missingTypeRequiresARealHeaderAndNeverLeaksIntoProduction() throws IOException {
        String source = IMPORT + """
                class Example {
                    String name() {
                        if (Versions.since("26.1")) { return api.Modern.class.getName(); }
                        else { return "legacy"; }
                    }
                }
                """;
        assertTrue(assertThrows(IOException.class, () -> select("1.21.1", source))
                .getMessage().contains("compatibility API or overlay"));
        var javac = ToolProvider.getSystemJavaCompiler();
        var latest = Files.createDirectory(dir.resolve("latest"));
        var modern = Files.writeString(dir.resolve("Modern.java"), "package api; public class Modern {}");
        assertEquals(0, javac.run(null, null, null, "-d", latest.toString(), modern.toString()));
        var file = dir.resolve("Example.java");
        var headers = Files.createDirectory(dir.resolve("stubs"));
        var selected = InlineBranches.select(List.of(file.toFile()), "1.21.1", List.of(), List.of(latest.toFile()),
                List.of("26.1\ttype\tapi.Modern\t-\t-\tapi.Legacy"), headers).get(file);
        assertFalse(selected.contains("Modern"));
        assertFalse(selected.contains("Versions"));
        Files.writeString(file, selected);
        assertEquals(0, javac.run(null, null, null, "-classpath", dir.resolve("empty").toString(), file.toString()));
    }
}
