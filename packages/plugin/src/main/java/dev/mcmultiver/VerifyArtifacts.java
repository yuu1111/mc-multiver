package dev.mcmultiver;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.*;
import org.gradle.jvm.tasks.Jar;
import org.gradle.work.DisableCachingByDefault;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;

@DisableCachingByDefault(because = "Verification produces no outputs")
public abstract class VerifyArtifacts extends DefaultTask {
    static void registerAll(Project root, Nodes nodes) {
        root.getTasks().register("verifyAll", task -> {
            task.setGroup("verification");
            task.setDescription("Build, test and verify the distribution JAR of every node.");
            for (String id : nodes.targets.keySet()) {
                String path = ":" + id + ":";
                task.dependsOn(path + "build", path + "test", path + "verifyArtifacts");
            }
        });
    }

    static void register(Project project, Nodes.Target target, Nodes nodes, SourceSet main, String artifact) {
        boolean remap = artifact.equals("remapJar");
        registerArchive(project, target, nodes, main, artifact, "verifyArtifacts", remap);
        project.getExtensions().add("multiverArtifacts", new Artifacts(project, nodes, target));
    }

    static void remapped(Project project) {
        var archive = project.getTasks().named("remapJar", Jar.class).flatMap(Jar::getArchiveFile);
        project.getTasks().named("verifyArtifacts", VerifyArtifacts.class, task -> {
            task.getArchive().set(archive);
            task.getRemapped().set(true);
        });
    }

    static void registerArchive(Project project, Nodes.Target target, Nodes nodes, SourceSet main,
                                String artifact, String verification, boolean remap) {
        var archive = project.getTasks().named(artifact, Jar.class).flatMap(Jar::getArchiveFile);
        project.getTasks().register(verification, VerifyArtifacts.class, task -> {
            task.setGroup("verification");
            task.getArchive().set(archive);
            task.getClasses().from(main.getOutput().getClassesDirs());
            task.getMajor().set(target.javaVersion() + 44);
            task.getRemapped().set(remap);
            var foreign = new TreeSet<String>();
            for (String id : nodes.targets.keySet()) foreign.addAll(nodes.bindings(id).values());
            foreign.removeAll(nodes.bindings(target.id()).values());
            task.getForeignImplementations().set(foreign);
        });
    }

    static void check(File archive, Set<File> directories, int major, boolean remapped, Set<String> foreign)
            throws IOException {
        var expected = new TreeMap<String, Path>();
        for (File directory : directories) {
            if (!directory.isDirectory()) continue;
            var root = directory.toPath();
            try (var files = Files.walk(root)) {
                for (Path path : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String name = root.relativize(path).toString().replace(File.separatorChar, '/');
                    if (expected.put(name, path) != null)
                        throw new GradleException("Duplicate production class: " + name);
                }
            }
        }
        var seen = new HashSet<String>();
        try (var zip = new ZipFile(archive)) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                if (!seen.add(name)) throw new GradleException("Duplicate JAR entry: " + name);
                if (!name.endsWith(".class")) continue;
                byte[] bytes;
                try (var in = zip.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                }
                var type = new ClassNode();
                new ClassReader(bytes).accept(type, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (!name.equals(type.name + ".class")) throw new GradleException("Wrong class name: " + name);
                if (type.invisibleAnnotations != null && type.invisibleAnnotations.stream()
                        .anyMatch(annotation -> IdeStubs.MARKER.equals(annotation.desc)))
                    throw new GradleException("IDE stub in JAR: " + name);
                String binary = type.name.replace('/', '.');
                if (foreign.stream().anyMatch(impl -> binary.equals(impl) || binary.startsWith(impl + "$")))
                    throw new GradleException("Another node’s compatibility implementation: " + name);
                if ((type.version & 0xffff) != major)
                    throw new GradleException(name + ": expected class major " + major + ", got " + (type.version & 0xffff));
                Path output = expected.remove(name);
                if (output == null) throw new GradleException("Unexpected JAR class: " + name);
                if (!remapped && !Arrays.equals(bytes, Files.readAllBytes(output)))
                    throw new GradleException("JAR class differs from production output: " + name);
            }
        }
        if (!expected.isEmpty()) throw new GradleException("Missing JAR classes: " + expected.keySet());
    }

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
}
