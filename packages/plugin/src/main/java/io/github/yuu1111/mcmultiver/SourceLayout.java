package io.github.yuu1111.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.gradle.api.GradleException;

public final class SourceLayout {
    private static final Pattern MODULE = Pattern.compile("v([0-9]+(?:_[0-9]+){1,2})(?:_[a-z][a-z0-9]*)?");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

    private static final Pattern DIRECT = Pattern.compile("\\bv[0-9]+(?:_[0-9]+)+(?:_[a-z][a-z0-9]*)?\\s*\\.\\s*(?:\\w+Impl\\b|\\*)");

    private SourceLayout() {}

    public static String version(String module) {
        Matcher matcher = MODULE.matcher(module);
        if (!matcher.matches() || forbidden(module)) {
            throw new GradleException("Invalid implementation module: " + module);
        }
        return matcher.group(1).replace('_', '.');
    }

    private static boolean forbidden(String name) {
        return name.matches("(?i)(?:.*_)?(?:legacy.*|early.*|before.*|since.*|.*[0-9]to[0-9]+.*|to[0-9]+.*|bridge)");
    }

    public static boolean module(String name) {
        return MODULE.matcher(name).matches();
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

    static void validate(Path root, Set<String> modules, Set<String> implementations) throws IOException {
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
                if (forbidden(name) || name.matches("v[0-9].*") && !modules.contains(name)) {
                    throw unexpected(file);
                }
                if (kind.equals("resources") && module(name) && path.getNameCount() != 3) {
                    throw unexpected(file);
                }
                if (kind.equals("java")) {
                    validateJava(file, path.subpath(2, path.getNameCount()), implementations);
                }
            }
        }
    }

    private static void validateJava(Path file, Path path, Set<String> implementations) throws IOException {
        if (Files.isDirectory(file)) {
            if (path.getNameCount() > 1 && module(path.getParent().getFileName().toString())) {
                throw unexpected(file);
            }
            return;
        }
        String name = file.getFileName().toString();
        boolean variant = path.getParent() != null && module(path.getParent().getFileName().toString());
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
                || type.endsWith("Impl") && !implementations.contains(pkg + "." + type)) {
            throw unexpected(file);
        }
    }

    private static GradleException unexpected(Path path) {
        return new GradleException("Unexpected source layout entry: " + path);
    }
}
