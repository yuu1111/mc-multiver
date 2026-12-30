package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

public final class SymbolRewriter extends TreePathScanner<Void, Void> {
    private final Trees trees;
    private final CompilationUnitTree unit;
    private final SymbolNames symbols;
    private final RenameMap mappings;
    private final String source;
    private final MixinTargets mixinTargets;
    private final Set<String> explicitImports = new HashSet<>();
    private final NavigableMap<Integer, Edit> edits = new TreeMap<>(Comparator.reverseOrder());

    private SymbolRewriter(JavacTask javac, CompilationUnitTree unit, RenameMap names) throws IOException {
        this.trees = Trees.instance(javac);
        this.unit = unit;
        this.symbols = new SymbolNames(javac, names);
        this.mappings = names;
        this.mixinTargets = new MixinTargets(javac, names, symbols::signature);
        this.source = unit.getSourceFile().getCharContent(true).toString();
    }

    public static Map<Path, String> rewrite(Collection<File> inputs, Collection<File> classpath, List<String> rows)
            throws IOException {
        JavaCompiler compiler = Objects.requireNonNull(ToolProvider.getSystemJavaCompiler(), "A full JDK is required");
        RenameMap names = new RenameMap(rows);
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(
                diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            files.setLocation(StandardLocation.CLASS_PATH, classpath);
            List<String> options = List.of("-proc:none", "-implicit:none");
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromFiles(inputs));
            Iterable<? extends CompilationUnitTree> units = task.parse();
            checkSyntax(diagnostics);
            task.analyze();

            Map<Path, String> result = new LinkedHashMap<>();
            for (CompilationUnitTree unit : units) {
                Path path = Path.of(unit.getSourceFile().toUri());
                result.put(path, new SymbolRewriter(task, unit, names).rewriteUnit());
            }
            return result;
        }
    }

    private static void checkSyntax(DiagnosticCollector<JavaFileObject> diagnostics) throws IOException {
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                throw new IOException(diagnostic.toString());
            }
        }
    }

    private String rewriteUnit() {
        scan(unit, null);
        StringBuilder text = new StringBuilder(source);
        edits.forEach((start, edit) -> text.replace(start, edit.end, edit.text));
        return text.toString();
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

    @Override
    public Void visitAnnotation(AnnotationTree node, Void unused) {
        mixinTargets.visit(getCurrentPath(), node, this::replaceLiteral);
        return super.visitAnnotation(node, unused);
    }

    @Override
    public Void visitImport(ImportTree node, Void unused) {
        if (!(node.getQualifiedIdentifier() instanceof MemberSelectTree select)
                || select.getIdentifier().contentEquals("*")) {
            return super.visitImport(node, unused);
        }
        if (node.isStatic()) {
            TreePath path = new TreePath(getCurrentPath(), select);
            Element symbol = trees.getElement(new TreePath(path, select.getExpression()));
            if (symbol instanceof TypeElement owner) {
                replace(select, select.getIdentifier(), symbols.staticImport(owner, select));
            }
        } else {
            String path = select.toString();
            explicitImports.add(path);
            // Symbol resolution alone misses imports from overlays compiled against a different node.
            String target = mappings.type(path.replace('.', '/')).replace('/', '.');
            if (!path.equals(target) && target.endsWith("." + select.getIdentifier())) {
                replaceQualifier(select.getExpression(), target.substring(0, target.lastIndexOf('.')));
                return null;
            }
        }
        return super.visitImport(node, unused);
    }

    @Override
    public Void visitMethod(MethodTree node, Void unused) {
        if (mappings.snapshot() && trees.getElement(getCurrentPath()) instanceof ExecutableElement method) {
            String target = symbols.overridden(method);
            if (target != null && !node.getName().contentEquals(target)) {
                renameDeclaration(node, node.getReturnType(), node.getName(), target);
            }
        }
        return super.visitMethod(node, unused);
    }

    private void renameDeclaration(Tree node, Tree type, Name name, String replacement) {
        int start = (int) trees.getSourcePositions().getEndPosition(unit, type);
        int index = source.indexOf(name.toString(), start);
        if (index < start || index >= trees.getSourcePositions().getEndPosition(unit, node)) {
            throw new IllegalArgumentException("Cannot locate mapped declaration: " + name);
        }
        edits.put(index, new Edit(index + name.length(), replacement));
    }

    @Override
    public Void visitVariable(VariableTree node, Void unused) {
        String shadow = mixinTargets.shadow(trees.getElement(getCurrentPath()));
        if (shadow != null && !node.getName().contentEquals(shadow)) {
            renameDeclaration(node, node.getType(), node.getName(), shadow);
        }
        return super.visitVariable(node, unused);
    }

    private void reference(Tree node, Name token) {
        Element symbol = trees.getElement(getCurrentPath());
        if (symbol == null || !symbol.getSimpleName().contentEquals(token)) {
            return;
        }
        String shadow = mixinTargets.shadow(symbol);
        String replacement = shadow == null ? symbols.replacement(symbol) : shadow;
        if (symbol instanceof TypeElement type && replacement != null && replacement.contains(".")) {
            int split = replacement.lastIndexOf('.');
            if (node instanceof MemberSelectTree select) {
                replaceQualifier(select.getExpression(), replacement.substring(0, split));
                replacement = replacement.substring(split + 1);
            } else if (explicitImports.contains(type.getQualifiedName().toString())) {
                replacement = replacement.substring(split + 1);
            }
        }
        replace(node, token, replacement);
    }

    private void replaceQualifier(Tree qualifier, String replacement) {
        SourcePositions positions = trees.getSourcePositions();
        int start = (int) positions.getStartPosition(unit, qualifier);
        int end = (int) positions.getEndPosition(unit, qualifier);
        if (start >= 0 && end > start) {
            edits.put(start, new Edit(end, replacement));
        }
    }

    private void replace(Tree node, Name token, String replacement) {
        if (replacement == null || token.contentEquals(replacement)) {
            return;
        }
        int end = (int) trees.getSourcePositions().getEndPosition(unit, node);
        // javac inserts inferred types for var, but there is no type token to edit.
        if (end == javax.tools.Diagnostic.NOPOS) {
            return;
        }
        int start = end - token.length();
        if (start < 0 || !source.regionMatches(start, token.toString(), 0, token.length())) {
            throw new IllegalArgumentException("Cannot isolate identifier " + token + " in " + unit.getSourceFile());
        }
        edits.put(start, new Edit(end, replacement));
    }

    private void replaceLiteral(LiteralTree literal, String text) {
        SourcePositions positions = trees.getSourcePositions();
        int start = (int) positions.getStartPosition(unit, literal);
        int end = (int) positions.getEndPosition(unit, literal);
        if (start >= 0 && end > start && (source.substring(start, end).equals("\"" + literal.getValue() + "\"")
                || mappings.snapshot() && source.charAt(start) == '"' && source.charAt(end - 1) == '"')) {
            edits.put(start + 1, new Edit(end - 1, text));
        }
    }

    private record Edit(int end, String text) {
    }
}
