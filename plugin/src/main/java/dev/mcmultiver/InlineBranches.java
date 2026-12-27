package dev.mcmultiver;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import javax.lang.model.element.TypeElement;
import javax.tools.*;

final class InlineBranches extends TreeScanner<Void, Void> {
    static final String MARKER = "dev.mcmultiver.Versions";
    private final CompilationUnitTree unit;
    private final SourcePositions positions;
    private final Renames.Version version;
    private final StringBuilder text;
    private final Set<IdentifierTree> receivers = new LinkedHashSet<>();

    private InlineBranches(JavacTask task, CompilationUnitTree unit, Renames.Version version) throws IOException {
        this.unit = unit;
        this.version = version;
        positions = Trees.instance(task).getSourcePositions();
        text = new StringBuilder(unit.getSourceFile().getCharContent(true));
    }

    static Map<Path, String> select(Collection<File> files, String minecraft, Collection<File> classpath,
                                    Collection<File> latest, List<String> rows, Path headers) throws IOException {
        var version = Renames.Version.parse(minecraft);
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var result = new LinkedHashMap<Path, String>();
        var marked = new LinkedHashMap<JavaFileObject, InlineBranches>();
        try (var fm = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            var cp = new ArrayList<File>();
            cp.add(headers.toFile());
            cp.addAll(classpath);
            fm.setLocation(StandardLocation.CLASS_PATH, cp);
            var task = (JavacTask) compiler.getTask(null, fm, diagnostics, List.of("-proc:none", "-implicit:none"),
                    null, fm.getJavaFileObjectsFromFiles(files));
            var units = task.parse();
            checkErrors(diagnostics, null);
            for (var unit : units) {
                var branch = new InlineBranches(task, unit, version);
                for (var imp : unit.getImports()) {
                    if (!imp.isStatic() && imp.getQualifiedIdentifier().toString().equals(MARKER)) {
                        marked.put(unit.getSourceFile(), branch);
                        branch.erase(branch.start(imp), branch.end(imp));
                    }
                }
                if (marked.containsKey(unit.getSourceFile())) {
                    branch.scan(unit.getTypeDecls(), null);
                    if (branch.receivers.isEmpty()) throw branch.invalid(unit, "Missing Versions.since branch");
                }
                result.put(Path.of(unit.getSourceFile().toUri()), branch.text.toString());
            }
            if (marked.isEmpty()) return result;
            // The production pass must never resolve symbols against the merged IDE headers.
            IdeStubs.write(headers, latest, classpath, rows);
            task.analyze();
            checkErrors(diagnostics, marked.keySet());
            var trees = Trees.instance(task);
            for (var branch : marked.values()) {
                for (var receiver : branch.receivers) {
                    var symbol = trees.getElement(TreePath.getPath(branch.unit, receiver));
                    if (!(symbol instanceof TypeElement type) || !type.getQualifiedName().contentEquals(MARKER))
                        throw branch.invalid(receiver, "Shadowed Versions marker");
                }
            }
        }
        return result;
    }

    private static void checkErrors(DiagnosticCollector<JavaFileObject> diagnostics, Set<JavaFileObject> marked)
            throws IOException {
        for (var d : diagnostics.getDiagnostics()) {
            if (d.getKind() == Diagnostic.Kind.ERROR && (marked == null || d.getSource() == null || marked.contains(d.getSource())))
                throw new IOException(d + (marked == null ? "" :
                        "\nBoth branches must resolve with IDE headers. Use a compatibility API or overlay."));
        }
    }

    private int start(Tree tree) { return Math.toIntExact(positions.getStartPosition(unit, tree)); }
    private int end(Tree tree) { return Math.toIntExact(positions.getEndPosition(unit, tree)); }

    private IllegalArgumentException invalid(Tree tree, String message) {
        return new IllegalArgumentException(unit.getSourceFile().getName() + ":"
                + unit.getLineMap().getLineNumber(start(tree)) + ": " + message);
    }

    private void erase(int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c != '\n' && c != '\r') text.setCharAt(i, ' ');
        }
    }

    @Override public Void visitIf(IfTree node, Void unused) {
        var condition = ((ParenthesizedTree) node.getCondition()).getExpression();
        if (condition instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree method
                && method.getExpression() instanceof IdentifierTree id && id.getName().contentEquals("Versions")
                && method.getIdentifier().contentEquals("since")) {
            if (!call.getTypeArguments().isEmpty() || call.getArguments().size() != 1
                    || !(call.getArguments().getFirst() instanceof LiteralTree literal)
                    || !(literal.getValue() instanceof String value)
                    || !text.substring(start(literal), end(literal)).equals("\"" + value + "\"")
                    || !(node.getThenStatement() instanceof BlockTree) || !(node.getElseStatement() instanceof BlockTree))
                throw invalid(node, "Expected if (Versions.since(\"26.1\")) { ... } else { ... }");
            Renames.Version boundary;
            try {
                boundary = Renames.Version.parse(value);
            } catch (IllegalArgumentException ex) {
                throw invalid(literal, "Invalid release version: " + value);
            }
            receivers.add(id);
            super.visitIf(node, unused);
            var keep = version.compareTo(boundary) >= 0 ? node.getThenStatement() : node.getElseStatement();
            erase(start(node), start(keep));
            erase(end(keep), end(node));
            return null;
        }
        return super.visitIf(node, unused);
    }

    @Override public Void visitIdentifier(IdentifierTree id, Void unused) {
        if (id.getName().contentEquals("Versions") && !receivers.contains(id))
            throw invalid(id, "Versions is only supported in a direct if (Versions.since(...)) condition");
        return null;
    }
}
