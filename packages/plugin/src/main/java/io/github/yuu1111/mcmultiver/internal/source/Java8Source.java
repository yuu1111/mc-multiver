package io.github.yuu1111.mcmultiver.internal.source;

import com.sun.source.tree.*;
import com.sun.source.util.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.tools.*;

final class Java8Source extends TreePathScanner<Void, Void> {
    private final CompilationUnitTree unit;
    private final Trees trees;
    private final SourcePositions positions;
    private final String source;
    private final NavigableMap<Integer, Change> changes = new TreeMap<>();
    private final Map<Element, String> bindings = new HashMap<>();
    private final Map<Integer, String> declarations = new TreeMap<>(Comparator.reverseOrder());
    private final Map<Integer, Set<Integer>> maps = new TreeMap<>();
    private int serial;

    private record Change(int end, String value) {}

    private Java8Source(Trees trees, CompilationUnitTree unit) throws IOException {
        this.unit = unit;
        this.trees = trees;
        positions = trees.getSourcePositions();
        source = unit.getSourceFile().getCharContent(true).toString();
    }

    static Map<Path, String> lower(Collection<File> inputs, Collection<File> classpath, Map<String, String> names,
                                    boolean mcpOnly) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            files.setLocation(StandardLocation.CLASS_PATH, classpath);
            Iterable<? extends JavaFileObject> sources = files.getJavaFileObjectsFromFiles(inputs);
            if (!names.isEmpty()) {
                sources = ForgeImports.remap(compiler, sources, names, mcpOnly);
            }
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("-proc:none", "-implicit:none"), null, sources);
            Iterable<? extends CompilationUnitTree> units = task.parse();
            for (Diagnostic<?> diagnostic : diagnostics.getDiagnostics()) {
                if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                    throw new IOException(diagnostic.toString());
                }
            }
            task.analyze();
            Map<Path, String> output = new LinkedHashMap<>();
            for (CompilationUnitTree unit : units) {
                Java8Source pass = new Java8Source(Trees.instance(task), unit);
                pass.scan(unit, null);
                if (!pass.declarations.isEmpty()) {
                    throw new IOException("Unbound pattern declarations in " + unit.getSourceFile());
                }
                pass.maps.forEach((index, sizes) -> pass.prepend(index, factories(sizes)));
                output.put(Path.of(unit.getSourceFile().toUri()), pass.text(0, pass.source.length()));
            }
            return output;
        }
    }

    static Path relativePath(Path path, String text) {
        java.util.regex.Matcher pkg = java.util.regex.Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(text);
        return pkg.find() ? Path.of(pkg.group(1).replace('.', '/')).resolve(path.getFileName()) : path.getFileName();
    }

    private int start(Tree tree) {
        return (int) positions.getStartPosition(unit, tree);
    }

    private int end(Tree tree) {
        return (int) positions.getEndPosition(unit, tree);
    }

    private String text(Tree tree) {
        return text(start(tree), end(tree));
    }

    private String text(int lo, int hi) {
        StringBuilder result = new StringBuilder(source.substring(lo, hi));
        changes.subMap(lo, true, hi, false).descendingMap().forEach((at, change) ->
                result.replace(at - lo, change.end() - lo, change.value()));
        return result.toString();
    }

    private void replace(Tree tree, String value) {
        changes.subMap(start(tree), true, end(tree), false).clear();
        changes.put(start(tree), new Change(end(tree), value));
    }

    private void prepend(int at, String prefix) {
        Change change = changes.getOrDefault(at, new Change(at, ""));
        changes.put(at, new Change(change.end(), prefix + change.value()));
    }

    @Override
    public Void visitBlock(BlockTree node, Void unused) {
        super.visitBlock(node, unused);
        for (StatementTree statement : node.getStatements()) {
            String declaration = declarations.remove(start(statement));
            if (declaration != null) {
                prepend(start(statement), declaration);
            }
        }
        return null;
    }

    @Override
    public Void visitInstanceOf(InstanceOfTree node, Void unused) {
        super.visitInstanceOf(node, unused);
        if (node.getPattern() instanceof BindingPatternTree binding) {
            VariableTree variable = binding.getVariable();
            String type = text(variable.getType());
            String name = "$binding" + serial++;
            String temp = name + "Value";
            TreePath path = new TreePath(getCurrentPath(), binding);
            Element symbol = trees.getElement(new TreePath(path, variable));
            bindings.put(Objects.requireNonNull(symbol), name);
            TreePath statement = getCurrentPath();
            while (!(statement.getParentPath().getLeaf() instanceof BlockTree)) {
                statement = statement.getParentPath();
            }
            declarations.merge(start(statement.getLeaf()),
                    "Object " + temp + "; " + type + " " + name + "; ", String::concat);
            replace(node, "((" + temp + " = " + text(node.getExpression()) + ") instanceof " + type
                    + " && (" + name + " = (" + type + ") " + temp + ") != null)");
        }
        return null;
    }

    @Override
    public Void visitIdentifier(IdentifierTree node, Void unused) {
        if (!bindings.isEmpty() && end(node) >= 0) {
            String name = bindings.get(trees.getElement(getCurrentPath()));
            if (name != null) {
                replace(node, name);
            }
        }
        return null;
    }

    @Override
    public Void visitMemberSelect(MemberSelectTree node, Void unused) {
        String logger = switch (node.toString()) {
            case "System.Logger" -> "java.util.logging.Logger";
            case "System.getLogger" -> "java.util.logging.Logger.getLogger";
            case "System.Logger.Level.INFO" -> "java.util.logging.Level.INFO";
            case "System.Logger.Level.WARNING" -> "java.util.logging.Level.WARNING";
            case "System.Logger.Level.ERROR" -> "java.util.logging.Level.SEVERE";
            case "System.Logger.Level.DEBUG" -> "java.util.logging.Level.FINE";
            default -> null;
        };
        if (logger != null) {
            replace(node, logger);
            return null;
        }
        return super.visitMemberSelect(node, unused);
    }

    @Override
    public Void visitTry(TryTree node, Void unused) {
        super.visitTry(node, unused);
        for (Tree resource : node.getResources()) {
            if (resource instanceof ExpressionTree) {
                String type = trees.getTypeMirror(new TreePath(getCurrentPath(), resource)).toString();
                replace(resource, type + " $resource" + serial++ + " = " + text(resource));
            }
        }
        return null;
    }

    @Override
    public Void visitSwitch(SwitchTree node, Void unused) {
        super.visitSwitch(node, unused);
        if (node.getCases().stream().anyMatch(c -> c.getCaseKind() == CaseTree.CaseKind.RULE)) {
            replace(node, dispatch(node.getExpression(), node.getCases(), ""));
        }
        return null;
    }

    @Override
    public Void visitSwitchExpression(SwitchExpressionTree node, Void unused) {
        super.visitSwitchExpression(node, unused);
        Tree parent = getCurrentPath().getParentPath().getLeaf();
        if (parent instanceof ReturnTree) {
            replace(parent, dispatch(node.getExpression(), node.getCases(), "return "));
        } else if (parent instanceof VariableTree v) {
            replace(parent, text(start(v), end(v.getType())) + " " + v.getName() + "; "
                    + dispatch(node.getExpression(), node.getCases(), v.getName() + " = "));
        } else if (parent instanceof CompoundAssignmentTree assign && assign.getVariable() instanceof IdentifierTree) {
            replace(getCurrentPath().getParentPath().getParentPath().getLeaf(),
                    dispatch(node.getExpression(), node.getCases(), text(start(assign), start(node))));
        } else {
            throw new IllegalArgumentException("Unsupported switch context in " + unit.getSourceFile());
        }
        return null;
    }

    private String dispatch(ExpressionTree selector, List<? extends CaseTree> cases, String action) {
        StringBuilder result = new StringBuilder("switch " + text(selector) + " {");
        boolean hasDefault = false;
        for (CaseTree c : cases) {
            if (c.getExpressions().isEmpty()) {
                hasDefault = true;
                result.append("default:");
            }
            for (ExpressionTree label : c.getExpressions()) {
                result.append("case ").append(text(label)).append(":");
            }
            Tree body = Objects.requireNonNull(c.getBody(), "Only switch rules are supported");
            result.append("{ ");
            if (body instanceof ExpressionTree) {
                result.append(action).append(text(body)).append(";");
                if (!action.equals("return ")) {
                    result.append("break;");
                }
            } else if (body instanceof BlockTree block) {
                new TreeScanner<Void, Void>() {
                    @Override
                    public Void visitYield(YieldTree yield, Void unused) {
                        String tail = action.equals("return ") ? ";" : "; break;";
                        replace(yield, "{ " + action + text(yield.getValue()) + tail + " }");
                        return null;
                    }
                }.scan(block, null);
                result.append(text(block));
                if (action.isEmpty() && (block.getStatements().isEmpty()
                        || !terminal(block.getStatements().getLast()))) {
                    result.append("break;");
                }
            } else {
                result.append(text(body));
                if (!terminal(body)) {
                    result.append("break;");
                }
            }
            result.append(" }\n");
        }
        if (!hasDefault && !action.isEmpty()) {
            result.append("default: throw new IncompatibleClassChangeError();");
        }
        return result.append("}").toString();
    }

    private static boolean terminal(Tree last) {
        return last instanceof ReturnTree || last instanceof ThrowTree || last instanceof BreakTree;
    }

    @Override
    public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
        super.visitMethodInvocation(call, unused);
        if (call.toString().equals("ProcessHandle.current().pid()")) {
            replace(call, "Long.parseLong(java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split(\"@\", 2)[0])");
            return null;
        }
        if (!(call.getMethodSelect() instanceof MemberSelectTree method) || end(call) < 0) {
            return null;
        }
        Element symbol = trees.getElement(getCurrentPath());
        if (symbol == null || !(symbol.getEnclosingElement() instanceof TypeElement owner)) {
            return null;
        }
        String receiver = text(method.getExpression());
        List<String> args = call.getArguments().stream().map(this::text).toList();
        String values = String.join(", ", args);
        String name = owner.getQualifiedName() + "." + method.getIdentifier();
        String replacement = switch (name) {
            case "java.nio.ByteBuffer.flip" -> "((java.nio.ByteBuffer) " + text(call) + ")";
            case "java.util.Map.of" -> mapFactory(values, args.size() / 2);
            case "java.util.Map.copyOf" -> "java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(" + values + "))";
            case "java.util.List.of" -> "java.util.Collections.unmodifiableList(java.util.Arrays.asList(" + values + "))";
            case "java.util.List.copyOf" -> "java.util.Collections.unmodifiableList(new java.util.ArrayList<>(" + values + "))";
            case "java.util.Set.of" -> "java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(java.util.Arrays.asList(" + values + ")))";
            case "java.util.stream.Stream.toList" -> "java.util.Collections.unmodifiableList(" + receiver
                    + ".collect(java.util.stream.Collectors.toList()))";
            case "java.lang.String.isBlank" -> receiver + ".codePoints().allMatch(Character::isWhitespace)";
            case "java.lang.String.lines" -> "new java.io.BufferedReader(new java.io.StringReader(" + receiver + ")).lines()";
            case "java.nio.file.Path.of" -> "java.nio.file.Paths.get(" + values + ")";
            case "java.nio.file.Files.readString" -> "new String(java.nio.file.Files.readAllBytes(" + args.getFirst()
                    + "), " + (args.size() == 1 ? "java.nio.charset.StandardCharsets.UTF_8" : args.get(1)) + ")";
            case "java.nio.file.Files.writeString" -> {
                boolean charset = ((javax.lang.model.element.ExecutableElement) symbol).getParameters().get(2)
                        .asType().toString().equals("java.nio.charset.Charset");
                String encoding = charset ? args.get(2) : "java.nio.charset.StandardCharsets.UTF_8";
                StringJoiner write = new StringJoiner(", ", "java.nio.file.Files.write(", ")");
                write.add(args.getFirst()).add("(" + args.get(1) + ").toString().getBytes(" + encoding + ")");
                args.stream().skip(charset ? 3 : 2).forEach(write::add);
                yield write.toString();
            }
            case "java.util.Collection.toArray" -> args.size() == 1 && args.getFirst().endsWith("[]::new")
                    ? receiver + ".toArray(new " + args.getFirst().replace("[]::new", "[0]") + ")" : null;
            default -> null;
        };
        if (replacement != null) {
            replace(call, replacement);
        }
        return null;
    }

    private String mapFactory(String arguments, int size) {
        TreePath path = getCurrentPath();
        while (!(path.getParentPath().getLeaf() instanceof CompilationUnitTree)) {
            path = path.getParentPath();
        }
        maps.computeIfAbsent(end(path.getLeaf()) - 1, ignored -> new TreeSet<>()).add(size);
        return "$immutableMap(" + arguments + ")";
    }

    private static String factories(Set<Integer> sizes) {
        StringBuilder methods = new StringBuilder();
        for (int size : sizes) {
            StringJoiner params = new StringJoiner(", ");
            StringBuilder body = new StringBuilder();
            for (int i = 0; i < size; i++) {
                params.add("K k" + i).add("V v" + i);
                body.append("if (result.put(java.util.Objects.requireNonNull(k").append(i)
                        .append("), java.util.Objects.requireNonNull(v").append(i)
                        .append(")) != null) throw new IllegalArgumentException();");
            }
            methods.append("static <K,V> java.util.Map<K,V> $immutableMap(").append(params)
                    .append(") { java.util.Map<K,V> result = new java.util.LinkedHashMap<>();")
                    .append(body).append("return java.util.Collections.unmodifiableMap(result); }");
        }
        return methods.toString();
    }
}
