package io.github.yuu1111.mcmultiver.internal.source;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.lang.model.element.Modifier;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

final class MethodOverlay {
    private MethodOverlay() {}

    static String merge(Path source, Path overlay) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("-proc:none"), null,
                    files.getJavaFileObjectsFromPaths(List.of(source, overlay)));
            Iterator<? extends CompilationUnitTree> units = task.parse().iterator();
            if (!diagnostics.getDiagnostics().isEmpty()) {
                throw new IOException(diagnostics.getDiagnostics().toString());
            }
            SourcePositions positions = Trees.instance(task).getSourcePositions();
            Unit base = new Unit(units.next(), positions);
            Unit patch = new Unit(units.next(), positions);
            boolean fragment = (base.type.getSimpleName() + "Methods").equals(patch.type.getSimpleName().toString());
            if ((!fragment && !base.name().equals(patch.name())) || base.type.getKind() != patch.type.getKind()) {
                throw new IOException("Incompatible overlay: " + overlay + " for " + source);
            }
            String merged = base.apply(patch);
            if (base.unit.getImports().isEmpty()) {
                return merged;
            }
            JavaFileObject input = new javax.tools.SimpleJavaFileObject(source.toUri(), JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return merged;
                }
            };
            JavacTask parsed = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("-proc:none"), null, List.of(input));
            CompilationUnitTree result = parsed.parse().iterator().next();
            if (!diagnostics.getDiagnostics().isEmpty()) {
                throw new IOException(diagnostics.getDiagnostics().toString());
            }
            return new Unit(result, Trees.instance(parsed).getSourcePositions()).withoutUnusedImports();
        }
    }

    private static final class Unit {
        private final CompilationUnitTree unit;
        private final ClassTree type;
        private final SourcePositions positions;
        private final String text;

        Unit(CompilationUnitTree unit, SourcePositions positions) throws IOException {
            if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree declaration)
                    || (declaration.getKind() != Tree.Kind.CLASS && declaration.getKind() != Tree.Kind.INTERFACE)) {
                throw new IOException("Expected one class or interface: " + unit.getSourceFile().getName());
            }
            this.unit = unit;
            this.type = declaration;
            this.positions = positions;
            this.text = unit.getSourceFile().getCharContent(true).toString();
        }

        String name() {
            return unit.getPackageName() + "." + type.getSimpleName();
        }

        int start(Tree tree) {
            return (int) positions.getStartPosition(unit, tree);
        }

        int end(Tree tree) {
            return (int) positions.getEndPosition(unit, tree);
        }

        String withoutUnusedImports() {
            Set<String> used = new HashSet<>();
            new TreeScanner<Void, Void>() {
                @Override
                public Void visitIdentifier(IdentifierTree identifier, Void ignored) {
                    used.add(identifier.getName().toString());
                    return null;
                }
            }.scan(type, null);
            StringBuilder result = new StringBuilder(text);
            for (ImportTree imp : unit.getImports().reversed()) {
                String path = imp.getQualifiedIdentifier().toString();
                String simple = path.substring(path.lastIndexOf('.') + 1);
                if (!imp.isStatic() && !simple.equals("*") && !used.contains(simple)) {
                    result.delete(start(imp), end(imp));
                }
            }
            return result.toString();
        }

        String apply(Unit patch) throws IOException {
            if (!patch.type.getModifiers().getFlags().isEmpty()
                    || patch.type.getExtendsClause() != null || !patch.type.getImplementsClause().isEmpty()
                    || !patch.type.getTypeParameters().isEmpty() || !patch.type.getPermitsClause().isEmpty()) {
                throw new IOException("Method overlays cannot change type declarations: " + name());
            }
            StringBuilder result = new StringBuilder(text);
            StringBuilder added = new StringBuilder();
            Set<String> seen = new HashSet<>();
            Map<Integer, Runnable> replacements = new TreeMap<>(Comparator.reverseOrder());
            for (Tree member : patch.type.getMembers()) {
                if (!(member instanceof MethodTree method) || method.getReturnType() == null) {
                    throw new IOException("Only methods may be overlaid: " + patch.unit.getSourceFile().getName());
                }
                String name = method.getName().toString();
                List<MethodTree> matches = type.getMembers().stream().filter(MethodTree.class::isInstance)
                        .map(MethodTree.class::cast).filter(m -> m.getName().contentEquals(name)).toList();
                if (!seen.add(name) || matches.size() > 1) {
                    throw new IOException("Ambiguous method overlay: " + name() + "#" + name);
                }
                String code = patch.text.substring(patch.start(method), patch.end(method));
                if (type.getKind() == Tree.Kind.CLASS && method.getBody() == null) {
                    if (matches.isEmpty() || matches.getFirst().getBody() == null
                            || method.getModifiers().getFlags().contains(Modifier.ABSTRACT)
                            || method.getModifiers().getFlags().contains(Modifier.NATIVE)) {
                        throw new IOException("Missing or incompatible method body: " + name() + "#" + name);
                    }
                    MethodTree original = matches.getFirst();
                    String signature = code.substring(0, code.length() - 1).stripTrailing();
                    replacements.put(start(original), () -> result.replace(start(original),
                            start(original.getBody()), signature + " "));
                    continue;
                }
                if (matches.isEmpty()) {
                    added.append("\n    ").append(code).append("\n");
                } else {
                    MethodTree original = matches.getFirst();
                    replacements.put(start(original), () -> result.replace(start(original), end(original), code));
                }
            }
            result.insert(end(type) - 1, added);
            replacements.values().forEach(Runnable::run);
            if (!patch.type.getModifiers().getAnnotations().isEmpty()) {
                for (Tree annotation : type.getModifiers().getAnnotations().reversed()) {
                    result.delete(start(annotation), end(annotation));
                }
                for (Tree annotation : patch.type.getModifiers().getAnnotations().reversed()) {
                    result.insert(start(type), patch.text.substring(patch.start(annotation), patch.end(annotation)) + "\n");
                }
            }
            for (ImportTree imp : patch.unit.getImports().reversed()) {
                result.insert(start(type), patch.text.substring(patch.start(imp), patch.end(imp)) + "\n");
            }
            return result.toString();
        }
    }
}
