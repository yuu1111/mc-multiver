package example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RuntimeRequirementsTest {
    @Test void matchesNodeToolchain() {
        assertEquals(Runtime.version().feature(), RuntimeRequirements.minimumJava());
    }
}
