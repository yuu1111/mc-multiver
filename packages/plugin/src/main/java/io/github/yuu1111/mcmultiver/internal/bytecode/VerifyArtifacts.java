package io.github.yuu1111.mcmultiver.internal.bytecode;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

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

@DisableCachingByDefault(because = "Verification produces no outputs")
public abstract class VerifyArtifacts extends DefaultTask {

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getArchive();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getClasses();

    @Input
    public abstract Property<Integer> getMajor();

    @Input
    public abstract Property<Boolean> getRemapped();

    @Input
    public abstract SetProperty<String> getForeignImplementations();

    @TaskAction
    public void verify() throws IOException {
        check(getArchive().get().getAsFile(), getClasses().getFiles(), getMajor().get(),
                getRemapped().get(), getForeignImplementations().get());
    }

    static void check(File archive, Set<File> directories, int major, boolean remapped, Set<String> foreign)
            throws IOException {
        Map<String, Path> expected = indexProductionClasses(directories);
        Set<String> seen = new HashSet<>();
        try (ZipFile zip = new ZipFile(archive)) {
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
                if (!name.endsWith(".class")) {
                    continue;
                }

                byte[] bytes;
                try (InputStream input = zip.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                verifyClassHeader(name, bytes, major, foreign);
                verifyProductionOutput(name, bytes, expected.remove(name), remapped);
            }
        }
        if (!expected.isEmpty()) {
            throw new GradleException("Missing JAR classes: " + expected.keySet());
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

    private static void verifyClassHeader(String name, byte[] bytes, int major, Set<String> foreign) {
        ClassNode type = new ClassNode();
        int flags = ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES;
        new ClassReader(bytes).accept(type, flags);
        if (!name.equals(type.name + ".class")) {
            throw new GradleException("Wrong class name: " + name);
        }
        if (type.invisibleAnnotations != null && type.invisibleAnnotations.stream()
                .anyMatch(annotation -> IdeStubs.MARKER.equals(annotation.desc))) {
            throw new GradleException("IDE stub in JAR: " + name);
        }
        String binary = type.name.replace('/', '.');
        if (foreign.stream().anyMatch(impl -> binary.equals(impl) || binary.startsWith(impl + "$"))) {
            throw new GradleException("Another node’s compatibility implementation: " + name);
        }
        int actualMajor = type.version & 0xffff;
        if (actualMajor != major) {
            throw new GradleException(name + ": expected class major " + major + ", got " + actualMajor);
        }
    }

    private static void verifyProductionOutput(String name, byte[] bytes, Path output, boolean remapped)
            throws IOException {
        if (output == null) {
            throw new GradleException("Unexpected JAR class: " + name);
        }
        if (!remapped && !Arrays.equals(bytes, Files.readAllBytes(output))) {
            throw new GradleException("JAR class differs from production output: " + name);
        }
    }
}
