package io.github.yuu1111.mcmultiver.internal.bytecode;

import io.github.yuu1111.mcmultiver.Renames;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class IdeStubsTest {
    @TempDir
    Path temp;

    private Path compile(String dir, String source, String... options) throws IOException {
        var output = Files.createDirectories(temp.resolve(dir));
        var file = Files.writeString(output.resolve("Api.java"), source);
        var arguments = new java.util.ArrayList<>(List.of(options));
        arguments.addAll(List.of("-d", output.toString(), file.toString()));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments.toArray(String[]::new)));
        return output;
    }

    @Test
    void inheritedGenericsAndBothVersionsOfMembersResolveTogether() throws IOException {
        var old = compile("old", "package api; public class Api<T> { public T oldName; public int f(int i){return i;} }");
        var latest = compile("latest", """
                package api;
                class Parent<T> { protected T inherited; }
                public class Api<T> extends Parent<T> {
                    public T newName;
                    public T f(String s) { return newName; }
                }
                """);
        var rules = new Renames();
        rules.since("26.1", b -> b.field("api.Api#oldName", "newName", "Ljava/lang/Object;"));
        var output = temp.resolve("headers");
        IdeStubs.write(output, List.of(latest.toFile()), List.of(old.toFile()), rules.rows("1.21.1", "26.4.1"), 65);
        compile("caller", """
                package use;
                class Use extends api.Api<String> {
                    String a = newName, b = oldName, c = inherited, d = f("x");
                    int n = f(1);
                }
                """, "-classpath", output.toString());
    }

    @Test
    void packageOnlyMoveExposesTheReferencePackageWithoutShadowingTheTarget() throws IOException {
        var old = compile("old", "package previous; public class Api {}");
        var latest = compile("latest", "package current; public class Api {}");
        var rules = new Renames();
        rules.since("26.1", b -> b.type("previous.Api", "current.Api"));
        var output = temp.resolve("headers");
        IdeStubs.write(output, List.of(latest.toFile()), List.of(old.toFile()), rules.rows("1.21.1", "26.4.1"), 65);
        compile("caller", "import current.Api; class Use { Api value; }", "-classpath", output.toString());
        assertFalse(Files.exists(output.resolve("previous/Api.class")));
    }

    @Test
    void wrongDescriptorOrAnExistingMemberDoesNotShadowTheRealClass() throws IOException {
        var old = compile("old", "package api; public class Api { public int x; }");
        var latest = compile("latest", "package api; public class Api { public int x; public int get(){return 0;} }");
        var rules = new Renames();
        rules.since("26.1", b -> {
            b.method("api.Api#old", "get", "()J");
            b.field("api.Api#oldField", "x", "I");
        });
        var output = temp.resolve("headers");
        IdeStubs.write(output, List.of(latest.toFile()), List.of(old.toFile()), rules.rows("1.21.1", "26.4.1"), 65);
        assertFalse(Files.exists(output.resolve("api/Api.class")));
    }
}
