import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = re.compile(r"spring-harness-domain/src/main/java/com/rawanvil/harness/([a-z][a-z0-9]*)/.*\.java$")


def changed(base=None):
    if base:
        if not re.fullmatch("[a-f0-9]{40}", base):
            raise ValueError("Expected a PR base commit SHA")
        command = ["git", "diff", "--name-only", "--no-renames", "-z", base, "HEAD"]
        offset = 0
    else:
        command = ["git", "status", "--porcelain=v1", "-z", "-uall", "--no-renames"]
        offset = 3
    paths = subprocess.check_output(command, cwd=ROOT)
    return {os.fsdecode(item[offset:]) for item in paths.split(b"\0") if item}


def reminders(paths):
    features = {match[1] for path in paths if (match := DOMAIN.fullmatch(path))}
    result = []
    for feature in sorted(features):
        doc = f"docs/domain/{feature}.md"
        if doc not in paths or not (ROOT / doc).is_file():
            result.append(f"업무 규칙이 바뀌었으면 {doc}를 고치고, 아니면 고치지 않은 이유를 답변에 적으세요.")
    return result


if __name__ == "__main__":
    for message in reminders(changed(sys.argv[1])):
        print("::warning::" + message)
