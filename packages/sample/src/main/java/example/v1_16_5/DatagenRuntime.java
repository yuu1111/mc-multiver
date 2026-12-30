package example.v1_16_5;

import java.lang.management.ManagementFactory;

public final class DatagenRuntime {
    private DatagenRuntime() {}

    public static void log() {
        String pid = ManagementFactory.getRuntimeMXBean().getName().split("@", 2)[0];
        System.out.println("hello_multiver datagen pid=" + pid + " java=" + System.getProperty("java.version")
                + " home=" + System.getProperty("java.home"));
    }
}
