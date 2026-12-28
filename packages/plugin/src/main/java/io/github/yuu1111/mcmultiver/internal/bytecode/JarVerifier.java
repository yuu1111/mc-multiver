package io.github.yuu1111.mcmultiver.internal.bytecode;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.gradle.api.GradleException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

record JarVerifier(int expectedMajor, boolean remapped, Set<String> foreignImplementations) {
    private static final int HEADER_FLAGS = ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES;

    void verify(File archive, Set<File> directories) throws IOException {
        Map<String, Path> remaining = indexProductionClasses(directories);
        try (ZipFile zip = new ZipFile(archive)) {
            verifyEntries(zip, remaining);
        }
        if (!remaining.isEmpty()) {
            throw new GradleException("Missing JAR classes: " + remaining.keySet());
        }
    }

    private static Map<String, Path> indexProductionClasses(Set<File> directories) throws IOException {
        Map<String, Path> classes = new TreeMap<>();
        for (File directory : directories) {
            if (!directory.isDirectory()) {
                continue;
            }
            Path root = directory.toPath();
            try (Stream<Path> files = Files.walk(root)) {
                for (Path path : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String name = root.relativize(path).toString().replace(File.separatorChar, '/');
                    if (classes.put(name, path) != null) {
                        throw new GradleException("Duplicate production class: " + name);
                    }
                }
            }
        }
        return classes;
    }

    private void verifyEntries(ZipFile zip, Map<String, Path> remaining) throws IOException {
        Set<String> seen = new HashSet<>();
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (entry.isDirectory()) {
                continue;
            }
            String name = entry.getName();
            if (!seen.add(name)) {
                throw new GradleException("Duplicate JAR entry: " + name);
            }
            if (name.endsWith(".class")) {
                byte[] bytes = readClass(zip, entry);
                verifyClassHeader(name, bytes);
                verifyProductionOutput(name, bytes, remaining.remove(name));
            }
        }
    }

    private static byte[] readClass(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream input = zip.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }

    private void verifyClassHeader(String name, byte[] bytes) {
        ClassNode type = new ClassNode();
        new ClassReader(bytes).accept(type, HEADER_FLAGS);
        if (!name.equals(type.name + ".class")) {
            throw new GradleException("Wrong class name: " + name);
        }
        if (type.invisibleAnnotations != null && type.invisibleAnnotations.stream()
                .anyMatch(annotation -> StubBytecode.MARKER.equals(annotation.desc))) {
            throw new GradleException("IDE stub in JAR: " + name);
        }
        String binaryName = type.name.replace('/', '.');
        if (foreignImplementations.stream().anyMatch(implementation ->
                binaryName.equals(implementation) || binaryName.startsWith(implementation + "$"))) {
            throw new GradleException("Another node’s compatibility implementation: " + name);
        }
        int actualMajor = type.version & 0xffff;
        if (actualMajor != expectedMajor) {
            throw new GradleException(name + ": expected class major " + expectedMajor + ", got " + actualMajor);
        }
    }

    private void verifyProductionOutput(String name, byte[] bytes, Path output) throws IOException {
        if (output == null) {
            throw new GradleException("Unexpected JAR class: " + name);
        }
        if (!remapped && !Arrays.equals(bytes, Files.readAllBytes(output))) {
            throw new GradleException("JAR class differs from production output: " + name);
        }
    }
}
