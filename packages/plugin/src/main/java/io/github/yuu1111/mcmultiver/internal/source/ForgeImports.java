package io.github.yuu1111.mcmultiver.internal.source;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.*;

final class ForgeImports extends TreeScanner<Void, Void> {
    private static final Pattern DESCRIPTOR = Pattern.compile("L([a-zA-Z0-9_/$]+);");
    private final boolean mcpOnly;
    private final Map<String, String> binaryNames;
    private final Map<String, String> names;
    private final Map<String, String> imports = new HashMap<>();
    private final SourcePositions positions;
    private final CompilationUnitTree unit;
    private final Map<Integer, Runnable> edits = new TreeMap<>(Comparator.reverseOrder());
    private final StringBuilder text;

    private ForgeImports(Map<String, String> names, Map<String, String> binaryNames, boolean mcpOnly,
                         SourcePositions positions, CompilationUnitTree unit) throws IOException {
        this.binaryNames = binaryNames;
        this.names = names;
        this.mcpOnly = mcpOnly;
        this.positions = positions;
        this.unit = unit;
        text = new StringBuilder(unit.getSourceFile().getCharContent(true));
    }

    static List<JavaFileObject> remap(JavaCompiler compiler, Iterable<? extends JavaFileObject> files,
                                      Map<String, String> mapping, boolean mcpOnly) throws IOException {
        List<JavaFileObject> result = new ArrayList<>();
        Map<String, String> names = new HashMap<>(mapping);
        mapping.forEach((key, value) -> names.put(key.replace('$', '.'), value.replace('$', '.')));
        JavacTask task = (JavacTask) compiler.getTask(null, null, null, List.of("-proc:none"), null, files);
        SourcePositions positions = Trees.instance(task).getSourcePositions();
        for (CompilationUnitTree unit : task.parse()) {
            ForgeImports pass = new ForgeImports(names, mapping, mcpOnly, positions, unit);
            pass.scan(unit, null);
            pass.edits.values().forEach(Runnable::run);
            result.add(new SimpleJavaFileObject(unit.getSourceFile().toUri(), JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return pass.text;
                }
            });
        }
        return result;
    }

    private void edit(Tree node, String replacement) {
        int start = (int) positions.getStartPosition(unit, node);
        int end = (int) positions.getEndPosition(unit, node);
        edits.put(start, () -> text.replace(start, end, replacement));
    }

    @Override
    public Void visitParameterizedType(ParameterizedTypeTree node, Void unused) {
        String type = node.getType().toString();
        String mapped = names.get(imports.getOrDefault(type, type));
        if (mcpOnly && ("net.minecraft.item.crafting.IRecipe".equals(mapped)
                || "net.minecraft.client.gui.inventory.GuiContainer".equals(mapped))) {
            int start = (int) positions.getEndPosition(unit, node.getType());
            int end = (int) positions.getEndPosition(unit, node);
            edits.put(start, () -> text.delete(start, end));
            return scan(node.getType(), unused);
        }
        return super.visitParameterizedType(node, unused);
    }

    @Override
    public Void visitImport(ImportTree node, Void unused) {
        String path = node.getQualifiedIdentifier().toString();
        if (!node.isStatic()) {
            imports.put(path.substring(path.lastIndexOf('.') + 1), path);
            if (names.containsKey(path)) {
                edit(node.getQualifiedIdentifier(), names.get(path));
            }
            return null;
        }
        return super.visitImport(node, unused);
    }

    @Override
    public Void visitMemberSelect(MemberSelectTree node, Void unused) {
        String path = node.toString();
        int dot = path.indexOf('.');
        String first = dot < 0 ? path : path.substring(0, dot);
        String target = names.get(imports.containsKey(first) ? imports.get(first) + path.substring(dot) : path);
        if (target != null) {
            edit(node, target);
            return null;
        }
        return super.visitMemberSelect(node, unused);
    }

    @Override
    public Void visitIdentifier(IdentifierTree node, Void unused) {
        String original = imports.get(node.getName().toString());
        if (original != null && names.containsKey(original)) {
            String target = names.get(original);
            edit(node, target.substring(target.lastIndexOf('.') + 1));
        }
        return null;
    }

    @Override
    public Void visitAnnotation(AnnotationTree annotation, Void unused) {
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitLiteral(LiteralTree literal, Void ignored) {
                if (literal.getValue() instanceof String value) {
                    String mapped = DESCRIPTOR.matcher(value).replaceAll(match -> {
                        String name = match.group(1).replace('/', '.');
                        return Matcher.quoteReplacement("L" + binaryNames.getOrDefault(name, name).replace('.', '/') + ";");
                    });
                    mapped = names.getOrDefault(mapped, mapped);
                    if (!mapped.equals(value)) {
                        edit(literal, "\"" + mapped + "\"");
                    }
                }
                return null;
            }
        }.scan(annotation.getArguments(), null);
        return super.visitAnnotation(annotation, unused);
    }
}
