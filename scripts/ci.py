import argparse
import os
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNNER = ROOT / "build/mc-e2e"
WRAPPER = "gradlew.bat" if os.name == "nt" else "gradlew"
FLAGS = ("--no-daemon", "--max-workers=2")
JDKS = ("-Dorg.gradle.java.installations.fromEnv=JAVA_HOME_8_X64,JAVA_HOME_16_X64,"
        "JAVA_HOME_17_X64,JAVA_HOME_21_X64,JAVA_HOME")


def timed(phase, *args):
    start = time.monotonic()
    try:
        return phase(*args)
    finally:
        elapsed = time.monotonic() - start
        print(f"CI timing: {phase.__name__} {elapsed:.1f}s", flush=True)


def run(*command, cwd=ROOT, env=None):
    print("+", *command, flush=True)
    subprocess.run(command, cwd=cwd, env=env, check=True)


def unique(directory, pattern):
    files = sorted(directory.glob(pattern))
    if len(files) != 1:
        raise SystemExit(f"Expected one {directory / pattern}, found {files}")
    return files[0]


def verify():
    run(ROOT / WRAPPER, *FLAGS, "-p", "packages/forge-launchwrapper-1.12-mixin", "assemble")
    run(ROOT / WRAPPER, *FLAGS, "-p", "packages/forge-modlauncher-2.1.5-mixin", "assemble")
    run(ROOT / WRAPPER, *FLAGS, "--parallel", "--no-build-cache", "--warning-mode=fail", JDKS,
        "-Dorg.gradle.jvmargs=-Xmx2304m", "-p", "packages/sample", "verifyAll")


def renames():
    run(sys.executable, "-B", ROOT / "scripts/renames/check.py")


def install_rendering_tools():
    apt = ("sudo", "timeout", "--kill-after=15s", "180s", "apt-get",
           "-o", "Acquire::Retries=0", "-o", "Acquire::http::Timeout=30", "-o", "Acquire::https::Timeout=30")
    run(*apt, "update", "--error-on=any")
    run(*apt, "install", "-y", "mesa-vulkan-drivers", "xvfb", "xauth")
    return unique(Path("/usr/share/vulkan/icd.d"), "lvp_icd*.json")


def build_runner():
    run(RUNNER / WRAPPER, *FLAGS, JDKS, ":packages:fabric:assemble", ":packages:runner-cli:runnerJar",
        cwd=RUNNER, env=dict(os.environ, ORG_GRADLE_PROJECT_multiverRoot=str(ROOT)))
    return unique(RUNNER / "build/packages/runner-cli/libs", "runner-cli-*-all.jar")


def launch(icd, runner):
    env = os.environ.copy()
    env["JAVA_TOOL_OPTIONS"] = (env.get("JAVA_TOOL_OPTIONS", "")
                                + " -Drenderpearl.vulkan.allowcpudevice=true").strip()
    env.update(SDL_VIDEODRIVER="x11", VK_DRIVER_FILES=str(icd))
    run("xvfb-run", "-a", ROOT / WRAPPER, *FLAGS, "-p", "packages/sample", "mcE2e", JDKS,
        "-PmcE2e.node=26.4.1-fabric", f"-PmcE2e.repoRoot={RUNNER}",
        f"-PmcE2e.runnerJar={runner}",
        f"-PmcE2e.scenario={RUNNER}/packages/scenario/cases/smoke/title-screen.json", env=env)


def e2e():
    launch(install_rendering_tools(), build_runner())


def verify_ci():
    with ThreadPoolExecutor(max_workers=1) as background:
        tools = background.submit(timed, install_rendering_tools)
        timed(verify)
        icd = tools.result()
        checks = background.submit(timed, renames)
        runner = timed(build_runner)
        checks.result()
        timed(launch, icd, runner)


def main():
    phases = {"verify": verify, "renames": renames, "e2e": e2e}
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", nargs="?", choices=phases, help="default: run all phases")
    args = parser.parse_args()
    timed(phases[args.phase] if args.phase else verify_ci)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
