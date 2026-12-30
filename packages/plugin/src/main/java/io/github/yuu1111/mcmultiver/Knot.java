package io.github.yuu1111.mcmultiver;

import groovy.json.JsonSlurper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.dsl.DependencyHandler;
import org.gradle.api.file.Directory;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.FileSystemLocation;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.compile.JavaCompile;

public final class Knot {
    private Knot() {}

    public static File configure(Project project, String minecraft, String fabricLoader, String fabricApi,
                                 String producerTask) {
        project.getRepositories().maven(repo -> {
            repo.setUrl("https://maven.fabricmc.net/");
            repo.content(filter -> filter.includeGroupByRegex("net[.]fabricmc.*"));
        });
        project.getRepositories().mavenCentral();
        Configuration knot = project.getConfigurations().create("knot");
        Configuration bundle = project.getConfigurations().create("apiBundle");
        DependencyHandler dependencies = project.getDependencies();
        dependencies.add("knot", "net.fabricmc:fabric-loader:" + fabricLoader + "@jar");
        dependencies.add("knot", "net.fabricmc:sponge-mixin:0.17.5+mixin.0.8.7@jar");
        for (String module : List.of("asm", "asm-analysis", "asm-commons", "asm-tree", "asm-util")) {
            dependencies.add("knot", "org.ow2.asm:" + module + ":9.10.1@jar");
        }
        dependencies.add("apiBundle", "net.fabricmc.fabric-api:fabric-api:" + fabricApi + "@jar");

        File cache = new File(project.getGradle().getGradleUserHomeDir(), "caches/neoformruntime/artifacts");
        String prefix = "minecraft_" + minecraft + "_";
        File client = new File(cache, prefix + "client.jar");
        File server = new File(cache, prefix + "server.jar");
        File manifest = new File(cache, prefix + "version_manifest.json");
        Provider<Directory> game = project.getLayout().getBuildDirectory().dir("minecraft");
        Provider<Directory> api = project.getLayout().getBuildDirectory().dir("api");
        dependencies.add("implementation", project.files(knot));
        dependencies.add("implementation", project.files(client,
                project.fileTree(game).include("lib/**/*.jar"), project.fileTree(api).include("**/*.jar"))
                .builtBy("prepareVanilla", "unpackApi"));
        project.getTasks().withType(JavaCompile.class).configureEach(task -> task.dependsOn("unpackApi", "prepareVanilla"));

        project.getTasks().register("unpackApi", Sync.class, task -> {
            FileCollection loader = knot.filter(file -> file.getName().startsWith("fabric-loader-"));
            task.from(project.zipTree(loader.getElements().map(Knot::singleJar)),
                    spec -> spec.include("META-INF/jars/mixinextras-fabric-*.jar"));
            task.from(project.zipTree(bundle.getElements().map(Knot::singleJar)),
                    spec -> spec.include("META-INF/jars/*.jar"));
            task.into(api);
        });
        project.getTasks().register("prepareVanilla", task -> {
            String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
            String platform = os.contains("windows") ? "windows" : os.contains("mac") ? "osx" : "linux";
            task.dependsOn(producerTask);
            task.getInputs().files(manifest, server, client);
            task.getInputs().property("platform", platform + System.getProperty("os.arch"));
            Path output = game.get().getAsFile().toPath();
            task.getOutputs().dir(output.toFile());
            FileCollection archives = project.getObjects().fileCollection().from(project.zipTree(server)
                    .matching(spec -> spec.include("META-INF/versions/**/*.jar")));
            task.doLast(action -> {
                try {
                    prepare(manifest, client, server, archives, platform, output, action.getTemporaryDir().toPath());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        });
        return client;
    }

    private static File singleJar(Set<FileSystemLocation> files) {
        if (files.size() != 1) {
            throw new GradleException("Expected a single JAR, got " + files);
        }
        return files.iterator().next().getAsFile();
    }

    private static void prepare(File manifest, File client, File server, FileCollection archives, String platform,
                                Path output, Path temporary) throws IOException {
        Map<?, ?> metadata = (Map<?, ?>) new JsonSlurper().parse(manifest);
        Map<?, ?> downloads = (Map<?, ?>) metadata.get("downloads");
        verify(client.toPath(), (Map<?, ?>) downloads.get("client"));
        verify(server.toPath(), (Map<?, ?>) downloads.get("server"));
        Files.createDirectories(output);
        Files.copy(archives.getSingleFile().toPath(), output.resolve("server.jar"), StandardCopyOption.REPLACE_EXISTING);
        Path lib = output.resolve("lib");
        List<String> paths = new ArrayList<>();
        for (Object entry : (List<?>) metadata.get("libraries")) {
            Map<?, ?> dependency = (Map<?, ?>) entry;
            if (!applies(dependency, platform)) {
                continue;
            }
            Map<?, ?> files = (Map<?, ?>) dependency.get("downloads");
            Map<?, ?> artifact = (Map<?, ?>) files.get("artifact");
            Path path = lib.resolve((String) artifact.get("path")).normalize();
            if (!path.startsWith(lib)) {
                throw new GradleException("Invalid library path: " + path);
            }
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                Path tmp = temporary.resolve(path.getFileName());
                try (InputStream input = URI.create((String) artifact.get("url")).toURL().openStream()) {
                    Files.copy(input, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                verify(tmp, artifact);
                Files.move(tmp, path);
            }
            verify(path, artifact);
            paths.add(path.toString());
        }
        Files.writeString(output.resolve("classpath.txt"), String.join(File.pathSeparator, paths));
    }

    private static boolean applies(Map<?, ?> dependency, String platform) {
        if (((String) dependency.get("name")).matches(".*-(arm32|arm64|x86)$")) {
            return false;
        }
        if (!(dependency.get("rules") instanceof List<?> rules) || rules.isEmpty()) {
            return true;
        }
        for (Object entry : rules) {
            Map<?, ?> rule = (Map<?, ?>) entry;
            if ("allow".equals(rule.get("action")) && rule.get("os") instanceof Map<?, ?> os
                    && platform.equals(os.get("name"))) {
                return true;
            }
        }
        return false;
    }

    private static void verify(Path path, Map<?, ?> artifact) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (InputStream input = new DigestInputStream(Files.newInputStream(path), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(artifact.get("sha1"))) {
                throw new GradleException("Hash mismatch: " + path);
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
