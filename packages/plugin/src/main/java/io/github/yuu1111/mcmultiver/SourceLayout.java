package io.github.yuu1111.mcmultiver;

import io.github.yuu1111.mcmultiver.internal.model.NodeTarget;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.gradle.api.GradleException;

public final class SourceLayout {
    private static final Pattern MODULE = Pattern.compile("v([0-9]+(?:_[0-9]+){1,2})(?:_([a-z][a-z0-9]*))?");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

    private static final Pattern DIRECT = Pattern.compile("\\bv[0-9]+(?:_[0-9]+)+(?:_[a-z][a-z0-9]*)?\\s*\\.\\s*(?:\\w+Impl\\b|\\*)");

    private SourceLayout() {}

    public static String version(String module) {
        Matcher matcher = MODULE.matcher(module);
        if (!matcher.matches() || forbidden(module)) {
            throw new GradleException("Invalid implementation module: " + module);
        }
        String version = matcher.group(1).replace('_', '.');
        String selector = matcher.group(2);
        if (selector != null && LOADERS.contains(selector)) {
            NodeTarget.forVersion(version, Loader.valueOf(selector.toUpperCase(java.util.Locale.ROOT)));
        }
        return version;
    }

    private static boolean forbidden(String name) {
        return name.matches("(?i)(?:.*_)?(?:legacy.*|early.*|before.*|since.*|.*[0-9]to[0-9]+.*|to[0-9]+.*|bridge)");
    }

    private static final Pattern VERSION = Pattern.compile("v[0-9]+(?:_[0-9]+){1,2}");
    private static final Set<String> LOADERS = Set.of("fabric", "forge", "neoforge");

    public record Entry(String module, Path output) {
        public String implementation() {
            String name = output.getFileName().toString();
            return output.resolveSibling(module).resolve(name.substring(0, name.length() - 5))
                    .toString().replace(java.io.File.separatorChar, '.');
        }
    }

    public record Layout(String namespace, Set<String> selectors) {
        public Layout {
            selectors = Set.copyOf(selectors);
        }

        public static Layout of(String namespace, Set<String> modules) {
            Set<String> selectors = new java.util.HashSet<>(LOADERS);
            for (String module : modules) {
                String version = "v" + version(module).replace('.', '_');
                if (!version.equals(module)) {
                    selectors.add(module.substring(version.length() + 1));
                }
            }
            return new Layout(namespace, selectors);
        }

        public Entry resolve(Path path, boolean javaSource) {
            int start = -1;
            for (int i = 0; i < path.getNameCount() - 1; i++) {
                String part = path.getName(i).toString();
                if (forbidden(part) || part.equals("tests") || part.endsWith("_tests")) {
                    throw unexpected(path);
                }
                if (part.matches("v[0-9].*")) {
                    if (start >= 0 || !VERSION.matcher(part).matches()) {
                        throw unexpected(path);
                    }
                    start = i;
                }
            }
            if (javaSource && !namespace.isEmpty()) {
                Path base = Path.of(namespace.replace('.', '/'));
                int depth = base.getNameCount();
                if (!path.startsWith(base) || path.getNameCount() <= depth + 1) {
                    throw unexpected(path);
                }
                if (start < 0 && path.getName(depth).toString().equals("common")) {
                    return new Entry("", base.resolve(path.subpath(depth + 1, path.getNameCount())));
                }
                if (start != depth) {
                    throw unexpected(path);
                }
            }
            if (start < 0) {
                return new Entry("", path);
            }
            Path prefix = start == 0 ? Path.of("") : path.subpath(0, start);
            if (!javaSource && start != 0) {
                throw unexpected(path);
            }
            String module = path.getName(start).toString();
            int end = start + 1;
            if (end < path.getNameCount() - 1 && selectors.contains(path.getName(end).toString())) {
                module += "_" + path.getName(end++);
            }
            if (javaSource && end < path.getNameCount() - 1 && LOADERS.contains(path.getName(end).toString())) {
                throw unexpected(path);
            }
            return new Entry(module, prefix.resolve(path.subpath(end, path.getNameCount())));
        }
    }

    public static String implementation(String api, String type) {
        int split = api.lastIndexOf('.') + 1;
        String pkg = api.substring(0, split);
        String suffix = "." + api.substring(split) + "Impl";
        if (!type.startsWith(pkg) || !type.endsWith(suffix) || type.length() <= pkg.length() + suffix.length()) {
            throw new GradleException("Expected " + pkg + "v<version>" + suffix + ", got " + type);
        }
        String module = type.substring(pkg.length(), type.length() - suffix.length());
        version(module);
        return module;
    }

    static void validate(Path root, Set<String> modules, Set<String> implementations, Layout layout) throws IOException {
        if (Files.notExists(root)) {
            return;
        }
        try (java.util.stream.Stream<Path> entries = Files.walk(root)) {
            for (Path file : entries.toList()) {
                if (file.equals(root)) {
                    continue;
                }
                Path path = root.relativize(file);
                String name = file.getFileName().toString();
                String set = path.getName(0).toString();
                if (Files.isSymbolicLink(file) || !(set.equals("main") || set.equals("test"))) {
                    throw unexpected(file);
                }
                if (path.getNameCount() == 1) {
                    continue;
                }
                String kind = path.getName(1).toString();
                if (!Set.of("java", "resources", "templates", "access").contains(kind)) {
                    throw unexpected(file);
                }
                if (!set.equals("main") || path.getNameCount() == 2) {
                    continue;
                }
                if (Files.isDirectory(file)) {
                    continue;
                }
                if (forbidden(name) || name.endsWith("_tests") || name.equals("tests")
                        || name.matches("v[0-9].*") && !VERSION.matcher(name).matches()) {
                    throw unexpected(file);
                }
                Path relative = path.subpath(2, path.getNameCount());
                Entry entry = layout.resolve(relative, kind.equals("java"));
                if (!entry.module().isEmpty() && !modules.contains(entry.module())) {
                    throw unexpected(file);
                }
                if (kind.equals("java")) {
                    validateJava(file, relative, implementations, entry);
                }
            }
        }
    }

    private static void validateJava(Path file, Path path, Set<String> implementations, Entry entry) throws IOException {
        String name = file.getFileName().toString();
        boolean variant = !entry.module().isEmpty();
        if (!name.endsWith(".java") || name.endsWith("Methods.java") && !variant) {
            throw unexpected(file);
        }
        String text = Files.readString(file);
        Matcher matcher = PACKAGE.matcher(text);
        String pkg = path.getParent() == null ? "" : path.getParent().toString().replace(java.io.File.separatorChar, '.');
        String type = name.substring(0, name.length() - 5);
        if (!variant && DIRECT.matcher(text).find()
                || !pkg.equals(matcher.find() ? matcher.group(1) : "")
                || variant && !Pattern.compile("\\b(?:class|record|interface|enum)\\s+" + Pattern.quote(type) + "\\b").matcher(text).find()
                || type.endsWith("Impl") && (!variant || !implementations.contains(entry.implementation()))) {
            throw unexpected(file);
        }
    }

    private static GradleException unexpected(Path path) {
        return new GradleException("Unexpected source layout entry: " + path);
    }
}
