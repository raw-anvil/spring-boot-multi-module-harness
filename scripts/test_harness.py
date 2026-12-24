import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

import catalog
import check

ROOT = catalog.ROOT


class Contracts(unittest.TestCase):
    def test_catalog(self):
        rows = catalog.load()
        expected = json.loads((ROOT / "scripts/expected.json").read_text())
        self.assertEqual(93, len(rows))
        for rule_id, row in rows.items():
            with self.subTest(rule=rule_id):
                without = rows.copy()
                del without[rule_id]
                with self.assertRaises(ValueError):
                    catalog.validate(without, expected, {})
                with self.assertRaises(ValueError):
                    catalog.validate({**rows, rule_id: dict(row, diagnostic="other")}, expected, rows)
                if row["check"] != "Stop":
                    diagnostic = "injected Clock" if row["case"] == "ref" else row["diagnostic"]
                    issues = check.diagnose(diagnostic, rows)
                    self.assertTrue(any(rule_id in [i["id"], *i.get("related", [])] for i in issues))

    def test_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            (folder / "server.log").write_text('{"message":"private","requestId":"one","password":"private"}')
            (folder / "body").write_text("private")
            result = subprocess.run(
                ["python3", str(ROOT / "scripts/diagnostics.py"), tmp, "storage", "500", "2"],
                cwd=folder,
                check=True,
                capture_output=True,
                text=True,
            )
            data = (folder / "build/reports/harness/verify-failure.json").read_text()
            self.assertNotIn("private", data + result.stderr)
            self.assertEqual(2, json.loads(data)["partnerRows"])
            self.assertEqual("one", json.loads(data)["events"][0]["requestId"])

    def test_agents(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = shutil.copytree(
                ROOT,
                Path(tmp) / "project with spaces",
                ignore=shutil.ignore_patterns(
                    ".gradle", ".git", ".kotlin", "build", "__pycache__", ".env", ".idea"
                ),
            )
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            subprocess.run(
                [
                    "git",
                    "-c",
                    "user.name=fixture",
                    "-c",
                    "user.email=test@example.invalid",
                    "commit",
                    "-qm",
                    "fixture",
                ],
                cwd=root,
                check=True,
            )
            boundary = next(root.glob("*/src/main/**/PartnerEntity.java")).with_name("ValidBoundary.java")
            positive = (root / "scripts/fixtures/ValidBoundary.java").read_text()
            report = root / "build/reports/harness/check.json"
            for config in (".codex/hooks.json", ".claude/settings.json"):
                hook = json.loads((root / config).read_text())["hooks"]["Stop"][0]["hooks"][0]
                env = os.environ.copy()
                env.pop("CLAUDE_PROJECT_DIR", None)
                if config.startswith(".claude"):
                    env["CLAUDE_PROJECT_DIR"] = str(root)

                def stop(code, retry=False):
                    result = subprocess.run(
                        ["bash", "-c", hook["command"]],
                        cwd=root / "scripts",
                        input=json.dumps({"hook_event_name": "Stop", "stop_hook_active": retry}),
                        env=env,
                        capture_output=True,
                        text=True,
                        timeout=hook["timeout"],
                    )
                    self.assertEqual(code, result.returncode, result.stderr[-2400:])
                    return result.stderr

                with self.subTest(agent=config):
                    boundary.write_text(positive)
                    stop(0)
                    self.assertTrue(json.loads(report.read_text())["passed"])
                    boundary.write_text(positive + "// TODO\n")
                    self.assertIn("WHY:", stop(2))
                    self.assertFalse(json.loads(report.read_text())["passed"])
                    report.unlink()
                    stop(0, True)
                    self.assertFalse(report.exists())
                    boundary.unlink()
                    stop(0)
                    self.assertFalse(report.exists())
                    self.check_docs(root, report, stop)
            for name in (
                "migration.sql",
                "settings.yml",
                "tools.py",
                "build.gradle.kts",
                "rules.tsv",
                "lib.xml",
            ):
                file = root / name
                original = file.read_bytes() if file.exists() else None
                file.write_bytes((original or b"") + b"\n")
                result = subprocess.run(
                    ["python3", "-c", "import check; assert check.changed()"],
                    cwd=root,
                    env={**os.environ, "PYTHONPATH": str(root / "scripts")},
                )
                self.assertEqual(0, result.returncode, name)
                if original is None:
                    file.unlink()
                else:
                    file.write_bytes(original)

    def check_docs(self, root, report, stop):
        doc = root / "docs/domain/partner.md"
        page = doc.read_text()
        agents = root / "AGENTS.md"
        guide = agents.read_text()
        agents.write_text(guide + "\n[broken](missing.md)\n")
        doc.write_text(
            page + "\n관련 코드는 `AbsentType`, `Partner.roundTrip`이다.\n\n[missing](../absent.md#section)\n"
        )
        errors = stop(2)
        self.assertEqual("docsCheck", json.loads(report.read_text())["task"])
        for missing in (
            "AGENTS.md",
            "missing.md",
            "docs/domain/partner.md",
            "../absent.md",
            "AbsentType",
            "Partner.roundTrip",
        ):
            self.assertIn(missing, errors)
        agents.write_text(guide)
        doc.write_text(page + "\n[ok](../../AGENTS.md#top) [web](https://example.org) `[text](missing)`\n")
        stop(0)
        doc.write_text(page)
        domain = next(root.glob("*-domain/src/main/**/Partner.java"))
        code = domain.read_text()
        reminder = "업무 규칙이 바뀌었으면 docs/domain/partner.md를 고치고, 아니면 고치지 않은 이유를 답변에 적으세요."
        domain.write_text(code + "\n")
        self.assertEqual(1, stop(2).count(reminder))
        self.assertTrue(json.loads(report.read_text())["passed"])
        stop(0, True)
        domain.write_text(code + "// FIXME\n")
        agents.write_text(guide + "\n[bad](missing-with-code.md)\n")
        combined = stop(2)
        self.assertEqual("fastCheck", json.loads(report.read_text())["task"])
        agents.write_text(guide)
        self.assertIn("missing-with-code.md", combined)
        self.assertIn("WHY:", combined)
        self.assertEqual(1, combined.count(reminder))
        domain.write_text(code + "\n")
        doc.write_text(page + "\n")
        stop(0)
        domain.write_text(code)
        doc.write_text(page)


if __name__ == "__main__":
    unittest.main()
