package example;

import dev.mcmultiver.Versions;

public final class RuntimeRequirements {
    private RuntimeRequirements() {}

    public static int minimumJava() {
        if (Versions.since("26.1")) {
            return 25;
        } else {
            return 21;
        }
    }
}
