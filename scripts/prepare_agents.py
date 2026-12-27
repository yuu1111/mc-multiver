"""Stage the 26.4.1 client and server from a local, pinned mc-e2e checkout."""
import argparse
from pathlib import Path
from shutil import copytree
from string import Template

ROOT = Path(__file__).resolve().parent.parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repo", type=Path)
    args = parser.parse_args()
    packages = args.repo.resolve() / "packages"
    work = ROOT / "build/agents"
    if work.exists():
        parser.error(f"Use a clean checkout or move {work} aside before regenerating")
    copytree(ROOT / "integration/agents", work, ignore=lambda *_: {".gradle", ".multiver", "build"})
    shared = work / "src/main"
    fabric = work / "src/loaders/fabric"
    neo = work / "src/loaders/neoforge/resources/META-INF/neoforge.mods.toml"
    copytree(packages / "protocol/src/main/java", shared / "java")
    metadata = []
    for side in ("server", "client"):
        source = packages / f"agent-{side}/src/main"
        for kind in ("java", "resources"):
            copytree(source / kind, shared / kind, dirs_exist_ok=True)
        folder = Path("java/dev/mce2e") / side
        copytree(packages / "fabric/src/main" / folder, fabric / folder)
        template = source / "templates/META-INF/neoforge.mods.toml"
        text = Template(template.read_text(encoding="utf-8")).substitute(
            mod_id=f"mce2e_{side}", mod_name=f"mc-e2e {side} bridge", mod_version="0.2.0",
            mod_license="MIT", neo_version="26.4.1.7-beta", minecraft_version_range="[26.4.1]")
        metadata.append(text if not metadata else text[text.index("[[mixins]]"):])
    neo.parent.mkdir(parents=True)
    neo.write_text("\n".join(metadata), encoding="utf-8")
    copytree(packages / "fabric/src/main/resources", fabric / "resources")


if __name__ == "__main__":
    main()
