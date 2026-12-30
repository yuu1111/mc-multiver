package io.github.yuu1111.mcmultiver.internal.source;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ForgeNames {
    private ForgeNames() {}

    public static List<String> rows(Path directory) throws IOException {
        Map<String, String> classes = read(directory);
        List<String> rows = new ArrayList<>();
        classes.forEach((official, mcp) -> rows.add(String.join("\t", "mcp", "type", official, "-", "-", mcp)));
        return rows;
    }

    static Map<String, String> read(Path directory) throws IOException {
        Map<String, String> mcp = new HashMap<>();
        for (String line : Files.readAllLines(directory.resolve("joined.tsrg"))) {
            if (!line.isBlank() && !Character.isWhitespace(line.charAt(0))) {
                String[] columns = line.split(" ");
                mcp.put(columns[0], columns[1].replace('/', '.'));
            }
        }
        Map<String, String> result = new java.util.TreeMap<>();
        for (String side : List.of("client", "server")) {
            for (String line : Files.readAllLines(directory.resolve(side + "_mappings.txt"))) {
                if (!line.endsWith(":")) {
                    continue;
                }
                String[] columns = line.substring(0, line.length() - 1).split(" -> ");
                String name = mcp.get(columns[1]);
                if (name != null && !name.equals(columns[0])) {
                    result.put(columns[0], name);
                }
            }
        }
        if (result.isEmpty()) {
            throw new IOException("No matching classes in " + directory);
        }
        return result;
    }
}
