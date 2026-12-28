package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import javax.lang.model.element.*;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

public final class SymbolRewriter extends TreePathScanner<Void, Void> {
    private final JavacTask javac;
    private final Trees trees;
    private final CompilationUnitTree unit;
    private final RenameMap names;
    private final String source;
    private final NavigableMap<Integer, Edit> edits = new TreeMap<>(Comparator.reverseOrder());

    private SymbolRewriter(JavacTask javac, CompilationUnitTree unit, RenameMap names)
            throws IOException {
        this.javac = javac;
        this.trees = Trees.instance(javac);
        this.unit = unit;
        this.names = names;
        source = unit.getSourceFile().getCharContent(true).toString();
    }

    public static Map<Path, String> rewrite(Collection<File> inputs, Collection<File> classpath, List<String> rows)
            throws IOException {
        var compiler = Objects.requireNonNull(ToolProvider.getSystemJavaCompiler(), "A full JDK is required");
        var result = new LinkedHashMap<Path, String>();
        var names = new RenameMap(rows);
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var fm = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            fm.setLocation(StandardLocation.CLASS_PATH, classpath);
            var task = (JavacTask) compiler.getTask(null, fm, diagnostics, List.of("-proc:none", "-implicit:none"),
                    null, fm.getJavaFileObjectsFromFiles(inputs));
            var units = task.parse();
            for (var diagnostic : diagnostics.getDiagnostics()) {
                if (diagnostic.getKind() == Diagnostic.Kind.ERROR) throw new IOException(diagnostic.toString());
            }
            task.analyze();
            for (var unit : units) {
                var scanner = new SymbolRewriter(task, unit, names);
                scanner.scan(unit, null);
                var text = new StringBuilder(scanner.source);
                scanner.edits.forEach((start, edit) -> text.replace(start, edit.end, edit.text));
                result.put(Path.of(unit.getSourceFile().toUri()), text.toString());
            }
        }
        return result;
    }

    private String member(Element symbol) {
        if (!(symbol.getEnclosingElement() instanceof TypeElement owner)) return null;
        String desc;
        if (symbol.getKind() == ElementKind.METHOD) desc = signature((ExecutableElement) symbol);
        else if (symbol.getKind().isField()) desc = descriptor(symbol.asType());
        else return null;
        return names.member(internal(owner), symbol.getSimpleName().toString(), desc);
    }

    private String internal(TypeElement owner) {
        return javac.getElements().getBinaryName(owner).toString().replace('.', '/');
    }

    private String signature(ExecutableElement method) {
        var signature = new StringBuilder("(");
        for (var p : method.getParameters()) signature.append(descriptor(p.asType()));
        return signature.append(")").append(descriptor(method.getReturnType())).toString();
    }

    private String descriptor(TypeMirror mirror) {
        var erased = javac.getTypes().erasure(mirror);
        return switch (erased.getKind()) {
            case BOOLEAN -> "Z";
            case BYTE -> "B";
            case SHORT -> "S";
            case INT -> "I";
            case LONG -> "J";
            case DOUBLE -> "D";
            case FLOAT -> "F";
            case CHAR -> "C";
            case VOID -> "V";
            case ARRAY -> "[" + descriptor(((ArrayType) erased).getComponentType());
            case DECLARED -> "L" + javac.getElements().getBinaryName(
                    (TypeElement) ((DeclaredType) erased).asElement()).toString().replace('.', '/') + ";";
            default -> "?";
        };
    }

    private void reference(Tree node, Name token) {
        Element symbol = trees.getElement(getCurrentPath());
        if (symbol == null || !symbol.getSimpleName().contentEquals(token)) return;
        String replacement;
        if (symbol instanceof TypeElement t) {
            if (t.asType().getKind() != TypeKind.DECLARED) return;
            String binary = javac.getElements().getBinaryName(t).toString();
            String target = names.type(internal(t)).replace('/', '.');
            if (target.equals(binary)) return;
            int prefix = Math.max(binary.lastIndexOf('.'), binary.lastIndexOf('$')) + 1;
            if (!target.startsWith(binary.substring(0, prefix)) || target.lastIndexOf('.') != binary.lastIndexOf('.'))
                throw new IllegalArgumentException("Package moves are not supported: " + binary + " -> " + target);
            replacement = target.substring(prefix);
        } else replacement = member(symbol);
        replace(node, token, replacement);
    }

    private void replace(Tree node, Name token, String replacement) {
        if (replacement == null || token.contentEquals(replacement)) return;
        int end = (int) trees.getSourcePositions().getEndPosition(unit, node);
        int start = end - token.length();
        if (start < 0 || !source.regionMatches(start, token.toString(), 0, token.length()))
            throw new IllegalArgumentException("Cannot isolate identifier " + token + " in " + unit.getSourceFile());
        edits.put(start, new Edit(end, replacement));
    }

    @Override
    public Void visitAnnotation(AnnotationTree node, Void unused) {
        new MixinTargets(javac, names, this::signature).visit(getCurrentPath(), node, (literal, text) -> {
            var positions = trees.getSourcePositions();
            int start = (int) positions.getStartPosition(unit, literal);
            int end = (int) positions.getEndPosition(unit, literal);
            if (start >= 0 && end > start && source.substring(start, end).equals("\"" + literal.getValue() + "\""))
                edits.put(start + 1, new Edit(end - 1, text));
        });
        return super.visitAnnotation(node, unused);
    }

    @Override
    public Void visitImport(ImportTree node, Void unused) {
        if (!node.isStatic() || !(node.getQualifiedIdentifier() instanceof MemberSelectTree select))
            return super.visitImport(node, unused);
        var path = new TreePath(getCurrentPath(), select);
        var symbol = trees.getElement(new TreePath(path, select.getExpression()));
        if (symbol instanceof TypeElement owner && !select.getIdentifier().contentEquals("*")) {
            // A static import can cover several overloads, not just the one used at a call site.
            var names = new HashSet<String>();
            for (var element : javac.getElements().getAllMembers(owner)) {
                if (element.getModifiers().contains(Modifier.STATIC)
                        && element.getSimpleName().contentEquals(select.getIdentifier())) {
                    var mapped = member(element);
                    if (mapped != null) names.add(mapped);
                }
            }
            if (names.size() > 1) throw new IllegalArgumentException(
                    "Ambiguous renamed static import; qualify uses explicitly: " + select);
            if (!names.isEmpty()) replace(select, select.getIdentifier(), names.iterator().next());
        }
        return super.visitImport(node, unused);
    }

    @Override
    public Void visitIdentifier(IdentifierTree node, Void unused) {
        reference(node, node.getName());
        return null;
    }

    @Override
    public Void visitMemberSelect(MemberSelectTree node, Void unused) {
        reference(node, node.getIdentifier());
        return super.visitMemberSelect(node, unused);
    }

    @Override
    public Void visitMemberReference(MemberReferenceTree node, Void unused) {
        reference(node, node.getName());
        return super.visitMemberReference(node, unused);
    }

    private record Edit(int end, String text) {
    }
}
