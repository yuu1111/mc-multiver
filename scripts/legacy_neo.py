import argparse
import json
import os
from pathlib import Path
from shutil import copy2, copytree
import subprocess
from tempfile import mkdtemp


def main():
    parser = argparse.ArgumentParser(description="Run mc-e2e title-screen on Minecraft 1.21.1 NeoForge")
    parser.add_argument("repo", type=Path, help="mc-e2e checkout with :packages:runner-cli:runnerJar built")
    parser.add_argument("--offline", action="store_true", help="Use cached Gradle dependencies (assets may still download)")
    args = parser.parse_args()
    repo = args.repo.resolve()
    root = Path(__file__).resolve().parents[1]
    legacy = root / "integration/legacy"
    neo = legacy / "neo"
    (root / "build/neo8").mkdir(parents=True, exist_ok=True)
    work = Path(mkdtemp(dir=root / "build/neo8"))
    print(f"Workspace: {work}", flush=True)
    properties = (repo / "gradle.properties").read_text(encoding="utf-8").splitlines()
    version = next(line.split("=", 1)[1].strip() for line in properties if line.startswith("mod_version="))
    runner = repo / f"packages/runner-cli/build/libs/runner-cli-{version}-all.jar"
    if not runner.is_file():
        parser.error(f"Missing {runner}; build :packages:runner-cli:runnerJar in mc-e2e first")
    copytree(root / "gradle/wrapper", work / "gradle/wrapper")
    copytree(root / "plugin/src/main", work / "plugin/src/main")
    copy2(root / "plugin/build.gradle.kts", work / "plugin")
    copy2(root / "settings.gradle.kts", work)
    (work / "e2e").mkdir()
    project = work / "port"
    node = project / "src/nodes/1.21.1-neoforge"
    copytree(repo / "packages/protocol/src/main/java", project / "src/main/java")
    for kind in ("java", "resources"):
        copytree(legacy / "common" / kind, project / "src/versions/1.21.1" / kind)
        copytree(neo / kind, node / kind)
    for file in ("settings.gradle.kts", "build.gradle"):
        copy2(neo / file, project)
    metadata = node / "resources/META-INF/neoforge.mods.toml"
    metadata.write_text(metadata.read_text(encoding="utf-8").replace("${version}", version), encoding="utf-8")
    java = Path(os.environ["JAVA_HOME"]) / "bin/java"
    wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
    copy2(root / wrapper, work)
    command = [work / wrapper, "-p", project, ":1.21.1-neoforge:writeClientArgs", "--console=plain"]
    if args.offline:
        command.append("--offline")
    subprocess.run(command, cwd=work, check=True)

    launch = work / "run"
    scenario = "packages/scenario/examples/title-screen.json"
    fixture = "packages/scenario/fixtures/gameplay.json"
    for file in ("settings.gradle", wrapper, "gradle.properties", scenario, fixture):
        (launch / file).parent.mkdir(parents=True, exist_ok=True)
        copy2(repo / file, launch / file)
    copy2(runner, launch / "runner.jar")
    direct = launch / "packages/agent-client/build/direct"
    direct.mkdir(parents=True)
    copy2(project / "launch.args", direct)
    run = [java, "-jar", "runner.jar", "run", "--loader", "neoforge", "--headless", "--scenario"]
    subprocess.run([*run, scenario], cwd=launch, check=True)
    world = "packages/scenario/examples/legacy-neo.json"
    (launch / world).write_text(json.dumps({
        "name": "legacy-neo", "server": "integrated", "fixture": fixture,
        "steps": [
            {"action": "command", "command": "execute if block 2 100 4 minecraft:lever"},
            {"action": "expectScreenshot", "name": "world", "settleFrames": 2, "freezePanorama": False},
        ],
    }, indent=2), encoding="utf-8")
    subprocess.run([*run, world, "--update-snapshots"], cwd=launch, check=True)


if __name__ == "__main__":
    main()
