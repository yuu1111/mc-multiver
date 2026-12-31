"""Compare the bundled rename table with declarations in adjacent Minecraft and Fabric API JARs."""
import argparse
import csv
import difflib
import os
import re
import sys
from bisect import bisect_left
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

if __package__:
    from .candidates import candidates, classes, previous_descriptor, read_hints
else:
    from candidates import candidates, classes, previous_descriptor, read_hints

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
DEFAULTS = ROOT / "packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver"
TABLE = DEFAULTS / "renames.tsv"
MCP_MOVES = {
    ("1.10.2", "1.11.2"): DEFAULTS / "mcp-1.10.2.tsv",
    ("1.11.2", "1.12.2"): DEFAULTS / "mcp-1.11.2.tsv",
    ("1.12.2", "1.13.2"): DEFAULTS / "mcp-1.12.2.tsv",
    ("1.13.2", "1.14.4"): DEFAULTS / "mcp-1.13.2.tsv",
}
PRIMITIVES = {
    "void": "V", "boolean": "Z", "byte": "B", "char": "C", "short": "S",
    "int": "I", "long": "J", "float": "F", "double": "D",
}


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


def forge_names(directory, snapshot):
    mcp = {}
    srg = {}
    for line in (directory / "joined.tsrg").read_text(encoding="utf-8").splitlines():
        if line and not line[0].isspace():
            owner, name = line.split()
            mcp[owner] = name.replace("/", ".")
        elif snapshot and line.strip():
            name, *signature, symbol = line.split()
            srg[owner, name, "".join(signature)] = symbol
    names = {}
    classes = {}
    members = set()
    for side in ("client", "server"):
        with (directory / f"{side}_mappings.txt").open(encoding="utf-8") as stream:
            for line in stream:
                if line.rstrip().endswith(":"):
                    official, owner = line.rstrip()[:-1].split(" -> ")
                    owner = owner.replace(".", "/")
                    classes[official] = owner
                    if owner in mcp:
                        names[mcp[owner]] = official
                elif snapshot and line.startswith("    "):
                    declaration, name = line.strip().split(" -> ")
                    members.add((owner, name, declaration))
    symbols = {}
    if snapshot:
        csv_names = {}
        for filename in ("methods.csv", "fields.csv"):
            with (directory / filename).open(encoding="utf-8", newline="") as stream:
                csv_names.update((row["searge"], row["name"]) for row in csv.DictReader(stream))
        for owner, name, declaration in members:
            result, member = declaration.split()
            result = result.split(":")[-1]
            method, sep, params = member.partition("(")
            if sep:
                params = params.partition(")")[0]
                args = "".join(jvm_type(p, classes) for p in params.split(",") if p)
                signature = f"({args})"
            else:
                signature = ""
            descriptor = signature + jvm_type(result, classes)
            symbol = srg.get((owner, name, descriptor if sep else ""))
            if symbol:
                key = mcp[owner], csv_names.get(symbol, symbol), previous_descriptor(descriptor, mcp)
                symbols[key] = method
    return names, symbols


def jvm_type(name, classes):
    base = name.removesuffix("[]")
    if base != name:
        return "[" + jvm_type(base, classes)
    return PRIMITIVES.get(name) or "L" + classes.get(name, name).replace(".", "/") + ";"


def checked_rows(pairs, jars, catalog=None):
    def mappings(version):
        if catalog and f"{version}.forgeGradle" in catalog and catalog.get(f"{version}.mcpOnly") != "true":
            return forge_names(jars[version].parent, f"{version}.mcpSnapshot" in catalog)
        return None

    for (old, new), hints in pairs.items():
        rows, errors = candidates(jars[old], jars[new], hints, old_names=mappings(old), new_names=mappings(new))
        if errors:
            raise ValueError(f"{old} -> {new}: " + "\n".join(errors))
        yield from rows


def check_mcp_moves(table, old_jar, new_jar):
    old, new = classes(old_jar), classes(new_jar)
    moves = {}
    for number, line in enumerate(table.read_text(encoding="utf-8").splitlines(), 1):
        if not line or line.startswith("#"):
            continue
        columns = line.split("\t")
        if len(columns) != 2:
            raise ValueError(f"{table}:{number}: expected two tab-separated MCP types")
        after, before = columns
        if after in moves:
            raise ValueError(f"{table}:{number}: duplicate MCP type {after}")
        if before not in old or after not in new or before == after:
            raise ValueError(f"{table}:{number}: not a type move: {before} -> {after}")
        moves[after] = before
    if not moves:
        raise ValueError(f"No MCP type moves in {table}")
    # A reused name like ItemRenderer must be reached from a new type, not a cycle of unchanged names.
    reached = set()
    for name in moves.keys() - old:
        chain = set()
        while name in moves and name not in reached:
            if name in chain:
                raise ValueError(f"{table}: cyclic MCP type move at {name}")
            chain.add(name)
            name = moves[name]
        reached.update(chain)
    if unchanged := moves.keys() - reached:
        raise ValueError(f"{table}: unchanged MCP types: {sorted(unchanged)}")
    return len(moves)


def regenerate(paths, minecraft_jars=None):
    defaults = (DEFAULTS / "minecraft.properties").read_text(encoding="utf-8")
    catalog = dict(line.split("=", 1) for line in defaults.splitlines() if line and not line.startswith("#"))
    versions = sorted((k.removesuffix(".forgeLoader") for k in catalog if k.endswith(".forgeLoader")), key=release)
    game = adjacent(HERE / "minecraft.txt", versions)
    fabric = adjacent(HERE / "fabric.txt", [v for v in versions if f"{v}.fabricApi" in catalog])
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
    moves = {(old, new): check_mcp_moves(table, games[old], games[new])
             for (old, new), table in MCP_MOVES.items()}
    rows = list(checked_rows(game, games, catalog))
    with TemporaryDirectory() as tmp:
        jars = {v: networking(bundle, Path(tmp) / f"{v}.jar") for v, bundle in bundles.items()}
        rows.extend(checked_rows(fabric, jars))
    return rows, moves


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", nargs="*", type=Path, help="Minecraft then Fabric API JARs in release order")
    parser.add_argument("--minecraft-jars", nargs="+", type=Path, help="Minecraft JARs in release order; resolve Fabric API from Gradle")
    parser.add_argument("--output", type=Path, help="write candidates separately for review")
    args = parser.parse_args()
    if args.minecraft_jars and args.jars:
        parser.error("Choose either positional JARs or --minecraft-jars")
    if args.output and args.output.resolve() in {p.resolve() for p in (TABLE, *MCP_MOVES.values())}:
        parser.error("Choose a separate candidate file, not a bundled table")
    try:
        rows, moves = regenerate(args.jars, args.minecraft_jars)
    except (ValueError, OSError) as error:
        print(error, file=sys.stderr)
        return 1
    expected = [s for s in TABLE.read_text(encoding="utf-8").splitlines() if s and not s.startswith("#")]
    if args.output:
        args.output.write_text("\n".join(rows) + "\n", encoding="utf-8")
    if rows != expected:
        print("\n".join(difflib.unified_diff(expected, rows, "bundled", "generated", lineterm="")), file=sys.stderr)
        return 1
    summaries = [f"{count} MCP type moves ({old} -> {new})" for (old, new), count in moves.items()]
    print(f"Verified {len(rows)} rename rows against Minecraft and Fabric API; " + "; ".join(summaries))
    return 0


if __name__ == "__main__":
    sys.exit(main())
