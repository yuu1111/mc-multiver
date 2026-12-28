package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.lang.model.element.*;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.util.ElementFilter;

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

    void visit(TreePath path, AnnotationTree annotation, BiConsumer<LiteralTree, String> edit) {
        Element symbol = trees.getElement(new TreePath(path, annotation.getAnnotationType()));
        if (!(symbol instanceof TypeElement type) || type.asType().getKind() != TypeKind.DECLARED) {
            return;
        }
        String attribute = targetAttribute(type.getQualifiedName().toString());
        if (attribute == null) {
            return;
        }

        Set<String> owners = owners(path);
        for (ExpressionTree argument : annotation.getArguments()) {
            if (!(argument instanceof AssignmentTree assignment)
                    || !assignment.getVariable().toString().equals(attribute)) {
                continue;
            }
            ExpressionTree value = assignment.getExpression();
            List<? extends ExpressionTree> items = value instanceof NewArrayTree array
                    ? array.getInitializers() : List.of(value);
            for (ExpressionTree item : items) {
                if (!(item instanceof LiteralTree literal) || !(literal.getValue() instanceof String text)) {
                    continue;
                }
                String mapped = mapLiteral(attribute, text, owners);
                if (!mapped.equals(text)) {
                    edit.accept(literal, mapped);
                }
            }
        }
    }

    private static String targetAttribute(String annotation) {
        if (annotation.equals(MIXIN)) {
            return "targets";
        }
        if (annotation.equals(INJECTION + "At")) {
            return "target";
        }
        if (annotation.startsWith(INJECTION) && INJECTORS.contains(annotation.substring(INJECTION.length()))) {
            return "method";
        }
        return null;
    }

    private String mapLiteral(String attribute, String text, Set<String> owners) {
        if (attribute.equals("targets")) {
            return text.contains(".") ? names.type(text).replace('/', '.') : names.type(text);
        }
        boolean at = attribute.equals("target");
        if (at && text.startsWith("L") && text.endsWith(";") && text.indexOf(';') == text.length() - 1) {
            return names.descriptor(text);
        }
        return selector(text, owners, at);
    }

    private Set<String> owners(TreePath path) {
        while (path != null && !(path.getLeaf() instanceof ClassTree)) {
            path = path.getParentPath();
        }
        if (path == null || !(trees.getElement(path) instanceof TypeElement enclosing)) {
            return Set.of();
        }
        Set<String> owners = new LinkedHashSet<>();
        for (AnnotationMirror annotation : enclosing.getAnnotationMirrors()) {
            if (annotation.getAnnotationType().toString().equals(MIXIN)) {
                annotation.getElementValues().forEach((key, value) ->
                        collectOwners(key.getSimpleName(), value, owners));
            }
        }
        return owners;
    }

    private void collectOwners(Name attribute, AnnotationValue value, Set<String> owners) {
        if (!(value.getValue() instanceof List<?> array)) {
            return;
        }
        for (Object item : array) {
            Object target = ((AnnotationValue) item).getValue();
            if (target instanceof DeclaredType declared && declared.asElement() instanceof TypeElement type) {
                owners.add(task.getElements().getBinaryName(type).toString().replace('.', '/'));
            } else if (attribute.contentEquals("targets") && target instanceof String name) {
                owners.add(name.replace('.', '/'));
            }
        }
    }

    private String selector(String text, Set<String> mixinOwners, boolean requireOwner) {
        Matcher matcher = SELECTOR.matcher(text);
        if (!matcher.matches()) {
            return text;
        }
        String explicitOwner = matcher.group(1);
        if (explicitOwner == null && (requireOwner || mixinOwners.isEmpty())) {
            return text;
        }
        Set<String> owners = explicitOwner == null ? mixinOwners : Set.of(explicitOwner);
        String member = matcher.group(2);
        String suffix = matcher.group(3);
        boolean field = suffix != null && suffix.startsWith(":");
        String descriptor = field ? suffix.substring(1) : suffix;

        Set<String> targets = new HashSet<>();
        for (String owner : owners) {
            String mapped = descriptor == null ? bareMethod(owner, member) : names.member(owner, member, descriptor);
            targets.add(mapped);
        }
        if (targets.size() != 1) {
            throw new IllegalArgumentException("Conflicting Mixin targets: " + text);
        }

        String prefix = explicitOwner == null ? "" : "L" + names.type(explicitOwner) + ";";
        String result = prefix + targets.iterator().next();
        if (descriptor == null) {
            return result;
        }
        return result + (field ? ":" : "") + names.descriptor(descriptor);
    }

    private String bareMethod(String owner, String method) {
        String className = owner.replace('/', '.').replace('$', '.');
        TypeElement type = task.getElements().getTypeElement(className);
        if (type == null) {
            return method;
        }
        Set<String> targets = new HashSet<>();
        for (ExecutableElement candidate : ElementFilter.methodsIn(type.getEnclosedElements())) {
            if (candidate.getSimpleName().contentEquals(method)) {
                targets.add(names.member(owner, method, signature.apply(candidate)));
            }
        }
        if (targets.size() > 1) {
            throw new IllegalArgumentException("Specify Mixin descriptor: " + owner + "." + method);
        }
        return targets.isEmpty() ? method : targets.iterator().next();
    }
}
