package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.util.ElementFilter;

final class MixinTargets {
    private static final String MIXIN = "org.spongepowered.asm.mixin.Mixin";
    private static final String INJECTION = "org.spongepowered.asm.mixin.injection.";
    private static final Set<String> INJECTORS = Set.of("Inject", "Redirect", "ModifyArg",
            "ModifyArgs", "ModifyVariable", "ModifyConstant");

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
        String qualified = type.getQualifiedName().toString();
        if (qualified.equals("org.spongepowered.asm.mixin.gen.Accessor")
                || qualified.equals("org.spongepowered.asm.mixin.gen.Invoker")) {
            for (ExpressionTree argument : annotation.getArguments()) {
                if (argument instanceof AssignmentTree pair && pair.getVariable().toString().equals("value")
                        && pair.getExpression() instanceof LiteralTree literal && literal.getValue() instanceof String name) {
                    Set<String> owners = mixinOwners(path);
                    String target = qualified.endsWith(".Accessor") ? fieldName(owners, name)
                            : resolveMember(new Selector(null, name, signature.apply((ExecutableElement)
                                    trees.getElement(path.getParentPath().getParentPath())), false), owners, name);
                    if (!name.equals(target)) {
                        edit.accept(literal, target);
                    }
                }
            }
            return;
        }
        String attribute = targetAttribute(qualified);
        if (attribute == null) {
            return;
        }

        Set<String> owners = attribute.equals("method") ? mixinOwners(path) : Set.of();
        for (ExpressionTree argument : annotation.getArguments()) {
            if (argument instanceof AssignmentTree assignment
                    && assignment.getVariable().toString().equals(attribute)) {
                rewriteValues(assignment.getExpression(), attribute, owners, edit);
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

    private void rewriteValues(ExpressionTree value, String attribute, Set<String> owners,
                               BiConsumer<LiteralTree, String> edit) {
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

    private String mapLiteral(String attribute, String text, Set<String> owners) {
        if (attribute.equals("targets")) {
            return text.contains(".") ? names.type(text).replace('/', '.') : names.type(text);
        }
        if (attribute.equals("target") && isClassDescriptor(text)) {
            return names.descriptor(text);
        }

        Selector selector = Selector.parse(text);
        if (selector == null) {
            return text;
        }
        Set<String> candidates = selector.owner() == null ? owners : Set.of(selector.owner());
        if (candidates.isEmpty()) {
            return text;
        }
        String member = resolveMember(selector, candidates, text);
        return selector.render(names, member);
    }

    private static boolean isClassDescriptor(String text) {
        return text.startsWith("L") && text.endsWith(";") && text.indexOf(';') == text.length() - 1;
    }

    private Set<String> mixinOwners(TreePath path) {
        while (path != null && !(path.getLeaf() instanceof ClassTree)) {
            path = path.getParentPath();
        }
        if (path == null || !(trees.getElement(path) instanceof TypeElement enclosing)) {
            return Set.of();
        }
        return ownersOf(enclosing);
    }

    private Set<String> ownersOf(TypeElement enclosing) {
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

    String shadow(Element field) {
        if (field == null || !field.getKind().isField() || field.getAnnotationMirrors().stream()
                .noneMatch(a -> a.getAnnotationType().toString().equals("org.spongepowered.asm.mixin.Shadow"))) {
            return null;
        }
        return fieldName(ownersOf((TypeElement) field.getEnclosingElement()), field.getSimpleName().toString());
    }

    private String fieldName(Set<String> owners, String field) {
        Set<String> targets = new HashSet<>();
        for (String owner : owners) {
            targets.add(names.member(owner, field, null));
        }
        if (targets.size() > 1) {
            throw new IllegalArgumentException("Conflicting Mixin field: " + field);
        }
        return targets.isEmpty() ? field : targets.iterator().next();
    }

    private String inheritedMethod(String owner, String name, String descriptor) {
        String mapped = names.member(owner, name, descriptor);
        if (!mapped.equals(name) || !descriptor.startsWith("(")) {
            return mapped;
        }
        TypeElement type = task.getElements().getTypeElement(owner.replace('/', '.').replace('$', '.'));
        if (type != null) {
            for (ExecutableElement method : ElementFilter.methodsIn(task.getElements().getAllMembers(type))) {
                if (method.getSimpleName().contentEquals(name) && signature.apply(method).equals(descriptor)) {
                    TypeElement declaring = (TypeElement) method.getEnclosingElement();
                    return names.member(task.getElements().getBinaryName(declaring).toString(), name, descriptor);
                }
            }
        }
        return name;
    }

    private String resolveMember(Selector selector, Set<String> owners, String text) {
        Set<String> targets = new HashSet<>();
        for (String owner : owners) {
            String mapped = selector.descriptor() == null
                    ? bareMethod(owner, selector.member())
                    : inheritedMethod(owner, selector.member(), selector.descriptor());
            targets.add(mapped);
        }
        if (targets.size() != 1) {
            throw new IllegalArgumentException("Conflicting Mixin targets: " + text);
        }
        return targets.iterator().next();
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

    private record Selector(String owner, String member, String descriptor, boolean field) {
        private static final Pattern PATTERN = Pattern.compile(
                "(?:L(?<owner>[a-zA-Z0-9_$/]+);)?"
                + "(?<member>[a-zA-Z_$][a-zA-Z0-9_$]*|<init>)"
                + "(?<suffix>[(][^)]*[)].+|:.+)?");

        static Selector parse(String text) {
            Matcher matcher = PATTERN.matcher(text);
            if (!matcher.matches()) {
                return null;
            }
            String suffix = matcher.group("suffix");
            boolean field = suffix != null && suffix.startsWith(":");
            String descriptor = field ? suffix.substring(1) : suffix;
            return new Selector(matcher.group("owner"), matcher.group("member"), descriptor, field);
        }

        String render(RenameMap names, String mappedMember) {
            String prefix = owner == null ? "" : "L" + names.type(owner) + ";";
            if (descriptor == null) {
                return prefix + mappedMember;
            }
            return prefix + mappedMember + (field ? ":" : "") + names.descriptor(descriptor);
        }
    }
}
