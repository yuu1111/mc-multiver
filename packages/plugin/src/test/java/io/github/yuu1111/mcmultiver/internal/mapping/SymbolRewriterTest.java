package io.github.yuu1111.mcmultiver.internal.mapping;

import io.github.yuu1111.mcmultiver.Renames;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SymbolRewriterTest {
    @TempDir Path src;
    private final Renames rules = new Renames();

    private String rewrite(String body) throws IOException {
        var api = Files.writeString(src.resolve("Modern.java"), """
                package api;
                public class Modern {
                    public int count;
                    public static int flag;
                    public static int value(int n) { return n; }
                    public static int value(String s) { return 1; }
                    public Modern next() { return this; }
                }
                """);
        var other = Files.writeString(src.resolve("Other.java"), """
                package other;
                class Modern { int count; int value(int i) { return i; } }
                """);
        var use = Files.writeString(src.resolve("Use.java"), body);
        return SymbolRewriter.rewrite(List.of(api.toFile(), other.toFile(), use.toFile()), List.of(),
                rules.rows("1.21.1", "26.4.1")).get(use);
    }

    @Test void renamesOverridesAndTheirCallsAtAnExplicitVersionBoundary() throws IOException {
        rules.since("1.11.2", b -> b.method("api.Sender#addChatMessage", "sendMessage", "(Ljava/lang/String;)V"));
        var sender = Files.writeString(src.resolve("Sender.java"),
                "package api; public interface Sender { void sendMessage(String message); }");
        String source = """
                class Output implements api.Sender {
                    @Override public void sendMessage(String message) {}
                    void sendMessage(int level) {}
                    void write() { sendMessage("text"); sendMessage(1); }
                }
                """;
        var output = Files.writeString(src.resolve("Output.java"), source);
        String expected = source.replace("sendMessage(String", "addChatMessage(String").replace("sendMessage(\"", "addChatMessage(\"");
        assertEquals(expected, SymbolRewriter.rewrite(List.of(sender.toFile(), output.toFile()), List.of(),
                rules.rows("1.10.2", "1.11.2")).get(output));
    }

    @Test void inferredTypeHasNoSourceToken() throws IOException {
        rules.since("26.1", b -> b.type("api.Original", "api.Modern"));
        String input = "class Use { void test(api.Modern a) { var value = a.next(); } }";
        assertEquals(input.replace("api.Modern", "api.Original"), rewrite(input));
    }

    @Test void symbolsNotSpellingDetermineEdits() throws IOException {
        rules.since("26.1", b -> {
            b.type("api.Original", "api.Modern");
            b.field("api.Modern#size", "count", "I");
            b.method("api.Modern#read", "value", "(I)I");
        });
        String input = """
                package other;
                class Use {
                    // api.Modern.value(1) and count
                    String text = "api.Modern.value(1)";
                    int test(api.Modern a, Modern b, int count) {
                        return a.count + b.count + count + b.value(1) + api.Modern.value(1) + api.Modern.value(text);
                    }
                }
                """;
        assertEquals("""
                package other;
                class Use {
                    // api.Modern.value(1) and count
                    String text = "api.Modern.value(1)";
                    int test(api.Original a, Modern b, int count) {
                        return a.size + b.count + count + b.value(1) + api.Original.read(1) + api.Original.value(text);
                    }
                }
                """, rewrite(input));
    }

    @Test void movedTypesUseThePreviousPackageAndNameOnlyForResolvedReferences() throws IOException {
        rules.since("26.1", b -> {
            b.type("previous.game.Original", "api.Modern");
            b.field("api.Modern#previousFlag", "flag", "I");
        });
        assertEquals("""
                import previous.game.Original;
                import static previous.game.Original.previousFlag;
                class Use {
                    Original x = new previous.game.Original();
                    int value = Original.previousFlag + previousFlag;
                    String text = "api.Modern";
                }
                """, rewrite("""
                import api.Modern;
                import static api.Modern.flag;
                class Use {
                    Modern x = new api.Modern();
                    int value = Modern.flag + flag;
                    String text = "api.Modern";
                }
                """));
    }

    @Test void packageOnlyMoveKeepsTheImportedSimpleName() throws IOException {
        rules.since("26.1", b -> b.type("previous.Modern", "api.Modern"));
        assertEquals("import previous.Modern; class Use { Modern x = new previous.Modern(); }",
                rewrite("import api.Modern; class Use { Modern x = new api.Modern(); }"));
    }

    @Test void movedTypeWithoutAnExplicitImportUsesItsQualifiedName() throws IOException {
        rules.since("26.1", b -> b.type("previous.Modern", "api.Modern"));
        assertEquals("package api; class Use { previous.Modern x; }",
                rewrite("package api; class Use { Modern x; }"));
    }

    @Test void chainsOwnersAndReturnDescriptorsAcrossNumericBoundaries() throws IOException {
        rules.since("1.21.9", b -> {
            b.type("api.First", "api.Middle");
            b.method("api.Middle#first", "middle", "()Lapi/Middle;");
        });
        rules.since("1.21.10", b -> {
            b.type("api.Middle", "api.Modern");
            b.method("api.Modern#middle", "next", "()Lapi/Modern;");
        });
        assertEquals("import api.First; class Use { First x = new First().first(); }",
                rewrite("import api.Modern; class Use { Modern x = new Modern().next(); }"));
    }

    @Test void wrongFieldDescriptorIsNotANameMatch() throws IOException {
        rules.since("26.1", b -> b.field("api.Modern#size", "count", "J"));
        String code = "class Use { int f(api.Modern m) { return m.count; } }";
        assertEquals(code, rewrite(code));
    }

    @Test void methodReferenceSelectsTheOverloadByTargetType() throws IOException {
        rules.since("26.1", b -> b.method("api.Modern#read", "value", "(I)I"));
        String prefix = "class Use { java.util.function.IntUnaryOperator f = api.Modern::";
        assertEquals(prefix + "read; }", rewrite(prefix + "value; }"));
    }

    @Test void userRulesOverrideOnlyTheSameBoundaryAndSymbol() {
        rules.since("1.21.11", b -> b.type("net.minecraft.resources.Custom", "net.minecraft.resources.Identifier"));
        var layers = RenameMap.layers(rules.rows("1.21.10", "1.21.11"));
        var key = new RenameMap.Key("type", "net.minecraft.resources.Identifier", "-", "-");
        assertEquals("net.minecraft.resources.Custom", layers.getFirst().get(key));
        assertTrue(rules.rows("1.21.11", "26.0").isEmpty());
    }

    @Test void staticFieldImportAndUseChangeTogether() throws IOException {
        rules.since("26.1", b -> b.field("api.Modern#previous", "flag", "I"));
        assertEquals("import static api.Modern.previous; class Use { int n = previous; }",
                rewrite("import static api.Modern.flag; class Use { int n = flag; }"));
    }

    @Test void staticImportWithMixedOverloadNamesFailsInsteadOfGuessing() {
        rules.since("26.1", b -> b.method("api.Modern#read", "value", "(I)I"));
        assertThrows(IllegalArgumentException.class, () ->
                rewrite("import static api.Modern.value; class Use { int n = value(1); }"));
    }

    @Test void unresolvedNamesAreNotGuessed() throws IOException {
        rules.since("26.1", b -> b.type("api.Original", "api.Modern"));
        String code = "class Use { missing.Modern value; }";
        assertEquals(code, rewrite(code));
    }

    @Test void invalidDescriptorsAreRejectedBeforeCompilation() {
        assertThrows(IllegalArgumentException.class, () -> rules.since("26.1",
                b -> b.method("api.Modern#old", "value", "(int)")));
    }
}
