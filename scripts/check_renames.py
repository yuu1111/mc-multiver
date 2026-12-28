"""Regenerate the reviewed Minecraft and Fabric rows and compare with the bundled table."""
import argparse
import difflib
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent.parent
TABLE = ROOT / "packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/renames.tsv"


def candidates(old, new, hints):
    tool = ROOT / "scripts/rename_candidates.py"
    return subprocess.check_output([sys.executable, tool, old, new, tool.with_name(hints)],
                                   text=True, encoding="utf-8").splitlines()


def networking(bundle, dest):
    with ZipFile(bundle) as archive:
        matches = [p for p in archive.namelist()
                   if p.startswith("META-INF/jars/fabric-networking-api-v1-") and p.endswith(".jar")]
        if len(matches) != 1:
            raise ValueError(f"Expected one Fabric networking module in {bundle}, found {matches}")
        dest.write_bytes(archive.read(matches[0]))
    return dest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("old_minecraft", "new_minecraft", "old_fabric_api", "new_fabric_api"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--output", type=Path, help="write candidates separately for review")
    args = parser.parse_args()
    if args.output and args.output.resolve() == TABLE.resolve():
        parser.error("Choose a separate candidate file, not the bundled table")
    rows = candidates(args.old_minecraft, args.new_minecraft, "rename_hints.txt")
    with TemporaryDirectory() as tmp:
        old = networking(args.old_fabric_api, Path(tmp) / "old.jar")
        new = networking(args.new_fabric_api, Path(tmp) / "new.jar")
        rows.extend(candidates(old, new, "fabric_hints.txt"))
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
