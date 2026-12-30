package io.github.yuu1111.mcmultiver.internal.source;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecordLoweringTest {
    @Test
    void java8ClassesPreserveRecordConstructionAndValueSemantics(@TempDir Path root) throws Exception {
        String source = """
                package sample;
                import java.util.List;
                public record Event(String text, double ratio, int count, List<String> labels) implements Runnable {
                    public Event {
                        text = text.trim();
                        if (count < 0) { throw new IllegalArgumentException(); }
                    }
                    public Event(String text, double ratio) { this(text, ratio, 3, null); }
                    public void run() {}
                    private record Entry(byte[] data) {}
                    static record Key<T>(T id) {
                        Key(T id) { this.id = id; }
                        public T id() { return this.id; }
                        public String toString() { return "key"; }
                    }
                    public static String check() {
                        Event a = new Event("  a  ", Double.NaN);
                        Runnable job = a;
                        job.run();
                        if (!a.equals(new Event("a", Double.NaN)) || a.equals(null)
                                || new Event("a", -0.0).equals(new Event("a", 0.0))) {
                            throw new AssertionError("equality");
                        }
                        byte[] bytes = { 1 };
                        if (!new Entry(bytes).equals(new Entry(bytes)) || new Entry(bytes).equals(new Entry(bytes.clone()))) {
                            throw new AssertionError("array identity");
                        }
                        try {
                            new Event("", 0, -1, null);
                            throw new AssertionError("validation");
                        } catch (IllegalArgumentException expected) {
                            Key<String> key = new Key<>(a.text());
                            return a + "/" + a.hashCode() + "/" + key + "/" + key.id();
                        }
                    }
                }
                """;
        Path file = Files.writeString(root.resolve("Event.java"), RecordLowering.lower(source));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "--release", "8", "-Xlint:-options", "-proc:none", "-d", root.toString(), file.toString()));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()})) {
            record Event(String text, double ratio, int count, java.util.List<String> labels) {}
            Event reference = new Event("a", Double.NaN, 3, null);
            assertEquals(reference + "/" + reference.hashCode() + "/key/a",
                    loader.loadClass("sample.Event").getMethod("check").invoke(null));
        }
    }

    @Test
    void unrelatedRecordIdentifiersAndSyntaxRemainUnchanged() throws Exception {
        String source = "class C { String name(Object record) { return record instanceof String s ? s : null; } }";
        assertEquals(source, RecordLowering.lower(source));
    }
}
