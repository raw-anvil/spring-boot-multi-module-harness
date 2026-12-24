"""Keep each mutation isolated, but share compiler, JVM and MySQL startup."""
from pathlib import Path
import re
import os
import subprocess

fixtures = Path(__file__).resolve().parent / "fixtures"
lane = os.environ.get("HARNESS_LANE")
lanes = ("db", "rules", "build", "architecture")


def owns(task):
    if "integrationTest" in task:
        return lane == "db"
    if task == ":spring-harness-api:test" or "verifyTestExecution" in task:
        return lane == "architecture"
    if task in ("hook", "modulesCheck", "fastCheck") or task.endswith("typedCheck"):
        return lane == "build"
    return lane == "rules"


pending = {"arch": [], "db": [], "ddl": []}


def enqueue(task, files, diagnostic, confirm):
    if "integrationTest" in task and all(p.suffix == ".yml" for p in files):
        group = "ddl"
    elif task == ":spring-harness-api:test":
        group = "arch"
    elif task.startswith(":spring-harness-api:integrationTest") and all(p.suffix == ".sql" for p in files):
        group = "db"
    else:
        return False
    if any(p.exists() and p.read_text() == value for p, value in files.items()):
        raise RuntimeError("No mutation for " + diagnostic)
    pending[group].append((files, diagnostic, confirm))
    return True


def prepare_arch(root, directory, files):
    sources = directory / "src"
    sources.mkdir()
    originals = {
        p.resolve(): p.read_text()
        for role in ("api", "application", "domain", "storage-db")
        for p in (root / f"spring-harness-{role}/src/main/java").rglob("*.java")
    }
    originals.update({p.resolve(): body for p, body in files.items()})
    for source, body in originals.items():
        package = re.search(r"package ([\w.]+);", body)[1]
        target = sources / package / source.name
        target.parent.mkdir(exist_ok=True)
        target.write_text(body)


def prepare_db(directory, files):
    [(source, body)] = files.items()
    sql = body.removeprefix(source.read_text()).strip()
    match = re.fullmatch(r"CREATE TABLE (\w+) \(.*\);", sql)
    if not match:
        raise ValueError(sql)
    (directory / "table").write_text(match[1])
    (directory / "sql").write_text(sql)


def flush(root, group):
    if not pending[group]:
        return
    api = root / "spring-harness-api"
    base = api / "regression" / group
    for i, (files, message, _) in enumerate(pending[group]):
        directory = base / str(i)
        directory.mkdir(parents=True)
        (directory / "expected").write_text(message)
        if group == "arch":
            prepare_arch(root, directory, files)
        else:
            prepare_db(directory, files)
    if group == "arch":
        path = next(api.glob("src/test/**/ArchitectureTest.java")).with_name("ArchitectureProbe.java")
        path.write_text((fixtures / path.name).read_text())
        with (api / "build.gradle.kts").open("a") as build:
            build.write('\ntasks.test { systemProperty("fixtureClasspath", classpath.asPath) }\n')
        task, selector = "test", "*ArchitectureProbe"
    else:
        path = next(api.glob("src/integrationTest/**/PartnerApiIntegrationTest.java"))
        source = path.read_text().replace(
            "DB.start();", 'DB.withTmpFs(java.util.Map.of("/var/lib/mysql", "rw")); DB.start();'
        )
        path.write_text(source.rstrip()[:-1] + (fixtures / "schema.txt").read_text() + "}\n")
        [(changes, expected, confirm_ddl)] = pending["ddl"]
        (api / "regression/application.yml").write_text(next(iter(changes.values())))
        (api / "regression/expected").write_text(expected)
        task, selector = "integrationTest", "*PartnerApiIntegrationTest.isolated*"
    subprocess.run(
        ["./gradlew", ":spring-harness-api:" + task, "--tests", selector, "--console=plain"],
        cwd=root,
        check=True,
        timeout=300,
    )
    if group == "db":
        if not (api / "regression/passed").is_file():
            raise RuntimeError("Missing ddl-auto diagnostic")
        confirm_ddl()
    for i, (_, message, confirm) in enumerate(pending[group]):
        if not (base / str(i) / "passed").is_file():
            raise RuntimeError("Missing diagnostic: " + message)
        confirm()
