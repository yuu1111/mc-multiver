package io.github.yuu1111.mcmultiver.internal.mapping;

import io.github.yuu1111.mcmultiver.Renames;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MixinTargetsTest {
    private static final String IMPORTS = """
            import org.spongepowered.asm.mixin.Mixin;
            import org.spongepowered.asm.mixin.injection.*;
            """;
    @TempDir
    Path src;

    private String rewrite(String body) throws IOException {
        var rules = new Renames();
        rules.since("26.1", b -> {
            b.type("api.Old", "api.Modern");
            b.method("api.Modern#read", "value", "()Lapi/Modern;");
            b.field("api.Modern#prev", "next", "Lapi/Modern;");
            b.method("api.Modern#previous", "current", "()V");
        });
        String base = "package org.spongepowered.asm.mixin";
        var mixin = Files.writeString(src.resolve("Mixin.java"), base +
                "; public @interface Mixin { Class<?>[] value() default {}; String[] targets() default {}; }");
        var inject = Files.writeString(src.resolve("Inject.java"), base +
                ".injection; public @interface Inject { String[] method(); At at(); String id() default \"\"; }");
        var at = Files.writeString(src.resolve("At.java"), base +
                ".injection; public @interface At { String value(); String target() default \"\"; }");
        var api = Files.writeString(src.resolve("Modern.java"), """
                package api; public class Modern {
                    public Modern value() {return this;}
                    public int value(int i) {return i;}
                    public Modern next;
                    public void current() {}
                }
                """);
        var use = Files.writeString(src.resolve("Use.java"), body);
        return SymbolRewriter.rewrite(List.of(mixin.toFile(), inject.toFile(), at.toFile(), api.toFile(), use.toFile()),
                List.of(), rules.rows("1.21.1", "26.4.1")).get(use);
    }

    @Test
    void onlyKnownAttributesAndMatchingOverloadsChange() throws IOException {
        assertEquals(IMPORTS + """
                @Mixin(api.Old.class) class Use {
                    // value()Lapi/Modern;
                    String literal = "value()Lapi/Modern;";
                    @Inject(method={"read()Lapi/Old;", "value(I)I"}, id="value()Lapi/Modern;",
                            at=@At(value="FIELD", target="Lapi/Old;prev:Lapi/Old;")) void test() {}
                }
                """, rewrite(IMPORTS + """
                @Mixin(api.Modern.class) class Use {
                    // value()Lapi/Modern;
                    String literal = "value()Lapi/Modern;";
                    @Inject(method={"value()Lapi/Modern;", "value(I)I"}, id="value()Lapi/Modern;",
                            at=@At(value="FIELD", target="Lapi/Modern;next:Lapi/Modern;")) void test() {}
                }
                """));
    }

    @Test
    void stringOwnerAndInvokeTargetUseBinaryNames() throws IOException {
        assertEquals(IMPORTS + """
                @Mixin(targets="api.Old") class Use {
                    @Inject(method="read()Lapi/Old;", at=@At(value="INVOKE", target="Lapi/Old;read()Lapi/Old;"))
                    void test() {}
                }
                """, rewrite(IMPORTS + """
                @Mixin(targets="api.Modern") class Use {
                    @Inject(method="value()Lapi/Modern;", at=@At(value="INVOKE", target="Lapi/Modern;value()Lapi/Modern;"))
                    void test() {}
                }
                """));
    }

    @Test
    void unrelatedAnnotationAndCommentsAreUntouched() throws IOException {
        String body = """
                @interface Inject { String method(); }
                @interface At { String target(); }
                @Inject(method="Lapi/Modern;value()Lapi/Modern;")
                @At(target="Lapi/Modern;next:Lapi/Modern;")
                class Use { /* @Mixin(targets="api.Modern") */ }
                """;
        assertEquals(body, rewrite(body));
    }

    @Test
    void bareMethodUsesDeclaredOwnerAndLeavesFoldedExpressionsAlone() throws IOException {
        String body = IMPORTS + """
                @Mixin(api.Modern.class) class Use {
                    @Inject(method={"current", "cur" + /* current */ "rent"}, at=@At("HEAD")) void test() {}
                }
                """;
        assertEquals(body.replace("api.Modern", "api.Old").replace("{\"current\"", "{\"previous\""), rewrite(body));
    }

    @Test
    void ambiguousBareMethodRequiresDescriptor() {
        assertThrows(IllegalArgumentException.class, () -> rewrite(IMPORTS + """
                @Mixin(api.Modern.class) class Use {
                    @Inject(method="value", at=@At("HEAD")) void test() {}
                }
                """));
    }
}
