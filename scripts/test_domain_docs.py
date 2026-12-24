from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import domain_docs


class DomainDocsTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.script = self.root / "scripts/domain_docs.py"
        self.script.parent.mkdir()
        shutil.copyfile(domain_docs.__file__, self.script)
        self.main = self.root / "spring-harness-domain/src/main/java/com/rawanvil/harness"
        self.doc = self.root / "docs/domain/partner.md"
        self.doc.parent.mkdir(parents=True)
        self.doc.write_text("before")
        self.git("init", "-q")
        self.base = self.commit()

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True).strip()

    def commit(self):
        self.git("add", ".")
        self.git(
            "-c", "user.name=fixture", "-c", "user.email=test@example.invalid", "commit", "-qm", "fixture"
        )
        return self.git("rev-parse", "HEAD")

    def ci(self):
        return subprocess.check_output(
            [sys.executable, str(self.script), self.base], cwd=self.root, text=True
        )

    def local(self):
        with patch.object(domain_docs, "ROOT", self.root):
            return domain_docs.reminders(domain_docs.changed())

    def test_missing_document_and_multiple_features(self):
        for name in ("partner/domain/One.java", "partner/domain/Two.java", "orders/domain/Other.java"):
            path = self.main / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.touch()
        self.assertEqual(2, len(self.local()))
        self.git("add", ".")
        self.assertEqual(2, len(self.local()))
        self.commit()
        warnings = self.ci()
        self.assertEqual(2, warnings.count("::warning::"))
        self.assertEqual(1, warnings.count("partner.md"))
        self.assertIn("orders.md", warnings)
        self.doc.write_text("after")
        self.commit()
        self.assertNotIn("partner.md", self.ci())
        self.doc.unlink()
        self.commit()
        self.assertIn("partner.md", self.ci())

    def test_only_production_domain_java(self):
        for name in (
            "spring-harness-domain/src/test/java/com/rawanvil/harness/partner/domain/OneTest.java",
            "spring-harness-api/src/main/java/com/rawanvil/harness/partner/presentation/One.java",
            "spring-harness-domain/src/main/resources/application.yml",
        ):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.touch()
        self.assertFalse(self.local())
        self.commit()
        self.assertEqual("", self.ci())


if __name__ == "__main__":
    unittest.main()
