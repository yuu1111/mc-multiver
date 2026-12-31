package io.github.yuu1111.mcmultiver.internal.source;

import net.neoforged.srgutils.IMappingFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ForgeNames {
    private static final Map<String, List<String>> SNAPSHOT_STEPS = Map.of(
            "1.12.2", List.of("1.12.2"),
            "1.11.2", List.of("1.12.2", "1.11.2"),
            "1.10.2", List.of("1.12.2", "1.11.2", "1.10.2"));

    private ForgeNames() {}

    static boolean usesBridge(String version) {
        return version.equals("1.13.2") || SNAPSHOT_STEPS.containsKey(version);
    }

    public static List<String> rows(Path directory, String version) throws IOException {
        Map<String, String> classes = read(directory, version);
        List<String> rows = new ArrayList<>();
        if (usesBridge(version) || Files.exists(directory.resolve("methods.csv"))) {
            rows.addAll(members(directory, version));
        }
        classes.forEach((official, mcp) -> rows.add(String.join("\t", "mcp", "type", official, "-", "-", mcp)));
        return rows;
    }

    static List<String> members(Path directory, String version) throws IOException {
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

        if (usesBridge(version)) {
            snapshot.put("func_216350_a", required(snapshot, "func_178782_a"));
            snapshot.put("func_212866_a_", required(snapshot, "func_72964_e"));
            snapshot.put("field_223227_a_", "OVERWORLD");
            snapshot.put("field_216498_e", required(snapshot, "field_178763_c"));
            snapshot.put("func_218797_a", required(snapshot, "func_180031_a"));
            snapshot.put("func_213303_ch", required(snapshot, "func_174791_d"));
            snapshot.put("func_213162_bc", required(snapshot, "func_152345_ab"));
        }
        List<String> result = new ArrayList<>();
        if (usesBridge(version)) {
            result.add(String.join("\t", "snapshot", "method", "net.minecraft.client.resources.language.Language",
                    "getCode", "()Ljava/lang/String;", required(snapshot, "func_135034_a")));
            result.add(String.join("\t", "snapshot", "method", "net.minecraft.util.thread.BlockableEventLoop",
                    "execute", "(Ljava/lang/Runnable;)V", required(snapshot, "func_152344_a")));
        }
        if (SNAPSHOT_STEPS.containsKey(version)) {
            snapshot.put("func_200301_q", required(snapshot, "func_82833_r"));
            snapshot.put("func_195548_H", required(snapshot, "func_110438_M"));
            snapshot.put("func_195588_v", required(snapshot, "func_175667_e"));
            snapshot.put("func_195047_I_", required(snapshot, "func_70005_c_"));
            result.add(String.join("\t", "snapshot", "method", "net.minecraft.network.chat.Component",
                    "getString", "()Ljava/lang/String;", required(snapshot, "func_150260_c")));
        }
        if (version.equals("1.12.2")) {
            result.add(String.join("\t", "snapshot", "method", "net.minecraft.world.item.crafting.Ingredient",
                    "test", "(Lnet/minecraft/world/item/ItemStack;)Z", "apply"));
        }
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

    private static String required(Map<String, String> snapshot, String srg) throws IOException {
        String name = snapshot.get(srg);
        if (name == null || name.isBlank()) {
            throw new IOException("Missing MCP name for " + srg);
        }
        return name;
    }

    private static void member(List<String> rows, Map<String, String> snapshot, String owner,
                               String kind, String name, String descriptor, String srg) {
        String mapped = snapshot.getOrDefault(srg, srg);
        if (!name.equals(mapped) && (srg.startsWith("field_") || srg.startsWith("func_"))) {
            rows.add(String.join("\t", "snapshot", kind, owner, name, descriptor, mapped));
        }
    }

    private static Map<String, String> movedTypes(String version) throws IOException {
        String resource = "/io/github/yuu1111/mcmultiver/mcp-" + version + ".tsv";
        Map<String, String> moves = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                ForgeNames.class.getResourceAsStream(resource), StandardCharsets.UTF_8))) {
            for (String row : reader.lines().toList()) {
                if (!row.startsWith("#")) {
                    String[] pair = row.split("\t");
                    if (pair.length != 2 || moves.put(pair[0], pair[1]) != null) {
                        throw new IOException("Invalid MCP type move: " + row);
                    }
                }
            }
        }
        return moves;
    }

    static Map<String, String> read(Path directory, String version) throws IOException {
        Map<String, String> moves = usesBridge(version) ? movedTypes("1.13.2") : Map.of();
        Map<String, String> snapshots = new HashMap<>();
        for (String step : SNAPSHOT_STEPS.getOrDefault(version, List.of())) {
            Map<String, String> adjacent = movedTypes(step);
            snapshots.replaceAll((name, target) -> adjacent.getOrDefault(target, target));
            adjacent.forEach(snapshots::putIfAbsent);
        }
        Map<String, String> mcp = new HashMap<>();
        for (String line : Files.readAllLines(directory.resolve("joined.tsrg"))) {
            if (!line.isBlank() && !Character.isWhitespace(line.charAt(0))) {
                String[] columns = line.split(" ");
                String type = columns[1].replace('/', '.');
                String adjacent = moves.getOrDefault(type, type);
                mcp.put(columns[0], snapshots.getOrDefault(adjacent, adjacent));
            }
        }
        Map<String, String> result = new java.util.TreeMap<>();
        for (String side : List.of("client", "server")) {
            for (String line : Files.readAllLines(directory.resolve(side + "_mappings.txt"))) {
                if (!line.endsWith(":")) {
                    continue;
                }
                String[] columns = line.substring(0, line.length() - 1).split(" -> ");
                String name = mcp.get(columns[1].replace('.', '/'));
                if (name != null && !name.equals(columns[0])) {
                    result.put(columns[0], name);
                }
            }
        }
        if (result.isEmpty()) {
            throw new IOException("No matching classes in " + directory);
        }
        // Some overlays use adjacent MCP types that have no official name in the reference JAR.
        snapshots.forEach(result::putIfAbsent);
        return result;
    }
}
