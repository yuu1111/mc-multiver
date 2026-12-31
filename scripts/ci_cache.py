import hashlib
import json
import os
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/minecraft.properties"
INDEX = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
CACHE = (
    "wrapper/dists", "caches/modules-2", "caches/forge_gradle",
    "caches/neoformruntime/artifacts", "caches/neoformruntime/intermediate_results",
    "caches/fabric-loom/minecraftMaven",
    "fg2-1112/wrapper/dists", "fg2-1112/caches/modules-2", "fg2-1112/caches/minecraft",
    "mcp-112-fixed/wrapper/dists", "mcp-112-fixed/caches/modules-2", "mcp-112-fixed/caches/forge_gradle",
)


def inputs(root):
    files = subprocess.check_output([
        "git", "ls-files", "-z", "--", "gradle", "*.gradle", "*.gradle.kts", "*.properties",
        "*.toml", "*.lockfile", "*.accesswidener", "*accesstransformer.cfg", "packages/plugin/src/main",
        "scripts/renames", "scripts/production/releases.py", "scripts/ci.py", "scripts/ci_cache.py",
    ], cwd=root)
    for name in files.decode().rstrip("\0").split("\0"):
        yield name, hashlib.sha256((root / name).read_bytes()).hexdigest()


def key(runner, versions):
    with urllib.request.urlopen(INDEX, timeout=30) as response:
        hashes = {v["id"]: v["sha1"] for v in json.load(response)["versions"]}
    jdks = {jdk: (Path(os.environ[f"JAVA_HOME_{jdk}_X64"]) / "release").read_text() for jdk in (8, 16, 17, 21, 25)}
    data = [dict(inputs(ROOT)), dict(inputs(runner)), jdks, {v: hashes[v] for v in versions}]
    return "minecraft-v1-" + hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()


if __name__ == "__main__":
    catalog = CATALOG.read_text().splitlines()
    versions = [line.split(".forgeLoader=")[0] for line in catalog if ".forgeLoader=" in line]
    fabric = [line.split(".fabricApi=")[0] for line in catalog if ".fabricApi=" in line]
    fingerprint = key(Path(sys.argv[1]), versions)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
        print("key=" + fingerprint, file=out)
        print("paths<<EOF", file=out)
        for directory in CACHE:
            print("~/.gradle/" + directory, file=out)
        for version in fabric:
            print("~/.gradle/caches/fabric-loom/" + version, file=out)
        print("!~/.gradle/**/*.lock\n!~/.gradle/**/*.lck\n!~/.gradle/**/gc.properties\nEOF", file=out)
