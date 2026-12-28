package io.github.yuu1111.mcmultiver.internal.mapping;

public record RenameRow(String version, RenameMap.Key key, String previousName) {
    public static RenameRow parse(String row) {
        String[] columns = row.split("\t", -1);
        if (columns.length != 6) {
            throw new IllegalArgumentException(row);
        }
        RenameMap.Key key = new RenameMap.Key(columns[1], columns[2], columns[3], columns[4]);
        return new RenameRow(columns[0], key, columns[5]);
    }

    public String encode() {
        return String.join("\t", version, key.kind(), key.owner(), key.name(), key.descriptor(), previousName);
    }
}
