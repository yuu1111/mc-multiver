package io.github.yuu1111.mcmultiver.internal.model;

import javax.lang.model.SourceVersion;

import org.gradle.api.GradleException;

public final class JavaTypes {
    private JavaTypes() {}

    public static boolean isQualifiedName(String name) {
        return SourceVersion.isName(name) && name.contains(".");
    }

    public static String qualifiedName(String name) {
        if (!isQualifiedName(name)) {
            throw new GradleException("Expected a qualified Java type: " + name);
        }
        return name;
    }
}
