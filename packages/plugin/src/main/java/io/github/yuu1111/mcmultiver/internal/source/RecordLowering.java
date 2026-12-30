package io.github.yuu1111.mcmultiver.internal.source;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.TreeMap;
import javax.lang.model.element.Modifier;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

final class RecordLowering extends TreeScanner<Void, Void> {
    private final String source;
    private final CompilationUnitTree unit;
    private final SourcePositions positions;
    private final StringBuilder result;
    private final TreeMap<Integer, Runnable> edits = new TreeMap<>(Comparator.reverseOrder());

    private RecordLowering(String source, CompilationUnitTree unit, SourcePositions positions) {
        this.source = source;
        this.unit = unit;
        this.positions = positions;
        result = new StringBuilder(source);
    }

    static String lower(String source) throws IOException {
        if (!source.contains("record")) {
            return source;
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///Input.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("-proc:none"), null, List.of(file));
            CompilationUnitTree unit = task.parse().iterator().next();
            if (!diagnostics.getDiagnostics().isEmpty()) {
                throw new IOException(diagnostics.getDiagnostics().toString());
            }
            RecordLowering lowering = new RecordLowering(source, unit, Trees.instance(task).getSourcePositions());
            lowering.scan(unit, null);
            lowering.edits.values().forEach(Runnable::run);
            return lowering.result.toString();
        }
    }

    private int start(Tree tree) {
        return (int) positions.getStartPosition(unit, tree);
    }

    private int end(Tree tree) {
        return (int) positions.getEndPosition(unit, tree);
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
        if (type.getKind() == Tree.Kind.RECORD) {
            rewrite(type);
        }
        return super.visitClass(type, unused);
    }

    private void rewrite(ClassTree type) {
        String name = type.getSimpleName().toString();
        List<VariableTree> components = type.getMembers().stream().filter(VariableTree.class::isInstance)
                .map(VariableTree.class::cast).filter(v -> !v.getModifiers().getFlags().contains(Modifier.STATIC)).toList();
        List<MethodTree> methods = type.getMembers().stream().filter(MethodTree.class::isInstance)
                .map(MethodTree.class::cast).toList();
        int keyword = source.indexOf("record", Math.max(start(type), end(type.getModifiers())));
        int last = components.isEmpty() ? keyword : end(components.getLast());
        int closeHeader = source.indexOf(')', last);
        StringBuilder body = new StringBuilder();
        if (!unit.getTypeDecls().contains(type) && !type.getModifiers().getFlags().contains(Modifier.STATIC)) {
            body.append("static ");
        }
        body.append("final class ").append(name);
        if (!type.getTypeParameters().isEmpty()) {
            body.append(source, source.indexOf('<', keyword), source.indexOf('(', end(type.getTypeParameters().getLast())));
        }
        int brace = source.indexOf('{', type.getImplementsClause().isEmpty() ? closeHeader : end(type.getImplementsClause().getLast()));
        body.append(source, closeHeader + 1, brace + 1).append('\n');
        StringJoiner parameters = new StringJoiner(", ", "(", ")");
        StringBuilder assignments = new StringBuilder();
        for (VariableTree field : components) {
            String key = field.getName().toString();
            String declaration = field.getType() + " " + key;
            parameters.add(declaration);
            assignments.append("this.").append(key).append(" = ").append(key).append(";\n");
            body.append("private final ").append(declaration).append(";\n");
            if (!declares(methods, key, 0)) {
                body.append("public ").append(declaration).append("() { return this.").append(key).append("; }\n");
            }
        }
        MethodTree canonical = methods.stream().filter(m -> m.getReturnType() == null && matches(m, components))
                .findFirst().orElse(null);
        if (canonical == null) {
            type.getModifiers().getFlags().stream().filter(m -> m == Modifier.PUBLIC || m == Modifier.PROTECTED
                    || m == Modifier.PRIVATE).forEach(m -> body.append(m).append(' '));
            body.append(name).append(parameters).append(" {\n").append(assignments).append("}\n");
        } else if (components.isEmpty() ? !source.substring(start(canonical), start(canonical.getBody())).contains("(")
                : start(canonical.getParameters().getFirst()) < start(canonical)) {
            int open = start(canonical.getBody());
            int close = end(canonical.getBody()) - 1;
            edits.put(open, () -> result.insert(open, parameters));
            edits.put(close, () -> result.insert(close, assignments));
        }
        appendObjectMethods(body, type, methods, components);
        edits.put(keyword, () -> result.replace(keyword, brace + 1, body.toString()));
    }

    private static boolean matches(MethodTree method, List<VariableTree> components) {
        if (method.getParameters().size() != components.size()) {
            return false;
        }
        for (int i = 0; i < components.size(); i++) {
            VariableTree parameter = method.getParameters().get(i);
            VariableTree field = components.get(i);
            if (!parameter.getName().equals(field.getName()) || !parameter.getType().toString().equals(field.getType().toString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean declares(List<MethodTree> methods, String name, int parameters) {
        return methods.stream().anyMatch(m -> m.getName().contentEquals(name) && m.getParameters().size() == parameters);
    }

    private static void appendObjectMethods(StringBuilder body, ClassTree type, List<MethodTree> methods,
                                            List<VariableTree> fields) {
        String name = type.getSimpleName().toString();
        String cast = type.getTypeParameters().isEmpty() ? name : name + "<"
                + String.join(", ", Collections.nCopies(type.getTypeParameters().size(), "?")) + ">";
        StringJoiner equal = new StringJoiner(" && ").setEmptyValue("true");
        StringJoiner text = new StringJoiner(" + \", \" + ").setEmptyValue("\"\"");
        StringBuilder hash = new StringBuilder("int hash = 0;\n");
        for (VariableTree field : fields) {
            String key = field.getName().toString();
            equal.add("java.util.Objects.equals(this." + key + ", that." + key + ")");
            hash.append("hash = hash * 31 + java.util.Objects.hashCode(this.").append(key).append(");\n");
            text.add("\"" + key + "=\" + (java.lang.Object) this." + key);
        }
        if (methods.stream().noneMatch(m -> m.getName().contentEquals("equals") && m.getParameters().size() == 1
                && List.of("Object", "java.lang.Object").contains(m.getParameters().getFirst().getType().toString()))) {
            body.append("@Override public final boolean equals(java.lang.Object value) {\n")
                    .append("if (!(value instanceof ").append(cast).append(")) { return false; }\n")
                    .append(cast).append(" that = (").append(cast).append(") value;\n")
                    .append("return ").append(equal).append("; }\n");
        }
        if (!declares(methods, "hashCode", 0)) {
            body.append("@Override public final int hashCode() {\n").append(hash).append("return hash; }\n");
        }
        if (!declares(methods, "toString", 0)) {
            body.append("@Override public final java.lang.String toString() { return \"").append(name)
                    .append("[\" + ").append(text).append(" + \"]\"; }\n");
        }
    }
}
