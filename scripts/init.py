"""Initialize a clean Git checkout generated from the Spring harness template."""

import argparse
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
PROJECT = "spring-harness"
PACKAGE = "com.rawanvil.harness"
ROLES = ("api", "application", "domain", "storage-db")
RESERVED = set(
    """
abstract assert boolean break byte case catch char class const continue default do double
else enum extends final finally float for goto if implements import instanceof int interface
long native new package private protected public return short static strictfp super switch
synchronized this throw throws transient try void volatile while true false null common util core
""".split()
)


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT).decode()


def validate(project, package):
    if not re.fullmatch(r"[a-z][a-z0-9]*(?:-[a-z0-9]+)*", project):
        raise ValueError("Use a lowercase project name such as order-service.")
    if len(package) > 61 or not re.fullmatch(r"[a-z][a-z0-9]*(?:\.[a-z][a-z0-9]*)*", package):
        raise ValueError("Use lowercase Java package segments, up to 61 characters in total.")
    if RESERVED.intersection(package.split(".")) or package.split(".")[0] == "java":
        raise ValueError("Remove Java keywords, java.*, common, util and core from the package.")
    if (project, package) == (PROJECT, PACKAGE):
        raise ValueError("Choose a new project or package name.")


def owner():
    if "origin" not in git("remote").splitlines():
        return None
    url = git("remote", "get-url", "origin").strip().removesuffix(".git")
    match = re.search(r"github\.com[:/]([a-z0-9-]+)/([^/]+)$", url, re.I)
    if not match:
        return None
    if match[1].lower() == "raw-anvil" and match[2].lower() == PROJECT:
        raise ValueError("Run this in a new repository created with Use this template.")
    return match[1]


def plan(project, package):
    validate(project, package)
    if git("status", "--porcelain", "--untracked-files=all"):
        raise ValueError("Commit or stash local changes before initialization.")
    account = owner()
    for role in ROLES:
        module = ROOT / f"{PROJECT}-{role}"
        target = ROOT / f"{project}-{role}"
        if not module.is_dir() or (module != target and os.path.lexists(target)):
            raise ValueError(f"Missing template module or occupied target: {target.name}")
    for name in git("ls-files", "-z").split("\0"):
        if not name:
            continue
        src = ROOT / name
        if src.is_symlink() or not src.is_file():
            raise ValueError(f"Expected a regular file: {name}")
        if name in {"scripts/init.py", "scripts/test_init.py"} or (
            name == ".github/CODEOWNERS" and not account
        ):
            yield src, None, None
            continue
        path = name.replace(PROJECT + "-", project + "-", 1) if name.startswith((PROJECT + "-", "example/" + PROJECT + "-")) else name
        path = path.replace(
            "/java/" + PACKAGE.replace(".", "/") + "/", "/java/" + package.replace(".", "/") + "/"
        )
        dst = ROOT / path
        if dst != src and os.path.lexists(dst):
            raise ValueError(f"Occupied target: {path}")
        if src.suffix not in {".java", ".kts", ".py", ".sh", ".md"} and name != ".github/CODEOWNERS":
            if src != dst:
                yield src, dst, src.read_bytes()
            continue
        original = src.read_bytes().decode()
        text = original
        if name == "README.md":
            text = re.sub(r"<!-- template:start -->.*?<!-- template:end -->\n+", "", text, flags=re.S)
        if name == ".github/CODEOWNERS":
            text = text.replace("@raw-anvil", "@" + account)
        text = text.replace(PROJECT, project).replace(PACKAGE, package)
        text = text.replace(PACKAGE.replace(".", "/"), package.replace(".", "/"))
        text = text.replace("harness.jar", project + ".jar").replace("# Spring Harness", "# " + project)
        if text != original or dst != src:
            yield src, dst, text.encode()


def initialize(project, package):
    changes = list(plan(project, package))
    for src, dst, data in changes:
        if dst is None:
            continue
        dst.parent.mkdir(parents=True, exist_ok=True)
        if dst == src:
            src.write_bytes(data)
        else:
            with dst.open("xb") as stream:
                stream.write(data)
            dst.chmod(src.stat().st_mode)
    for src, dst, _ in changes:
        if src != dst:
            src.unlink()
            for folder in src.parents:
                if folder == ROOT:
                    break
                try:
                    folder.rmdir()
                except OSError:
                    break
    print(f"Ready: {project} ({package}). Run ./gradlew check and ./scripts/verify.sh")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("package")
    args = parser.parse_args()
    try:
        initialize(args.project, args.package)
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
