package io.github.yuu1111.mcmultiver.internal.mapping;

import com.sun.source.tree.MemberSelectTree;
import com.sun.source.util.JavacTask;

import java.util.HashSet;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

final class SymbolNames {
    private final JavacTask javac;
    private final RenameMap names;

    SymbolNames(JavacTask javac, RenameMap names) {
        this.javac = javac;
        this.names = names;
    }

    String replacement(Element symbol) {
        if (symbol instanceof ExecutableElement method && names.snapshot()) {
            String inherited = overridden(method);
            if (inherited != null) {
                return inherited;
            }
        }
        return symbol instanceof TypeElement type ? typeName(type) : member(symbol);
    }

    String overridden(ExecutableElement method) {
        if (method.getKind() != ElementKind.METHOD || method.getAnnotation(Override.class) == null
                || !(method.getEnclosingElement() instanceof TypeElement owner)) {
            return null;
        }
        Set<String> targets = new HashSet<>();
        for (TypeMirror parent : javac.getTypes().directSupertypes(owner.asType())) {
            if (!(javac.getTypes().asElement(parent) instanceof TypeElement type)) {
                continue;
            }
            for (Element candidate : javac.getElements().getAllMembers(type)) {
                if (candidate instanceof ExecutableElement base && base.getSimpleName().equals(method.getSimpleName())
                        && javac.getElements().overrides(method, base, owner)) {
                    targets.add(member(base));
                }
            }
        }
        if (targets.size() > 1) {
            throw new IllegalArgumentException("Incompatible mapped overrides: " + method);
        }
        return targets.isEmpty() ? null : targets.iterator().next();
    }

    String staticImport(TypeElement owner, MemberSelectTree select) {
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
        return replacements.isEmpty() ? null : replacements.iterator().next();
    }

    private String typeName(TypeElement type) {
        if (type.asType().getKind() != TypeKind.DECLARED) {
            return null;
        }
        String binary = binaryName(type);
        String target = names.type(binary.replace('.', '/')).replace('/', '.');
        if (target.equals(binary)) {
            return null;
        }
        int prefix = Math.max(binary.lastIndexOf('.'), binary.lastIndexOf('$')) + 1;
        if (!target.startsWith(binary.substring(0, prefix)) || target.lastIndexOf('.') != binary.lastIndexOf('.')) {
            if (type.getNestingKind().isNested()) {
                throw new IllegalArgumentException("Cannot move a nested type: " + binary + " -> " + target);
            }
            return target;
        }
        return target.substring(prefix);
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

    private String binaryName(TypeElement type) {
        return javac.getElements().getBinaryName(type).toString();
    }

    private String internal(TypeElement owner) {
        return binaryName(owner).replace('.', '/');
    }

    String signature(ExecutableElement method) {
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
}
