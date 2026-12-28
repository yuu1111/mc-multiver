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
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InnerClassNode;

@CacheableTask
public abstract class IdeStubs extends DefaultTask {
    @Classpath
    public abstract ConfigurableFileCollection getLatest();

    @Classpath
    public abstract ConfigurableFileCollection getTarget();

    @Input
    public abstract ListProperty<String> getRows();

    @Input
    public abstract Property<Integer> getMajor();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void generate() throws IOException {
        File output = getOutput().get().getAsFile();
        getFiles().delete(spec -> spec.delete(output));
        write(output.toPath(), getLatest().getFiles(), getTarget().getFiles(), getRows().get(), getMajor().get());
    }

    static void write(Path output, Collection<File> latest, Collection<File> target, List<String> rows, int major)
            throws IOException {
        Map<String, List<Key>> requests = groupByOwner(rows);
        Files.createDirectories(output);
        try (URLClassLoader latestClasses = classLoader(latest);
             URLClassLoader targetClasses = classLoader(target)) {
            generateStubs(output, requests, latestClasses, targetClasses, major);
        }
    }

    private static void generateStubs(Path output, Map<String, List<Key>> requests,
                                      ClassLoader latestClasses, ClassLoader targetClasses, int major) throws IOException {
        Deque<String> pending = new ArrayDeque<>(requests.keySet());
        Set<String> visited = new HashSet<>();
        while (!pending.isEmpty()) {
            String name = pending.removeFirst();
            if (!visited.add(name) || name.startsWith("java/")) {
                continue;
            }

            ClassNode target = readClass(targetClasses, name);
            ClassNode stub = selectStub(latestClasses, name, target, requests.get(name));
            if (stub == null) {
                continue;
            }

            enqueueRelatedClasses(pending, name, stub);
            writeStub(output, name, stub, target, major);
        }
    }

    private static ClassNode selectStub(ClassLoader latestClasses, String name, ClassNode target,
                                        List<Key> requested) throws IOException {
        if (target != null && requested == null) {
            return null;
        }
        ClassNode latest = readClass(latestClasses, name);
        if (latest == null || requested == null) {
            return latest;
        }
        return StubBytecode.addsRequestedMember(latest, target, requested) ? latest : null;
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

    private static ClassNode readClass(ClassLoader loader, String name) throws IOException {
        try (InputStream input = loader.getResourceAsStream(name + ".class")) {
            if (input == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
            return node;
        }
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

    private static void writeStub(Path output, String name, ClassNode stub, ClassNode target, int major)
            throws IOException {
        Path file = output.resolve(name + ".class").normalize();
        if (!file.startsWith(output)) {
            throw new IOException("Invalid stub path: " + name);
        }
        Files.createDirectories(file.getParent());
        Files.write(file, StubBytecode.generate(stub, target, major));
    }
}
