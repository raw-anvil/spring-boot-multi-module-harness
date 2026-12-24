"""Run the example in a disposable workspace with the template's build and checks."""

import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def create(destination):
    excluded = shutil.ignore_patterns(".git", ".gradle", ".kotlin", "build", ".idea", ".env", "__pycache__")

    def ignore(folder, names):
        path = Path(folder)
        if path.parent == ROOT and path.name.startswith("spring-harness-"):
            return {"src"}
        if path == ROOT / "docs":
            return {"domain"}
        return excluded(folder, names)

    project = shutil.copytree(ROOT, destination, ignore=ignore)
    api = Path("spring-harness-api/src")
    package = Path("com/rawanvil/harness")
    for source in (
        api / "main/java" / package / "Application.java",
        api / "main/resources/application.yml",
        api / "test/java" / package / "architecture/ArchitectureTest.java",
        api / "integrationTest/java" / package / "ApplicationIntegrationTest.java",
    ):
        (project / source).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / source, project / source)
    overlay = project / "example"
    for name in ("spring-harness-api", "spring-harness-domain", "spring-harness-application",
                 "spring-harness-storage-db", "docs", "scripts"):
        shutil.copytree(overlay / name, project / name, dirs_exist_ok=True)
    return project


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["check", "verify", "run"])
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        project = create(Path(tmp) / "project")
        commands = {
            "check": ["./gradlew", "check", "--max-workers=2"],
            "verify": ["./scripts/verify.sh"],
            "run": ["./gradlew", ":spring-harness-api:bootRun", "--args=--spring.profiles.active=local"],
        }
        subprocess.run(commands[args.command], cwd=project, check=True)
