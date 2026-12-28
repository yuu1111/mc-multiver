package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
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
    private final MixinTargets mixinTargets;
    private final NavigableMap<Integer, Edit> edits = new TreeMap<>(Comparator.reverseOrder());

    private SymbolRewriter(JavacTask javac, CompilationUnitTree unit, RenameMap names)
            throws IOException {
        this.javac = javac;
        this.trees = Trees.instance(javac);
        this.unit = unit;
        this.names = names;
        this.mixinTargets = new MixinTargets(javac, names, this::signature);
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
            for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
                if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                    throw new IOException(diagnostic.toString());
                }
            }

            task.analyze();
            Map<Path, String> result = new LinkedHashMap<>();
            for (CompilationUnitTree unit : units) {
                Path path = Path.of(unit.getSourceFile().toUri());
                result.put(path, new SymbolRewriter(task, unit, names).rewriteUnit());
            }
            return result;
        }
    }

    private String rewriteUnit() {
        scan(unit, null);
        StringBuilder text = new StringBuilder(source);
        edits.forEach((start, edit) -> text.replace(start, edit.end, edit.text));
        return text.toString();
    }

    private String member(Element symbol) {
        if (!(symbol.getEnclosingElement() instanceof TypeElement owner)) {
            return null;
        }
        String descriptor;
        if (symbol.getKind() == ElementKind.METHOD) {
            descriptor = signature((ExecutableElement) symbol);
        } else if (symbol.getKind().isField()) {
            descriptor = descriptor(symbol.asType());
        } else {
            return null;
        }
        return names.member(internal(owner), symbol.getSimpleName().toString(), descriptor);
    }

    private String internal(TypeElement owner) {
        return javac.getElements().getBinaryName(owner).toString().replace('.', '/');
    }

    private String signature(ExecutableElement method) {
        StringBuilder signature = new StringBuilder("(");
        for (VariableElement parameter : method.getParameters()) {
            signature.append(descriptor(parameter.asType()));
        }
        return signature.append(")").append(descriptor(method.getReturnType())).toString();
    }

    private String descriptor(TypeMirror mirror) {
        TypeMirror erased = javac.getTypes().erasure(mirror);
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
            case DECLARED -> "L" + internal((TypeElement) ((DeclaredType) erased).asElement()) + ";";
            default -> "?";
        };
    }

    private void reference(Tree node, Name token) {
        Element symbol = trees.getElement(getCurrentPath());
        if (symbol == null || !symbol.getSimpleName().contentEquals(token)) {
            return;
        }
        String replacement = symbol instanceof TypeElement type ? typeName(type) : member(symbol);
        replace(node, token, replacement);
    }

    private String typeName(TypeElement type) {
        if (type.asType().getKind() != TypeKind.DECLARED) {
            return null;
        }
        String binary = javac.getElements().getBinaryName(type).toString();
        String target = names.type(internal(type)).replace('/', '.');
        if (target.equals(binary)) {
            return null;
        }
        int prefix = Math.max(binary.lastIndexOf('.'), binary.lastIndexOf('$')) + 1;
        if (!target.startsWith(binary.substring(0, prefix)) || target.lastIndexOf('.') != binary.lastIndexOf('.')) {
            throw new IllegalArgumentException("Package moves are not supported: " + binary + " -> " + target);
        }
        return target.substring(prefix);
    }

    private void replace(Tree node, Name token, String replacement) {
        if (replacement == null || token.contentEquals(replacement)) {
            return;
        }
        int end = (int) trees.getSourcePositions().getEndPosition(unit, node);
        int start = end - token.length();
        if (start < 0 || !source.regionMatches(start, token.toString(), 0, token.length())) {
            throw new IllegalArgumentException("Cannot isolate identifier " + token + " in " + unit.getSourceFile());
        }
        edits.put(start, new Edit(end, replacement));
    }

    @Override
    public Void visitAnnotation(AnnotationTree node, Void unused) {
        mixinTargets.visit(getCurrentPath(), node, this::replaceLiteral);
        return super.visitAnnotation(node, unused);
    }

    private void replaceLiteral(LiteralTree literal, String text) {
        SourcePositions positions = trees.getSourcePositions();
        int start = (int) positions.getStartPosition(unit, literal);
        int end = (int) positions.getEndPosition(unit, literal);
        if (start >= 0 && end > start && source.substring(start, end).equals("\"" + literal.getValue() + "\"")) {
            edits.put(start + 1, new Edit(end - 1, text));
        }
    }

    @Override
    public Void visitImport(ImportTree node, Void unused) {
        if (node.isStatic() && node.getQualifiedIdentifier() instanceof MemberSelectTree select
                && !select.getIdentifier().contentEquals("*")) {
            TreePath path = new TreePath(getCurrentPath(), select);
            Element symbol = trees.getElement(new TreePath(path, select.getExpression()));
            if (symbol instanceof TypeElement owner) {
                replaceStaticImport(owner, select);
            }
        }
        return super.visitImport(node, unused);
    }

    private void replaceStaticImport(TypeElement owner, MemberSelectTree select) {
        Set<String> replacements = new HashSet<>();
        for (Element element : javac.getElements().getAllMembers(owner)) {
            if (!element.getModifiers().contains(Modifier.STATIC)
                    || !element.getSimpleName().contentEquals(select.getIdentifier())) {
                continue;
            }
            String mapped = member(element);
            if (mapped != null) {
                replacements.add(mapped);
            }
        }
        if (replacements.size() > 1) {
            throw new IllegalArgumentException("Ambiguous renamed static import; qualify uses explicitly: " + select);
        }
        if (!replacements.isEmpty()) {
            replace(select, select.getIdentifier(), replacements.iterator().next());
        }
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
