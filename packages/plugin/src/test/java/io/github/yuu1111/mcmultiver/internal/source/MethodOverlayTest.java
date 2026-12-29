package io.github.yuu1111.mcmultiver.internal.source;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class MethodOverlayTest {
    @TempDir Path root;

    private String merge(String base, String methods) throws IOException {
        return MethodOverlay.merge(Files.writeString(root.resolve("Base.java"), base),
                Files.writeString(root.resolve("Patch.java"), methods));
    }

    @Test
    void replacesAnnotatedMethodAndAddsAnAccessorWithoutChangingNestedTypes() throws IOException {
        String code = merge("interface View { @Deprecated int read(); class Inner { int read() { return 0; } } }",
                "import java.util.List; interface View { @Safe List read(long id); boolean active(); }");
        assertTrue(code.contains("import java.util.List;"));
        assertTrue(code.contains("@Safe List read(long id);"));
        assertTrue(code.contains("boolean active();"));
        assertTrue(code.contains("int read() { return 0; }"));
        assertFalse(code.contains("Deprecated"));
    }

    @Test
    void changesRegistrationAndCallbackSignatureWithoutCopyingTheBody() throws IOException {
        String code = merge("@Old public @Other final class Watch { @A void tick(int n) { record(n); } }",
                "import p.Listen; @Listen @Client class Watch { @B static void tick(long n); }");
        assertTrue(code.startsWith("import p.Listen;\n@Listen\n@Client"));
        assertTrue(code.contains("@B static void tick(long n) { record(n); }"));
        assertFalse(code.contains("@Old"));
        assertFalse(code.contains("@Other"));
        assertTrue(merge("@Keep class A { void run() {} }", "class A { void run(int id); }").startsWith("@Keep"));
    }

    @Test
    void dropsTypesUsedOnlyByTheReplacedSignature() throws IOException {
        String code = merge("import newer.Canvas; import common.View; class A { void draw(Canvas c, View v) { v.show(); } }",
                "import older.Stack; class A { void draw(Stack c, View v); }");
        assertFalse(code.contains("import newer.Canvas;"));
        assertTrue(code.contains("import common.View;"));
        assertTrue(code.contains("import older.Stack;"));
    }

    @Test
    void signatureRequiresOneConcreteTarget() {
        for (String declaration : java.util.List.of("void missing();", "void empty();",
                "native void run();", "abstract void run();")) {
            assertThrows(IOException.class, () -> merge("abstract class A { void run() {} abstract void empty(); }",
                    "class A { " + declaration + " }"));
        }
    }

    @Test
    void rejectsOverloadsFieldsAndWrongTargets() {
        String base = "class A { void f() {} void f(int n) {} }";
        for (String patch : java.util.List.of("class A { void f() {} }", "class A { int x; }",
                "class B { void g() {} }", "class A { void g() {} void g(int n) {} }", "class A { ??? }")) {
            assertThrows(IOException.class, () -> merge(base, patch), patch);
        }
    }
}
