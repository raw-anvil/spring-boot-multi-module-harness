import argparse
import json
import os
import subprocess
import sys

from catalog import ROOT, load
from domain_docs import changed, reminders


def diagnose(output, rows, task="fastCheck"):
    found = {}
    for line in output.splitlines():
        if any(
            message in line
            for message in ("missing local file:", "invalid local path:", "missing Java declaration:")
        ):
            found[line] = dict(
                id="DOC-001", check="docsCheck", detail=line.strip(), fix="문서 링크 또는 관련 코드의 선언 이름을 수정하세요."
            )
            continue
        for rid, rule in rows.items():
            if rule["case"] == "ref" and "injected Clock" not in line:
                continue
            if rule["diagnostic"] in line and rule["check"] != "Stop":
                key = (line, rule["fix"])
                issue = found.setdefault(
                    key,
                    dict(id=rid, related=[], check=rule["check"], detail=line.strip()[:500], fix=rule["fix"]),
                )
                if rid != issue["id"] and rid not in issue["related"]:
                    issue["related"].append(rid)
    return list(found.values()) or [
        dict(id="HARNESS-001", check=task, detail=output[-1600:], fix="첫 실패 작업과 원인 로그를 확인한 뒤 다시 실행하세요.")
    ]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--stop", action="store_true")
    args = parser.parse_args()
    os.chdir(ROOT)
    task = "fastCheck"
    warnings = []
    if args.stop:
        if json.load(sys.stdin).get("stop_hook_active") is True:
            return
        paths = changed()
        if not paths:
            return
        if all(path.lower().endswith(".md") for path in paths):
            task = "docsCheck"
        warnings = reminders(paths)
    rows = load(
        "HEAD"
        if (ROOT / ".git").exists()
        and subprocess.run(
            ["git", "rev-parse", "--verify", "--quiet", "HEAD"], stdout=subprocess.DEVNULL
        ).returncode
        == 0
        else None
    )
    result = subprocess.run(
        ["./gradlew", task, "--console=plain", "--continue"],
        timeout=270,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    issues = diagnose(result.stdout, rows, task) if result.returncode else []
    target = ROOT / "build/reports/harness/check.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(
        json.dumps(
            dict(task=task, passed=not issues, issues=issues, warnings=warnings), ensure_ascii=False, indent=2
        )
    )
    if issues:
        print("\n".join(result.stdout.splitlines()[-60:]), file=sys.stderr)
        for issue in issues[:8]:
            print("[{id}] {detail}\n{fix}".format(**issue), file=sys.stderr)
    elif warnings:
        print("fastCheck passed", file=sys.stderr)
    for message in warnings:
        print(message, file=sys.stderr)
    if issues or warnings:
        raise SystemExit(2)
    if not args.stop:
        print("fastCheck passed")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print("[HARNESS-002]", error, file=sys.stderr)
        sys.exit(2)
