package io.github.yuu1111.mcmultiver;

record ReleaseVersion(int major, int minor, int patch) implements Comparable<ReleaseVersion> {
    static ReleaseVersion parse(String text) {
        if (!text.matches("[0-9]+[.][0-9]+([.][0-9]+)?")) {
            throw new IllegalArgumentException("Expected a release version: " + text);
        }
        String[] parts = text.split("[.]");
        int patch = parts.length == 3 ? Integer.parseInt(parts[2]) : 0;
        return new ReleaseVersion(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), patch);
    }

    @Override
    public int compareTo(ReleaseVersion other) {
        if (major != other.major) {
            return Integer.compare(major, other.major);
        }
        if (minor != other.minor) {
            return Integer.compare(minor, other.minor);
        }
        return Integer.compare(patch, other.patch);
    }
}
