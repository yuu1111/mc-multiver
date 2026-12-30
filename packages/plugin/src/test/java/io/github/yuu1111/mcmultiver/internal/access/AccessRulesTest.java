package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.Renames;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AccessRulesTest {
    private static final String HEADER = "accessWidener v2 named\n";
    private static final List<String> ROWS = List.of(
            "26.1\ttype\tapi.Modern\t-\t-\tapi.Original",
            "26.1\tmethod\tapi.Modern\tget\t([Lapi/Modern;)Lapi/Modern;\tread",
            "26.1\tfield\tapi.Modern\tid\tLapi/Modern;\tkey");

    @Test
    void officialNamespaceOnlyReplacesTheHeader() {
        String text = "# named\n" + HEADER + "accessible class api/named\n";
        assertEquals(text, GenerateAccess.widener(text, true, ROWS, false));
        assertEquals(text.replace("v2 named", "v2 official"), GenerateAccess.widener(text, true, ROWS, true));
    }

    @Test
    void sameAwFormatKeepsTransitivityAndOnlyRenamesTheMatchingOverload() {
        assertEquals("""
                accessWidener v2 named
                transitive-accessible method api/Original read ([Lapi/Original;)Lapi/Original; # get
                accessible method api/Original get (I)Lapi/Original;
                mutable field api/Original key Lapi/Original;
                """, AccessRules.convert("""
                accessWidener v2 named
                transitive-accessible method api/Modern get ([Lapi/Modern;)Lapi/Modern; # get
                accessible method api/Modern get (I)Lapi/Modern;
                mutable field api/Modern id Lapi/Modern;
                """, true, true, ROWS));
    }

    @Test
    void sameAtFormatKeepsWildcardsAndModifiersWhileRemappingNames() {
        assertEquals("""
                private+f api.Original *
                protected api.Original *()
                default-f api.Original key # id
                public api.Original read([Lapi/Original;)Lapi/Original;
                """, AccessRules.convert("""
                private+f api.Modern *
                protected api.Modern *()
                default-f api.Modern id # id
                public api.Modern get([Lapi/Modern;)Lapi/Modern;
                """, false, false, ROWS));
    }

    @Test
    void combinesFieldAndMethodActionsWithoutWideningProtectedMethodsToPublic() {
        assertEquals("""
                public-f api.Original
                protected-f api.Original hook()V
                public-f api.Original key # descriptor=Lapi/Original;
                public-f api.Original read([Lapi/Original;)Lapi/Original;
                """, AccessRules.convert("""
                accessWidener v1 named
                extendable class api/Modern
                extendable method api/Modern hook ()V
                mutable field api/Modern id Lapi/Modern;
                accessible method api/Modern get ([Lapi/Modern;)Lapi/Modern;
                accessible field api/Modern id Lapi/Modern;
                extendable method api/Modern get ([Lapi/Modern;)Lapi/Modern;
                """, true, false, ROWS));
    }

    @Test
    void reverseConversionRecoversFieldTypesFromHintsAndUniqueRules() {
        assertEquals("""
                accessWidener v2 named
                extendable class api/Original
                accessible field api/Original key Lapi/Original;
                accessible field api/Original cache [Lapi/Original;
                mutable field api/Original cache [Lapi/Original;
                accessible method api/Original read ([Lapi/Original;)Lapi/Original;
                extendable method api/Original read ([Lapi/Original;)Lapi/Original;
                extendable method api/Original hook ()V
                """, AccessRules.convert("""
                public-f api.Modern
                public api.Modern id
                public-f api.Modern cache # descriptor=[Lapi/Modern;
                public-f api.Modern get([Lapi/Modern;)Lapi/Modern;
                protected-f api.Modern hook()V
                """, false, true, ROWS));
    }

    @Test
    void inferredFieldTracksOwnerNameAndArrayTypeAcrossReleaseBoundaries() {
        var rules = new Renames();
        rules.since("1.20", b -> b.field("api.First#earlier", "original", "[Lapi/First;"));
        rules.since("1.21.9", b -> {
            b.type("api.First", "api.Middle");
            b.field("api.Middle#original", "intermediate", "[Lapi/Middle;");
        });
        rules.since("1.21.10", b -> {
            b.type("api.Middle", "api.Modern");
            b.field("api.Modern#intermediate", "current", "[Lapi/Modern;");
        });
        assertEquals(HEADER + "accessible field api/First original [Lapi/First;\n",
                AccessRules.convert("public api.Modern current", false, true, rules.rows("1.20.0", "1.21.10")));
    }

    @Test
    void fieldMatchesInSeparateReleasesRequireAnExplicitDescriptor() {
        var rows = List.of("26.2\tfield\tapi.Owner\tid\tI\tcount", "26.1\tfield\tapi.Owner\tid\tJ\tkey");
        var failure = assertThrows(IllegalArgumentException.class, () ->
                AccessRules.convert("public api.Owner id", false, true, rows));
        assertTrue(failure.getMessage().contains("Need unique field mapping"));
        assertEquals(HEADER + "accessible field api/Owner key J\n",
                AccessRules.convert("public api.Owner id # descriptor=J", false, true, rows));
    }

    @Test
    void rejectsAtTargetsWithoutEquivalentWideningOrKnownFieldType() {
        for (String line : List.of("public+f api.Owner", "private api.Owner", "public api.Owner *()",
                "public api.Owner data", "protected api.Owner m()V", "public-f api.Owner <init>()V")) {
            assertThrows(IllegalArgumentException.class, () -> AccessRules.convert(line, false, true, ROWS), line);
        }
        var ambiguous = List.of("26.1\tfield\tapi.Owner\tid\tI\tfirst", "26.1\tfield\tapi.Owner\tid\tJ\tsecond");
        assertThrows(IllegalArgumentException.class, () ->
                AccessRules.convert("public api.Owner id", false, true, ambiguous));
    }

    @Test
    void rejectsUnrepresentableAwInsteadOfDroppingOrBroadeningAccess() {
        for (String line : List.of("mutable field api/Owner data I", "transitive-accessible class api/Owner",
                "accessible field api/Owner data I\naccessible field api/Owner data J")) {
            assertThrows(IllegalArgumentException.class, () -> AccessRules.convert(HEADER + line, true, false, ROWS), line);
        }
    }

    @Test
    void malformedInputReportsSourceLine() {
        var failure = assertThrows(IllegalArgumentException.class, () ->
                AccessRules.convert(HEADER + "# comment\naccessible method api/Owner run (I)", true, false, ROWS));
        assertTrue(failure.getMessage().contains("Line 3"));
        assertThrows(IllegalArgumentException.class, () ->
                AccessRules.convert("accessWidener v2 intermediary", true, true, ROWS));
    }
}
