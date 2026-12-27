package dev.mcmultiver;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

@CacheableTask
public abstract class IdeStubs extends DefaultTask {
    @Classpath public abstract ConfigurableFileCollection getLatest();
    @Classpath public abstract ConfigurableFileCollection getTarget();
    @Input public abstract ListProperty<String> getRows();
    @OutputDirectory public abstract DirectoryProperty getOutput();
    @Inject protected abstract FileSystemOperations getFiles();

    @TaskAction public void generate() throws IOException {
        var output = getOutput().get().getAsFile();
        getFiles().delete(spec -> spec.delete(output));
        write(output.toPath(), getLatest().getFiles(), getTarget().getFiles(), getRows().get());
    }

    private static URLClassLoader index(Collection<File> files) throws IOException {
        var urls = new ArrayList<URL>();
        for (var file : files) urls.add(file.toURI().toURL());
        return new URLClassLoader(urls.toArray(URL[]::new), null);
    }

    private static ClassNode read(URLClassLoader index, String name) throws IOException {
        try (var in = index.getResourceAsStream(name + ".class")) {
            if (in == null) return null;
            var node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    static void write(Path output, Collection<File> latest, Collection<File> target, List<String> rows)
            throws IOException {
        var requests = new TreeMap<String, List<Renames.Key>>();
        for (var layer : Renames.layers(rows)) {
            for (var key : layer.keySet()) {
                requests.computeIfAbsent(key.owner().replace('.', '/'), ignored -> new ArrayList<>()).add(key);
            }
        }
        var versions = new ClassNode();
        versions.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                InlineBranches.MARKER.replace('.', '/'), null, "java/lang/Object", null);
        versions.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "since",
                "(Ljava/lang/String;)Z", null, null).visitEnd();
        var marker = output.resolve(versions.name + ".class");
        Files.createDirectories(marker.getParent());
        Files.write(marker, header(versions));
        if (requests.isEmpty()) return;
        try (var newer = index(latest); var older = index(target)) {
            var pending = new ArrayDeque<>(requests.keySet());
            var seen = new HashSet<String>();
            while (!pending.isEmpty()) {
                String name = pending.removeFirst();
                if (!seen.add(name)) continue;
                if (name.startsWith("java/")) continue;
                var old = read(older, name);
                var keys = requests.get(name);
                if (old != null && keys == null) continue;
                var stub = read(newer, name);
                if (stub == null) continue;
                if (keys != null && keys.stream().noneMatch(key -> declares(stub, key)
                        && (old == null || !declares(old, key)))) continue;
                if (stub.superName != null) pending.add(stub.superName);
                pending.addAll(stub.interfaces);
                for (var nested : stub.innerClasses) {
                    if (name.equals(nested.outerName)) pending.add(nested.name);
                }
                if (old != null) merge(stub, old);
                Path file = output.resolve(name + ".class").normalize();
                if (!file.startsWith(output)) throw new IOException("Invalid stub path: " + name);
                Files.createDirectories(file.getParent());
                Files.write(file, header(stub));
            }
        }
    }

    private static boolean declares(ClassNode node, Renames.Key key) {
        return switch (key.kind()) {
            case "type" -> true;
            case "field" -> node.fields.stream().anyMatch(f ->
                    f.name.equals(key.name()) && f.desc.equals(key.descriptor()));
            case "method" -> node.methods.stream().anyMatch(m ->
                    m.name.equals(key.name()) && m.desc.equals(key.descriptor()));
            default -> throw new IllegalArgumentException(key.kind());
        };
    }

    private static void merge(ClassNode stub, ClassNode old) {
        // Java cannot overload by return type alone. Prefer the declaration used to author the source.
        var methods = new HashSet<String>();
        for (var method : stub.methods) methods.add(signature(method));
        for (var method : old.methods) {
            if ((method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0
                    && methods.add(signature(method))) stub.methods.add(method);
        }
        var fields = new HashSet<String>();
        for (var field : stub.fields) fields.add(field.name);
        for (var field : old.fields) {
            if ((field.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0
                    && fields.add(field.name)) stub.fields.add(field);
        }
    }

    private static String signature(MethodNode method) {
        return method.name + method.desc.substring(0, method.desc.indexOf(')') + 1);
    }

    static final String MARKER = "Ldev/mcmultiver/IdeStub;";

    private static byte[] header(ClassNode stub) {
        stub.version = Opcodes.V21;
        stub.visitAnnotation(MARKER, false).visitEnd();
        stub.sourceFile = null;
        stub.sourceDebug = null;
        stub.methods.removeIf(method -> method.name.equals("<clinit>"));
        for (var method : stub.methods) {
            if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
            method.visitCode();
            method.visitInsn(Opcodes.ACONST_NULL);
            method.visitInsn(Opcodes.ATHROW);
            method.visitMaxs(0, 0);
            method.visitEnd();
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        stub.accept(writer);
        return writer.toByteArray();
    }
}
