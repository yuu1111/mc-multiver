package io.github.yuu1111.mcmultiver;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.gradle.api.GradleException;

public final class SourceLayout {
    private final Set<String> versions;
    private final ReleaseVersion first;

    private SourceLayout(Set<String> versions) {
        this.versions = versions;
        first = versions.stream().map(ReleaseVersion::parse).min(ReleaseVersion::compareTo).orElse(null);
    }

    static void validate(Path root, Set<String> versions) throws IOException {
        if (Files.notExists(root)) {
            return;
        }
        new SourceLayout(versions).validateRoot(root, root.endsWith("src"));
    }

    private void validateRoot(Path root, boolean project) throws IOException {
        for (Path child : directories(root)) {
            String name = child.getFileName().toString();
            switch (name) {
                case "main" -> validateLayer(child, Set.of("java", "resources", "access"));
                case "loader" -> validateLoaders(child, false);
                case "before", "since" -> {
                    for (Path layer : directories(child)) {
                        String version = layer.getFileName().toString();
                        if (!versions.contains(version)) {
                            throw new GradleException("Unregistered Minecraft version: " + layer);
                        }
                        if (name.equals("before") && ReleaseVersion.parse(version).equals(first)) {
                            throw new GradleException("No registered version before the earliest release: " + layer);
                        }
                        validateLayer(layer, Set.of("java", "resources", "methods", "remove.txt", "loader"));
                    }
                }
                case "test" -> {
                    if (!project) {
                        throw unexpected(child);
                    }
                    validateLayer(child, Set.of("java", "resources"));
                }
                case "role" -> {
                    if (!project) {
                        throw unexpected(child);
                    }
                    for (Path role : directories(child)) {
                        if (!role.getFileName().toString().matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]*")) {
                            throw unexpected(role);
                        }
                        validateRoot(role, false);
                    }
                }
                default -> throw unexpected(child);
            }
        }
    }

    private static void validateLoaders(Path root, boolean versioned) throws IOException {
        for (Path loader : directories(root)) {
            if (Arrays.stream(Loader.values()).noneMatch(value -> value.id().equals(loader.getFileName().toString()))) {
                throw unexpected(loader);
            }
            validateLayer(loader, versioned ? Set.of("java", "resources", "methods", "remove.txt") : Set.of("java", "resources"));
        }
    }

    private static void validateLayer(Path layer, Set<String> allowed) throws IOException {
        for (Path entry : children(layer)) {
            String name = entry.getFileName().toString();
            if (!allowed.contains(name)) {
                throw unexpected(entry);
            }
            if (name.equals("remove.txt")) {
                removals(layer.toFile());
            } else if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                throw unexpected(entry);
            } else if (name.equals("loader")) {
                validateLoaders(entry, true);
            }
        }
    }

    private static List<Path> directories(Path root) throws IOException {
        List<Path> paths = children(root);
        for (Path path : paths) {
            if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                throw unexpected(path);
            }
        }
        return paths;
    }

    private static List<Path> children(Path root) throws IOException {
        try (java.util.stream.Stream<Path> paths = Files.list(root)) {
            return paths.sorted().toList();
        }
    }

    private static GradleException unexpected(Path path) {
        return new GradleException("Unexpected source layout entry: " + path);
    }

    public static Set<String> removals(File layer) {
        Path file = layer.toPath().resolve("remove.txt");
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Set.of();
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw unexpected(file);
        }
        Set<String> removals = new LinkedHashSet<>();
        try {
            int number = 0;
            for (String line : Files.readAllLines(file)) {
                number++;
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.split("/", -1);
                if (parts.length < 2 || !Set.of("java", "resources", "methods").contains(parts[0])
                        || (!parts[0].equals("resources") && !line.endsWith(".java"))
                        || line.contains("\\") || line.contains(":") || !line.equals(line.strip())
                        || Arrays.stream(parts).anyMatch(part -> part.isBlank() || part.equals(".") || part.equals(".."))) {
                    throw new GradleException(file + ":" + number + ": Invalid removal path: " + line);
                }
                removals.add(line);
            }
        } catch (IOException exception) {
            throw new GradleException("Cannot read " + file, exception);
        }
        return Set.copyOf(removals);
    }
}
