package io.github.yuu1111.mcmultiver.internal.bytecode;

import io.github.yuu1111.mcmultiver.Renames;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VerifyArtifactsTest {
    @TempDir
    Path root;

    private byte[] compile(String name, int version) throws IOException {
        var writer = new ClassWriter(0);
        writer.visit(version, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        var file = root.resolve("classes/" + name + ".class");
        Files.createDirectories(file.getParent());
        byte[] bytes = writer.toByteArray();
        Files.write(file, bytes);
        return bytes;
    }

    private void jar(Map<String, byte[]> entries) throws IOException {
        try (var out = new ZipOutputStream(Files.newOutputStream(root.resolve("mod.jar")))) {
            for (var entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
    }

    private void verify(boolean remapped) throws IOException {
        VerifyArtifacts.check(root.resolve("mod.jar").toFile(), Set.of(root.resolve("classes").toFile()),
                65, remapped, Set.of("mod.Modern"));
    }

    private void rejects(String reason) {
        var error = assertThrows(GradleException.class, () -> verify(true));
        assertTrue(error.getMessage().contains(reason), error::getMessage);
    }

    @Test
    void remappingCanChangeBytecodeButNotTheSetOfClasses() throws IOException {
        byte[] original = compile("mod/Entry", Opcodes.V21);
        jar(Map.of("mod/Entry.class", original, "assets/data.txt", new byte[0]));
        verify(false);
        var remapped = new ClassWriter(0);
        remapped.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "mod/Entry", null, "api/Remapped", null);
        jar(Map.of("mod/Entry.class", remapped.toByteArray()));
        verify(true);
        assertThrows(GradleException.class, () -> verify(false));
        byte[] nested = compile("mod/Entry$1", Opcodes.V21);
        rejects("Missing JAR classes: [mod/Entry$1.class]");
        jar(Map.of("mod/Entry.class", original, "mod/Entry$1.class", nested));
        Files.delete(root.resolve("classes/mod/Entry$1.class"));
        rejects("Unexpected JAR class: mod/Entry$1.class");
    }

    @Test
    void foreignImplementationInProductionIsNotTrusted() throws IOException {
        jar(Map.of("mod/Modern$Inner.class", compile("mod/Modern$Inner", Opcodes.V21)));
        rejects("compatibility implementation: mod/Modern$Inner.class");
    }

    @Test
    void checksEveryClassMajorEvenAfterRemapping() throws IOException {
        jar(Map.of("mod/Entry.class", compile("mod/Entry", Opcodes.V21),
                "mod/Other.class", compile("mod/Other", Opcodes.V25)));
        rejects("mod/Other.class: expected class major 65, got 69");
    }

    @Test
    void generatedIdeHeaderCannotShipEvenIfCopiedIntoProduction() throws IOException {
        compile("api/New", Opcodes.V25);
        var rules = new Renames();
        rules.since("26.1", b -> b.type("api.Old", "api.New"));
        var output = root.resolve("classes");
        var latest = Files.move(output, root.resolve("latest"));
        IdeStubs.write(output, Set.of(latest.toFile()), Set.of(), rules.rows("1.21.1", "26.4.1"), Opcodes.V21);
        jar(Map.of("api/New.class", Files.readAllBytes(output.resolve("api/New.class"))));
        rejects("IDE stub in JAR: api/New.class");
    }

    @Test
    void duplicateResourceEntriesAreRejected() throws IOException {
        jar(Map.of("aaa.txt", new byte[0], "bbb.txt", new byte[0]));
        var path = root.resolve("mod.jar");
        var encoding = java.nio.charset.StandardCharsets.ISO_8859_1;
        Files.writeString(path, Files.readString(path, encoding).replace("bbb.txt", "aaa.txt"), encoding);
        rejects("Duplicate JAR entry: aaa.txt");
    }
}
