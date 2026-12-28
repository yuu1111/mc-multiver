package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.*;
import com.sun.source.util.*;

import java.util.*;
import java.util.function.*;
import java.util.regex.Pattern;
import javax.lang.model.element.*;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;

final class MixinTargets {
    private static final String MIXIN = "org.spongepowered.asm.mixin.Mixin";
    private static final String INJECTION = "org.spongepowered.asm.mixin.injection.";
    private static final Set<String> INJECTORS = Set.of("Inject", "Redirect", "ModifyArg",
            "ModifyArgs", "ModifyVariable", "ModifyConstant");
    private static final Pattern SELECTOR = Pattern.compile(
            "(?:L([a-zA-Z0-9_$/]+);)?([a-zA-Z_$][a-zA-Z0-9_$]*|<init>)([(][^)]*[)].+|:.+)?");
    private final Trees trees;
    private final JavacTask task;
    private final RenameMap names;
    private final Function<ExecutableElement, String> signature;

    MixinTargets(JavacTask task, RenameMap names, Function<ExecutableElement, String> signature) {
        this.trees = Trees.instance(task);
        this.task = task;
        this.names = names;
        this.signature = signature;
    }

    private String internal(TypeElement type) {
        return task.getElements().getBinaryName(type).toString().replace('.', '/');
    }

    private Set<String> owners(TreePath path) {
        while (path != null && !(path.getLeaf() instanceof ClassTree)) path = path.getParentPath();
        if (path == null || !(trees.getElement(path) instanceof TypeElement enclosing)) return Set.of();
        var owners = new LinkedHashSet<String>();
        for (var annotation : enclosing.getAnnotationMirrors()) {
            if (!annotation.getAnnotationType().toString().equals(MIXIN)) continue;
            annotation.getElementValues().forEach((key, value) -> {
                if (!(value.getValue() instanceof List<?> array)) return;
                for (var item : array) {
                    var target = ((AnnotationValue) item).getValue();
                    if (target instanceof DeclaredType t && t.asElement() instanceof TypeElement type)
                        owners.add(internal(type));
                    if (key.getSimpleName().contentEquals("targets") && target instanceof String s)
                        owners.add(s.replace('.', '/'));
                }
            });
        }
        return owners;
    }

    private String bareMethod(String owner, String method) {
        var type = task.getElements().getTypeElement(owner.replace('/', '.').replace('$', '.'));
        if (type == null) return method;
        var targets = new HashSet<String>();
        for (var e : type.getEnclosedElements()) {
            if (e.getKind() == ElementKind.METHOD && e.getSimpleName().contentEquals(method))
                targets.add(names.member(owner, method, signature.apply((ExecutableElement) e)));
        }
        if (targets.size() > 1) throw new IllegalArgumentException("Specify Mixin descriptor: " + owner + "." + method);
        return targets.isEmpty() ? method : targets.iterator().next();
    }

    private String selector(String text, Set<String> owners, boolean at) {
        var m = SELECTOR.matcher(text);
        if (!m.matches() || (at && m.group(1) == null)) return text;
        String explicit = m.group(1), method = m.group(2), suffix = m.group(3);
        if (explicit != null) owners = Set.of(explicit);
        if (owners.isEmpty()) return text;
        var targets = new HashSet<String>();
        boolean field = suffix != null && suffix.startsWith(":");
        String desc = field ? suffix.substring(1) : suffix;
        for (String owner : owners)
            targets.add(desc == null ? bareMethod(owner, method)
                    : names.member(owner, method, desc));
        if (targets.size() != 1) throw new IllegalArgumentException("Conflicting Mixin targets: " + text);
        return (explicit == null ? "" : "L" + names.type(explicit) + ";") + targets.iterator().next()
                + (desc == null ? "" : (field ? ":" : "") + names.descriptor(desc));
    }

    void visit(TreePath path, AnnotationTree annotation, BiConsumer<LiteralTree, String> edit) {
        var symbol = trees.getElement(new TreePath(path, annotation.getAnnotationType()));
        if (!(symbol instanceof TypeElement type) || type.asType().getKind() != TypeKind.DECLARED) return;
        String fqcn = type.getQualifiedName().toString();
        boolean mixin = fqcn.equals(MIXIN), at = fqcn.equals(INJECTION + "At");
        if (!mixin && !at && !(fqcn.startsWith(INJECTION) && INJECTORS.contains(fqcn.substring(INJECTION.length()))))
            return;
        var owners = owners(path);
        String attribute = mixin ? "targets" : at ? "target" : "method";
        for (var argument : annotation.getArguments()) {
            if (!(argument instanceof AssignmentTree arg) || !arg.getVariable().toString().equals(attribute)) continue;
            var value = arg.getExpression();
            var items = value instanceof NewArrayTree a ? a.getInitializers() : List.of(value);
            for (var item : items) {
                if (!(item instanceof LiteralTree literal) || !(literal.getValue() instanceof String text)) continue;
                String result;
                if (mixin) result = text.contains(".") ? names.type(text).replace('/', '.') : names.type(text);
                else if (at && text.startsWith("L") && text.endsWith(";") && text.indexOf(';') == text.length() - 1)
                    result = names.descriptor(text);
                else result = selector(text, owners, at);
                if (!result.equals(text)) edit.accept(literal, result);
            }
        }
    }
}
