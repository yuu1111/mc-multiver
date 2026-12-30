package io.github.yuu1111.mcmultiver.internal.source;

import net.neoforged.srgutils.IMappingFile;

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
        if (Files.exists(directory.resolve("methods.csv"))) {
            rows.addAll(members(directory));
        }
        classes.forEach((official, mcp) -> rows.add(String.join("\t", "mcp", "type", official, "-", "-", mcp)));
        return rows;
    }

    static List<String> members(Path directory) throws IOException {
        IMappingFile client = IMappingFile.load(directory.resolve("client_mappings.txt").toFile());
        IMappingFile server = IMappingFile.load(directory.resolve("server_mappings.txt").toFile());
        IMappingFile joined = IMappingFile.load(directory.resolve("joined.tsrg").toFile());
        Map<String, String> snapshot = new HashMap<>();
        for (String csv : List.of("fields.csv", "methods.csv")) {
            for (String line : Files.readAllLines(directory.resolve(csv))) {
                String[] parts = line.split(",", 3);
                if (parts.length == 3) {
                    snapshot.put(parts[0], parts[1]);
                }
            }
        }
        List<String> result = new ArrayList<>();
        for (IMappingFile.IClass type : client.merge(server).chain(joined).getClasses()) {
            String owner = type.getOriginal().replace('/', '.');
            for (IMappingFile.IField field : type.getFields()) {
                member(result, snapshot, owner, "field", field.getOriginal(), field.getDescriptor(), field.getMapped());
            }
            for (IMappingFile.IMethod method : type.getMethods()) {
                member(result, snapshot, owner, "method", method.getOriginal(), method.getDescriptor(), method.getMapped());
            }
        }
        return result;
    }

    private static void member(List<String> rows, Map<String, String> snapshot, String owner,
                               String kind, String name, String descriptor, String srg) {
        String mapped = snapshot.getOrDefault(srg, srg);
        if (!name.equals(mapped) && (srg.startsWith("field_") || srg.startsWith("func_"))) {
            rows.add(String.join("\t", "snapshot", kind, owner, name, descriptor, mapped));
        }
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
