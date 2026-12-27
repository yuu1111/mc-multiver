import argparse
import json
import os
import subprocess
from pathlib import Path
from shutil import copy2, copytree


SCENARIO = {
    "name": "legacy-fabric",
    "server": "integrated",
    "fixture": "packages/scenario/fixtures/gameplay.json",
    "steps": [
        {"action": "command", "command": "execute if block 2 100 4 minecraft:lever"},
        {"action": "expectScreenshot", "name": "world", "settleFrames": 2, "freezePanorama": False},
        {"action": "assertServer", "target": "gametest",
         "expect": {"truncated": False, "state": {"matches": 1, "tests": ["bridgetests.gravity"]}}},
        {"action": "markEvents", "side": "server"},
        {"action": "command", "command": "execute as @p positioned 16 100 16 run test run bridgetests.gravity"},
        {"action": "waitForEvent", "side": "server", "type": "gametest",
         "expect": {"test": "bridgetests.gravity", "passed": True}, "timeoutMs": 15000},
    ],
}


SETTINGS = """import dev.mcmultiver.Loader

pluginManagement {
    includeBuild("../multiver")
    repositories {
        maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("dev.mcmultiver") }

rootProject.name = "mce2e"
nodes {
    modId = "mce2e"
    node("1.21.1", Loader.FABRIC)
}
"""

BUILD = r"""version = '0.2.0'
subprojects {
    tasks.register('exportRuntime') {
        dependsOn 'classes'
        doLast {
            rootProject.file('runtime-classpath.txt').setText(sourceSets.main.runtimeClasspath.files*.absolutePath.join('\n'), 'UTF-8')
        }
    }
}
"""


def build(repo, output, offline):
    source = Path(__file__).resolve().parents[1]
    multiver = output / "multiver"
    for folder in ["gradle", "plugin/src/main"]:
        copytree(source / folder, multiver / folder)
    wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
    for file in [wrapper, "plugin/build.gradle.kts"]:
        copy2(source / file, multiver / file)
    (multiver / "settings.gradle.kts").write_text('rootProject.name = "mc-multiver"\ninclude("plugin")\n', encoding="utf-8")
    port = output / "port"
    copytree(repo / "packages/protocol/src/main/java", port / "src/main/java")
    for folder in ["common", "fabric"]:
        copytree(source / "integration/legacy" / folder, port / "src/nodes/1.21.1-fabric", dirs_exist_ok=True)
    (port / "settings.gradle.kts").write_text(SETTINGS, encoding="utf-8")
    (port / "build.gradle").write_text(BUILD, encoding="utf-8")
    command = [str(multiver / wrapper), "-p", str(port), ":1.21.1-fabric:exportRuntime", "verifyAll"]
    if offline:
        command.append("--offline")
    subprocess.run(command, cwd=multiver, check=True)
    return (port / "runtime-classpath.txt").read_text(encoding="utf-8-sig").splitlines()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("repo", type=Path)
    parser.add_argument("assets", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--run", action="store_true", help="Run the scenario with java on PATH (JDK 25)")
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    repo, root = args.repo.resolve(), args.output.resolve()
    if repo == root or repo in root.parents or root in repo.parents:
        parser.error("Use an isolated target outside the original repository")
    if root.exists() and any(root.iterdir()):
        parser.error("Choose a new or empty output directory")
    jars = list((repo / "packages/runner-cli/build/libs").glob("runner-cli-*-all.jar"))
    if len(jars) != 1:
        parser.error("Expected one runner jar; build :packages:runner-cli:runnerJar in mc-e2e first")
    assets = args.assets.resolve()
    objects = json.loads((assets / "indexes/17.json").read_text(encoding="utf-8"))["objects"]
    for name, info in objects.items():
        h = info["hash"]
        if (assets / "objects" / h[:2] / h).stat().st_size != info["size"]:
            parser.error(f"Invalid asset: {name}")
    cp = [Path(line).resolve() for line in build(repo, root, args.offline) if line]
    root = root / "isolated"
    for path in cp:
        if not path.exists():
            parser.error(f"Missing classpath entry {path}")
    group = [p for p in cp if p.is_dir() and ((p / "fabric.mod.json").exists() or (p / "dev/mce2e/legacy/TitleAgent.class").exists())]
    if len(group) != 2:
        parser.error(f"Expected separate TitleAgent classes and resources, found {group}")
    paths = ["settings.gradle", "gradlew.bat" if os.name == "nt" else "gradlew", "gradle.properties",
             "packages/scenario/examples/title-screen.json", "packages/scenario/fixtures/gameplay.json"]
    for rel in paths:
        dest = root / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        copy2(repo / rel, dest)
    scenario = Path("packages/scenario/examples/legacy-fabric.json")
    (root / scenario).write_text(json.dumps(SCENARIO, indent=2) + "\n", encoding="utf-8")
    copy2(jars[0], root / "runner.jar")
    direct = root / "packages/fabric/build/direct"
    direct.mkdir(parents=True, exist_ok=True)
    launch = ["-Xmx4G", "-Duser.home=.", "--enable-native-access=ALL-UNNAMED",
              "-XX:StackShadowPages=32", "-XX:+UnlockDiagnosticVMOptions", "-XX:-UseBASE64Intrinsics",
              "-Dfabric.development=true", "-Dfabric.runtimeMappingNamespace=named",
              "-Dfabric.gameMappingNamespace=named",
              "-Dfabric.classPathGroups=" + os.pathsep.join(p.as_posix() for p in group),
              "-classpath", os.pathsep.join(p.as_posix() for p in cp),
              "net.fabricmc.loader.impl.launch.knot.KnotClient",
              "--username", "Mce2eDev", "--uuid", "00000000-0000-4000-8000-000000000009",
              "--accessToken", "0", "--version", "1.21.1", "--gameDir", ".",
              "--assetsDir", assets.as_posix(), "--assetIndex", "17"]
    (direct / "client.args").write_text("\n".join(json.dumps(arg, ensure_ascii=False) for arg in launch) + "\n", encoding="utf-8")
    print(f"{len(cp)} entries, {len(objects)} assets; cwd: {root}")
    runner = ["java", "-jar", "runner.jar", "run", "--loader", "fabric", "--headless", "--scenario"]
    command = [*runner, scenario.as_posix(), "--update-snapshots"]
    print(" ".join(command), flush=True)
    if args.run:
        subprocess.run([*runner, "packages/scenario/examples/title-screen.json"], cwd=root, check=True)
        subprocess.run(command, cwd=root, check=True)


if __name__ == "__main__":
    main()
