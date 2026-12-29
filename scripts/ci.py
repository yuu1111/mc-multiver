import argparse
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNNER = ROOT / "build/mc-e2e"
WRAPPER = "gradlew.bat" if os.name == "nt" else "gradlew"
FLAGS = ("--no-daemon", "--max-workers=2")
JDKS = "-Dorg.gradle.java.installations.fromEnv=JAVA_HOME_17_X64,JAVA_HOME_21_X64,JAVA_HOME"


def run(*command, cwd=ROOT, env=None):
    print("+", *command, flush=True)
    subprocess.run(command, cwd=cwd, env=env, check=True)


def unique(directory, pattern):
    files = sorted(directory.glob(pattern))
    if len(files) != 1:
        raise SystemExit(f"Expected one {directory / pattern}, found {files}")
    return files[0]


def verify():
    run(ROOT / WRAPPER, *FLAGS, "--no-build-cache", "--warning-mode=fail", JDKS,
        "-Dorg.gradle.jvmargs=-Xmx2304m", "-p", "packages/sample", "verifyAll")


def renames():
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    api = home / "caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api"
    nodes = ROOT / "packages/sample/.multiver/nodes"
    defaults = ROOT / "packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/minecraft.properties"
    versions = dict(line.split("=", 1) for line in defaults.read_text(encoding="utf-8").splitlines()
                    if line and not line.startswith("#"))

    def minecraft(version, artifact=None):
        loader = versions[f"{version}.forgeLoader"]
        _, module, release = versions[f"{version}.forgeModule"].split(":")
        return nodes / f"{version}-{loader}/build/moddev/artifacts/{artifact or module}-{release}.jar"

    def fabric(version):
        release = versions[f"{version}.fabricApi"]
        return unique(api, f"{release}/*/fabric-api-{release}.jar")

    run(sys.executable, "-B", ROOT / "scripts/check_renames.py",
        minecraft("1.18.2"), minecraft("1.19.2"), minecraft("1.20.1"), minecraft("1.21.1"),
        minecraft("26.4.1", "minecraft-patched"),
        fabric("1.21.1"), fabric("26.4.1"))


def e2e():
    run("sudo", "apt-get", "update", "-qq")
    run("sudo", "apt-get", "install", "-y", "mesa-vulkan-drivers", "xvfb", "xauth")
    icd = unique(Path("/usr/share/vulkan/icd.d"), "lvp_icd*.json")
    run(RUNNER / WRAPPER, *FLAGS, ":packages:fabric:assemble", ":packages:runner-cli:runnerJar",
        cwd=RUNNER)
    runner = unique(RUNNER / "packages/runner-cli/build/libs", "runner-cli-*-all.jar")
    env = os.environ.copy()
    env["JAVA_TOOL_OPTIONS"] = (env.get("JAVA_TOOL_OPTIONS", "")
                                + " -Drenderpearl.vulkan.allowcpudevice=true").strip()
    env.update(SDL_VIDEODRIVER="x11", VK_DRIVER_FILES=str(icd))
    run("xvfb-run", "-a", ROOT / WRAPPER, *FLAGS, "-p", "packages/sample", "mcE2e", JDKS,
        "-PmcE2e.node=26.4.1-fabric", f"-PmcE2e.repoRoot={RUNNER}",
        f"-PmcE2e.runnerJar={runner}",
        f"-PmcE2e.scenario={RUNNER}/packages/scenario/examples/title-screen.json", env=env)


def main():
    phases = {"verify": verify, "renames": renames, "e2e": e2e}
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", nargs="?", choices=phases, help="default: run all phases in order")
    args = parser.parse_args()
    selected = [phases[args.phase]] if args.phase else phases.values()
    for phase in selected:
        phase()


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
