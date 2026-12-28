package io.github.yuu1111.mcmultiver.internal.bytecode;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap;
import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap.Key;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.MethodNode;

@CacheableTask
public abstract class IdeStubs extends DefaultTask {
    static final String MARKER = "Lio/github/yuu1111/mcmultiver/IdeStub;";

    @Classpath
    public abstract ConfigurableFileCollection getLatest();

    @Classpath
    public abstract ConfigurableFileCollection getTarget();

    @Input
    public abstract ListProperty<String> getRows();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void generate() throws IOException {
        File output = getOutput().get().getAsFile();
        getFiles().delete(spec -> spec.delete(output));
        write(output.toPath(), getLatest().getFiles(), getTarget().getFiles(), getRows().get());
    }

    static void write(Path output, Collection<File> latest, Collection<File> target, List<String> rows)
            throws IOException {
        Map<String, List<Key>> requests = groupByOwner(rows);
        Files.createDirectories(output);
        try (URLClassLoader latestClasses = classLoader(latest);
             URLClassLoader targetClasses = classLoader(target)) {
            Deque<String> pending = new ArrayDeque<>(requests.keySet());
            Set<String> visited = new HashSet<>();
            while (!pending.isEmpty()) {
                String name = pending.removeFirst();
                if (!visited.add(name) || name.startsWith("java/")) {
                    continue;
                }

                ClassNode targetClass = readClass(targetClasses, name);
                List<Key> requested = requests.get(name);
                if (targetClass != null && requested == null) {
                    continue;
                }

                ClassNode stub = readClass(latestClasses, name);
                if (stub == null) {
                    continue;
                }
                if (requested != null && !addsRequestedMember(stub, targetClass, requested)) {
                    continue;
                }

                enqueueRelatedClasses(pending, name, stub);
                if (targetClass != null) {
                    mergeTargetMembers(stub, targetClass);
                }
                writeStub(output, name, stub);
            }
        }
    }

    private static Map<String, List<Key>> groupByOwner(List<String> rows) {
        Map<String, List<Key>> requests = new TreeMap<>();
        for (Map<Key, String> layer : RenameMap.layers(rows)) {
            for (Key key : layer.keySet()) {
                String owner = key.owner().replace('.', '/');
                requests.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(key);
            }
        }
        return requests;
    }

    private static URLClassLoader classLoader(Collection<File> files) throws IOException {
        List<URL> urls = new ArrayList<>();
        for (File file : files) {
            urls.add(file.toURI().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), null);
    }

    private static ClassNode readClass(URLClassLoader loader, String name) throws IOException {
        try (InputStream input = loader.getResourceAsStream(name + ".class")) {
            if (input == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static boolean addsRequestedMember(ClassNode latest, ClassNode target, List<Key> requested) {
        return requested.stream().anyMatch(key -> declares(latest, key) && (target == null || !declares(target, key)));
    }

    private static boolean declares(ClassNode node, Key key) {
        return switch (key.kind()) {
            case "type" -> true;
            case "field" -> node.fields.stream().anyMatch(f ->
                    f.name.equals(key.name()) && f.desc.equals(key.descriptor()));
            case "method" -> node.methods.stream().anyMatch(m ->
                    m.name.equals(key.name()) && m.desc.equals(key.descriptor()));
            default -> throw new IllegalArgumentException(key.kind());
        };
    }

    private static void enqueueRelatedClasses(Deque<String> pending, String name, ClassNode stub) {
        if (stub.superName != null) {
            pending.add(stub.superName);
        }
        pending.addAll(stub.interfaces);
        for (InnerClassNode nested : stub.innerClasses) {
            if (name.equals(nested.outerName)) {
                pending.add(nested.name);
            }
        }
    }

    private static void mergeTargetMembers(ClassNode stub, ClassNode target) {
        Set<String> signatures = new HashSet<>();
        for (MethodNode method : stub.methods) {
            signatures.add(javaSignature(method));
        }
        for (MethodNode method : target.methods) {
            if (isSourceVisible(method.access) && signatures.add(javaSignature(method))) {
                stub.methods.add(method);
            }
        }

        Set<String> fieldNames = new HashSet<>();
        for (FieldNode field : stub.fields) {
            fieldNames.add(field.name);
        }
        for (FieldNode field : target.fields) {
            if (isSourceVisible(field.access) && fieldNames.add(field.name)) {
                stub.fields.add(field);
            }
        }
    }

    private static boolean isSourceVisible(int access) {
        return (access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0;
    }

    private static String javaSignature(MethodNode method) {
        return method.name + method.desc.substring(0, method.desc.indexOf(')') + 1);
    }

    private static void writeStub(Path output, String name, ClassNode stub) throws IOException {
        Path file = output.resolve(name + ".class").normalize();
        if (!file.startsWith(output)) {
            throw new IOException("Invalid stub path: " + name);
        }
        Files.createDirectories(file.getParent());
        Files.write(file, header(stub));
    }

    private static byte[] header(ClassNode stub) {
        stub.version = Opcodes.V21;
        stub.visitAnnotation(MARKER, false).visitEnd();
        stub.sourceFile = null;
        stub.sourceDebug = null;
        stub.methods.removeIf(method -> method.name.equals("<clinit>"));
        for (MethodNode method : stub.methods) {
            if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                continue;
            }
            method.visitCode();
            method.visitInsn(Opcodes.ACONST_NULL);
            method.visitInsn(Opcodes.ATHROW);
            method.visitMaxs(0, 0);
            method.visitEnd();
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        stub.accept(writer);
        return writer.toByteArray();
    }
}
