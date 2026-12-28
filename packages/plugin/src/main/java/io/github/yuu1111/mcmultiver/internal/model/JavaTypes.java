package io.github.yuu1111.mcmultiver.internal.model;

import javax.lang.model.SourceVersion;

import org.gradle.api.GradleException;

public final class JavaTypes {
    private JavaTypes() {}

    public static String qualifiedName(String name) {
        if (!SourceVersion.isName(name) || !name.contains(".")) {
            throw new GradleException("Expected a qualified Java type: " + name);
        }
        return name;
    }
}
