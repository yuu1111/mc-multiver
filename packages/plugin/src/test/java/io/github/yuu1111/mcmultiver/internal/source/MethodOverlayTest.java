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
    void rejectsOverloadsFieldsAndWrongTargets() {
        String base = "class A { void f() {} void f(int n) {} }";
        for (String patch : java.util.List.of("class A { void f() {} }", "class A { int x; }",
                "class B { void g() {} }", "class A { void g() {} void g(int n) {} }", "class A { ??? }")) {
            assertThrows(IOException.class, () -> merge(base, patch), patch);
        }
    }
}
