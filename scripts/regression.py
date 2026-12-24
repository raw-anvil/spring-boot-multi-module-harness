"""Exercise enforcement in a temporary project. Require the intended diagnostic."""
from pathlib import Path
from tempfile import TemporaryDirectory
import sys
import os
import json
import time
from concurrent.futures import ThreadPoolExecutor

sys.dont_write_bytecode = True
import catalog
import original_cases
import batches
import shutil
import subprocess

root = Path(__file__).resolve().parents[1]


def check(folder, task, diagnostic=None):
    result = subprocess.run(
        ["./gradlew", task, "--console=plain"],
        cwd=folder,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        timeout=300,
    )
    if diagnostic is None:
        valid = result.returncode == 0
    else:
        valid = result.returncode != 0 and diagnostic in result.stdout
    if not valid:
        raise RuntimeError(f"Expected {diagnostic or 'success'}\n{result.stdout[-5000:]}")
    print("PASS", diagnostic or "baseline", flush=True)


def run(folder):
    seen = set()

    def find(name):
        return next(folder.glob(f"*/src/**/{name}.java"))

    def probe(path, content, task, message):
        if not batches.owns(task):
            return
        catalog.contract(original_cases.contracts, message, message)
        before = path.read_bytes() if path.exists() else None
        try:

            def confirm():
                if message in seen:
                    raise RuntimeError(message)
                seen.add(message)
                print("PASS", message, flush=True)

            if batches.enqueue(task, {path: content}, message, confirm):
                return
            path.write_text(content)
            if before == content.encode() or message in seen:
                raise RuntimeError(f"Duplicate or unchanged case: {message}")
            check(folder, task, message)
            seen.add(message)
        finally:
            if before is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(before)

    def query(name, method, task, message):
        source = find("GetPartnerUseCase")
        content = source.read_text().splitlines()[0] + f"\nclass {name} {{\n{method}\n}}\n"
        probe(source.with_name(name + ".java"), content, task, message)

    if batches.owns("fastCheck"):
        check(folder, "fastCheck")
    app = ":spring-harness-application:"
    arch = ":spring-harness-api:test"
    query(
        "Lookup",
        "void f(com.rawanvil.harness.partner.domain.PartnerRepository repo) { repo.save(null); }",
        arch,
        "Query must use a Reader",
    )
    query("Lookup", "void f() { var value = java.util.Optional.of(1); }", app + "typedCheck", "Optional only")
    query(
        "Lookup",
        "long f(java.util.stream.Stream<String> s) { return s.distinct().sorted().limit(3).skip(1).count(); }",
        app + "typedCheck",
        "four operations",
    )
    query("Lookup", "void f() { java.time.Instant.now(java.time.Clock.systemUTC()); }", arch, "Inject Clock")
    query(
        "ApiExceptionHandler",
        "void f() { try {} catch (Exception e) {} }",
        app + "sourcesCheck",
        "specific exception",
    )
    query(
        "FindPartnerUseCase",
        """public void run(GetPartnerUseCase other, GetPartnerQuery q) {
        java.util.stream.Stream.of(q).map(other::execute).findFirst();
    }""",
        arch,
        "via reference",
    )
    controller = find("PartnerController")
    probe(
        controller.with_name("PartnerEndpoint.java"),
        """package com.rawanvil.harness.partner.presentation;
@org.springframework.stereotype.Controller
class PartnerEndpoint {
    @org.springframework.web.bind.annotation.GetMapping("/probe")
    @org.springframework.web.bind.annotation.ResponseBody
    String probe() { return "no use case"; }
}
""",
        arch,
        "Name HTTP endpoints Controller",
    )
    probe(
        controller,
        controller.read_text().replace('@Profile("local")', '@Profile("default")'),
        arch,
        "Require local profile",
    )
    test = find("RegisterPartnerUseCaseTest")
    probe(
        test,
        test.read_text().replace("@Test", "@org.junit.jupiter.api.Disabled @Test"),
        app + "verifyTestExecution",
        "Run all tests",
    )
    pkg = test.read_text().splitlines()[0]
    probe(
        test,
        pkg + '\nclass RegisterPartnerUseCaseTest { String text = "@Test"; }',
        app + "verifyTestExecution",
        "No executed JUnit test",
    )
    probe(
        test,
        pkg + "\nclass RegisterPartnerUseCaseTest { @org.junit.jupiter.api.Test void empty() {} }",
        app + "sourcesCheck",
        "nonempty test",
    )
    build = folder / "spring-harness-application/build.gradle.kts"
    probe(
        build,
        build.read_text() + '\ndependencies { runtimeOnly(project(":spring-harness-storage-db")) }\n',
        "modulesCheck",
        "Runtime boundary",
    )
    migration = next(folder.glob("*/src/main/resources/db/migration/V1__*.sql"))
    probe(
        migration,
        migration.read_text()
        + """
CREATE TABLE invoice (total_krw DOUBLE, created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL);
""",
        ":spring-harness-api:integrationTest",
        "integer KRW",
    )

    return seen


def worker(report):
    with TemporaryDirectory() as tmp:
        folder = shutil.copytree(
            root,
            Path(tmp) / "fixture",
            ignore=shutil.ignore_patterns(
                ".git", ".gradle", ".kotlin", "build", ".idea", ".env", "__pycache__"
            ),
        )
        with (folder / "gradle.properties").open("a") as props:
            props.write("\norg.gradle.workers.max=3\norg.gradle.caching=true\n")
        with (folder / "build-logic/src/main/kotlin/harness.java.gradle.kts").open("a") as plugin:
            plugin.write(
                """
tasks.configureEach {
    if (this !is JavaCompile) {
        outputs.doNotCacheIf("Always execute regression verification") { true }
    }
}
"""
            )
        review = run(folder)
        original = original_cases.verify(folder)
        report.write_text(json.dumps([sorted(original), sorted(review)]))


def lane_home(lane):
    base = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")).resolve()
    home = root / ".gradle" / "regression" / lane
    home.mkdir(exist_ok=True, parents=True)
    for item in ("wrapper", "jdks", "init.d", "init.gradle", "init.gradle.kts", "gradle.properties"):
        source = base / item
        link = home / item
        if link.is_symlink():
            if Path(os.readlink(link)) != source:
                raise RuntimeError(f"Gradle home changed. Remove the stale symlink: {link}")
        elif source.exists() and not link.exists():
            try:
                link.symlink_to(source, target_is_directory=source.is_dir())
            except FileExistsError:
                if not link.is_symlink() or Path(os.readlink(link)) != source:
                    raise
    return home


def main():
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("--lane", choices=batches.lanes)
    lane_name = parser.parse_args().lane
    selected = [lane_name] if lane_name else batches.lanes
    expected = json.loads(Path(__file__).with_name("expected.json").read_text())
    if set(expected) != set(batches.lanes):
        raise RuntimeError("Regression lane mismatch")
    for index, count in enumerate((80, 13)):
        labels = [label for groups in expected.values() for label in groups[index]]
        if len(labels) != count or len(set(labels)) != count:
            raise RuntimeError(f"Expected {count} distinct cases")
    start = time.monotonic()
    with TemporaryDirectory() as tmp:

        def execute(lane):
            report = Path(tmp) / lane
            started = time.monotonic()
            env = os.environ.copy()
            if len(selected) > 1 and lane != "build":
                env["GRADLE_USER_HOME"] = str(lane_home(lane))
            subprocess.run(
                [sys.executable, __file__, "--worker", str(report)],
                env={
                    **env,
                    "HARNESS_LANE": lane,
                    "JAVA_TOOL_OPTIONS": os.environ.get("JAVA_TOOL_OPTIONS", "")
                    + " -XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3",
                },
                check=True,
            )
            print(f"{lane}: {time.monotonic()-started:.2f}s", flush=True)
            actual = json.loads(report.read_text())
            if actual != expected[lane]:
                raise RuntimeError(f"{lane} expected {expected[lane]}, got {actual}")
            for label in sum(actual, []):
                entry = original_cases.contracts[label]
                print(f"VERIFIED [{entry['id']}] {entry['check']} / {label}")

        with ThreadPoolExecutor(max_workers=len(selected)) as pool:
            list(pool.map(execute, selected))
        if not lane_name:
            print("Regression passed: 80 original + 13 review = 93/93")
        print(f"Wall time: {time.monotonic()-start:.2f}s")


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "--worker" and batches.lane in batches.lanes:
        worker(Path(sys.argv[2]))
    else:
        main()
