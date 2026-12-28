package io.github.yuu1111.mcmultiver.internal.bytecode;

import io.github.yuu1111.mcmultiver.internal.mapping.RenameMap.Key;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

final class StubBytecode {
    static final String MARKER = "Lio/github/yuu1111/mcmultiver/IdeStub;";

    private StubBytecode() {}

    static boolean addsRequestedMember(ClassNode latest, ClassNode target, List<Key> requested) {
        for (Key key : requested) {
            if (declares(latest, key) && (target == null || !declares(target, key))) {
                return true;
            }
        }
        return false;
    }

    private static boolean declares(ClassNode node, Key key) {
        return switch (key.kind()) {
            case "type" -> true;
            case "field" -> node.fields.stream().anyMatch(field ->
                    field.name.equals(key.name()) && field.desc.equals(key.descriptor()));
            case "method" -> node.methods.stream().anyMatch(method ->
                    method.name.equals(key.name()) && method.desc.equals(key.descriptor()));
            default -> throw new IllegalArgumentException(key.kind());
        };
    }

    static byte[] generate(ClassNode stub, ClassNode target, int major) {
        if (target != null) {
            mergeTargetMembers(stub, target);
        }
        stub.version = major;
        stub.visitAnnotation(MARKER, false).visitEnd();
        stub.sourceFile = null;
        stub.sourceDebug = null;
        replaceMethodBodies(stub);

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        stub.accept(writer);
        return writer.toByteArray();
    }

    private static void mergeTargetMembers(ClassNode stub, ClassNode target) {
        Set<String> signatures = new HashSet<>();
        for (MethodNode method : stub.methods) {
            signatures.add(javaSignature(method));
        }
        for (MethodNode method : target.methods) {
            if (isSourceVisible(method.access) && signatures.add(javaSignature(method))) {
                stub.methods.add(method);
            }
        }

        Set<String> fieldNames = new HashSet<>();
        for (FieldNode field : stub.fields) {
            fieldNames.add(field.name);
        }
        for (FieldNode field : target.fields) {
            if (isSourceVisible(field.access) && fieldNames.add(field.name)) {
                stub.fields.add(field);
            }
        }
    }

    private static boolean isSourceVisible(int access) {
        return (access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0;
    }

    private static String javaSignature(MethodNode method) {
        return method.name + method.desc.substring(0, method.desc.indexOf(')') + 1);
    }

    private static void replaceMethodBodies(ClassNode stub) {
        stub.methods.removeIf(method -> method.name.equals("<clinit>"));
        for (MethodNode method : stub.methods) {
            if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                continue;
            }
            method.visitCode();
            method.visitInsn(Opcodes.ACONST_NULL);
            method.visitInsn(Opcodes.ATHROW);
            method.visitMaxs(0, 0);
            method.visitEnd();
        }
    }
}
