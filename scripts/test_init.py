import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class TemplateTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name) / "new service"
        subprocess.run(["git", "checkout-index", "-a", f"--prefix={self.root}/"], cwd=ROOT, check=True)
        self.git("init", "-q")
        self.git("add", ".")
        self.git(
            "-c", "user.name=fixture", "-c", "user.email=test@example.invalid", "commit", "-qm", "template"
        )
        self.git("remote", "add", "origin", "git@github.com:example/crm.git")

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True)

    def initialize(self, project, package, code=0):
        result = subprocess.run(
            [sys.executable, "scripts/init.py", project, package],
            cwd=self.root,
            capture_output=True,
            text=True,
        )
        self.assertEqual(code, result.returncode, result.stderr)

    def test_example_is_isolated_after_init(self):
        self.initialize("crm", "io.example.customer.app")
        self.assertFalse(list(self.root.glob("crm-*/src/**/*Partner*.java")))
        self.assertFalse(list(self.root.glob("crm-*/src/**/V*.sql")))
        migration = self.root / "crm-storage-db/src/main/resources/db/migration/V1__first.sql"
        migration.parent.mkdir(parents=True, exist_ok=True)
        migration.write_text("SELECT 1;")
        subprocess.run(
            [sys.executable, "-c", "import sample; sample.create(sample.ROOT.parent / 'fixture')"],
            cwd=self.root / "scripts",
            check=True,
        )
        fixture = self.root.parent / "fixture"
        self.assertFalse((fixture / migration.relative_to(self.root)).exists())
        self.assertTrue(migration.exists())
        self.assertEqual(1, len(list(fixture.glob("crm-*/src/**/PartnerController.java"))))
        self.assertEqual(1, len(list(fixture.glob("crm-*/src/**/V1__create_partner.sql"))))

    def test_move_every_module_file(self):
        files = self.git("ls-files").splitlines()
        self.initialize("crm", "io.example.customer.app")
        for name in files:
            if not name.startswith(("spring-harness-", "example/spring-harness-")):
                continue
            path = name.replace("spring-harness-", "crm-", 1).replace(
                "com/rawanvil/harness", "io/example/customer/app"
            )
            self.assertFalse((self.root / name).exists())
            self.assertTrue((self.root / path).is_file(), path)
            if "/resources/" in name:
                self.assertEqual((ROOT / name).read_bytes(), (self.root / path).read_bytes())
        self.assertIn("@example", (self.root / ".github/CODEOWNERS").read_text())
        self.assertFalse((self.root / "scripts/init.py").exists())
        self.git("add", "-A")
        self.assertFalse(self.git("ls-files", "spring-harness-*"))
        for path in self.git("ls-files").splitlines():
            data = (self.root / path).read_bytes()
            for token in (b"spring-harness", b"com.rawanvil.harness", b"com/rawanvil/harness", b"@raw-anvil"):
                self.assertNotIn(token, data, path)

    def test_invalid_input_and_local_changes(self):
        self.initialize("../oops", "io.example", 2)
        self.initialize("crm", "com.class.crm", 2)
        self.assertEqual("", self.git("status", "--porcelain"))
        (self.root / "scratch").write_text("keep")
        self.initialize("crm", "io.example", 2)
        self.assertEqual("?? scratch\n", self.git("status", "--porcelain"))

    def test_protect_template_origin(self):
        self.git("remote", "set-url", "origin", "https://github.com/raw-anvil/spring-harness.git")
        self.initialize("crm", "io.example", 2)
        self.assertEqual("", self.git("status", "--porcelain"))


if __name__ == "__main__":
    unittest.main()
