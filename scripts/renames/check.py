"""Compare the bundled rename table with declarations in adjacent Minecraft and Fabric API JARs."""
import argparse
import difflib
import os
import re
import sys
from bisect import bisect_left
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

if __package__:
    from .candidates import candidates, read_hints
else:
    from candidates import candidates, read_hints

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
DEFAULTS = ROOT / "packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver"
TABLE = DEFAULTS / "renames.tsv"


def release(text):
    if not re.fullmatch(r"[0-9]+[.][0-9]+(?:[.][0-9]+)?", text):
        raise ValueError(f"Invalid release: {text}")
    major, minor, *patch = map(int, text.split("."))
    return major, minor, patch[0] if patch else 0


def adjacent(path, versions):
    keys = list(map(release, versions))
    pairs = {}
    for hint in read_hints(path):
        index = bisect_left(keys, release(hint[0]))
        if not 0 < index < len(keys):
            raise ValueError(f"No adjacent releases for {hint[0]} in {path}")
        pair = versions[index - 1], versions[index]
        pairs.setdefault(pair, []).append(hint)
    return pairs


def fabric_api(release):
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    api = home / "caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api"
    files = list(api.glob(f"{release}/*/fabric-api-{release}.jar"))
    if len(files) != 1:
        raise ValueError(f"Expected one Fabric API {release}, found {files}")
    return files[0]


def minecraft(version, catalog):
    loader = catalog[f"{version}.forgeLoader"]
    _, module, build = catalog[f"{version}.forgeModule"].split(":")
    node = ROOT / f"packages/sample/build/{version}-{loader}"
    if f"{version}.forgeGradle" in catalog:
        return node / "forgegradle/minecraft.jar"
    directory = node / "moddev/artifacts"
    patched = directory / f"minecraft-patched-{build}.jar"
    return patched if patched.is_file() else directory / f"{module}-{build}.jar"


def networking(bundle, dest):
    with ZipFile(bundle) as archive:
        matches = [p for p in archive.namelist()
                   if p.startswith("META-INF/jars/fabric-networking-api-v1-") and p.endswith(".jar")]
        if len(matches) != 1:
            raise ValueError(f"Expected one Fabric networking module in {bundle}, found {matches}")
        dest.write_bytes(archive.read(matches[0]))
    return dest


def forge_names(directory):
    mcp = {}
    for line in (directory / "joined.tsrg").read_text(encoding="utf-8").splitlines():
        if line and not line[0].isspace():
            obfuscated, name = line.split()
            mcp[obfuscated] = name.replace("/", ".")
    names = {}
    for side in ("client", "server"):
        with (directory / f"{side}_mappings.txt").open(encoding="utf-8") as stream:
            for line in stream:
                if line.rstrip().endswith(":"):
                    official, obfuscated = line.rstrip()[:-1].split(" -> ")
                    if obfuscated in mcp:
                        names[official] = mcp[obfuscated]
    return names


def checked_rows(pairs, jars, forge_gradle=()):
    for (old, new), hints in pairs.items():
        names = forge_names(jars[old].parent) if old in forge_gradle else None
        rows, errors = candidates(jars[old], jars[new], hints, old_names=names)
        if errors:
            raise ValueError(f"{old} -> {new}: " + "\n".join(errors))
        yield from rows


def regenerate(paths, minecraft_jars=None):
    defaults = (DEFAULTS / "minecraft.properties").read_text(encoding="utf-8")
    catalog = dict(line.split("=", 1) for line in defaults.splitlines() if line and not line.startswith("#"))
    versions = sorted((k.removesuffix(".forgeLoader") for k in catalog if k.endswith(".forgeLoader")), key=release)
    game = adjacent(HERE / "minecraft.txt", versions)
    fabric = adjacent(HERE / "fabric.txt", versions)
    apis = sorted({v for pair in fabric for v in pair}, key=release)
    if paths:
        if len(paths) != len(versions) + len(apis):
            raise ValueError(f"Expected Minecraft JARs for {versions}, then Fabric API JARs for {apis}")
        games = dict(zip(versions, paths))
        bundles = dict(zip(apis, paths[len(versions):]))
    else:
        if minecraft_jars:
            if len(minecraft_jars) != len(versions):
                raise ValueError(f"Expected Minecraft JARs for {versions}")
            games = dict(zip(versions, minecraft_jars))
        else:
            games = {v: minecraft(v, catalog) for v in versions}
        bundles = {v: fabric_api(catalog[f"{v}.fabricApi"]) for v in apis}
    forge_gradle = {v for v in versions if f"{v}.forgeGradle" in catalog}
    rows = list(checked_rows(game, games, forge_gradle))
    with TemporaryDirectory() as tmp:
        jars = {v: networking(bundle, Path(tmp) / f"{v}.jar") for v, bundle in bundles.items()}
        rows.extend(checked_rows(fabric, jars))
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", nargs="*", type=Path, help="Minecraft then Fabric API JARs in release order")
    parser.add_argument("--minecraft-jars", nargs="+", type=Path, help="Minecraft JARs in release order; resolve Fabric API from Gradle")
    parser.add_argument("--output", type=Path, help="write candidates separately for review")
    args = parser.parse_args()
    if args.minecraft_jars and args.jars:
        parser.error("Choose either positional JARs or --minecraft-jars")
    if args.output and args.output.resolve() == TABLE.resolve():
        parser.error("Choose a separate candidate file, not the bundled table")
    try:
        rows = regenerate(args.jars, args.minecraft_jars)
    except (ValueError, OSError) as error:
        print(error, file=sys.stderr)
        return 1
    expected = [s for s in TABLE.read_text(encoding="utf-8").splitlines() if s and not s.startswith("#")]
    if args.output:
        args.output.write_text("\n".join(rows) + "\n", encoding="utf-8")
    if rows != expected:
        print("\n".join(difflib.unified_diff(expected, rows, "bundled", "generated", lineterm="")), file=sys.stderr)
        return 1
    print(f"Verified {len(rows)} rename rows against Minecraft and Fabric API")
    return 0


if __name__ == "__main__":
    sys.exit(main())
