import argparse
import json
import os
import subprocess
import sys

from catalog import ROOT, load


def changed():
    names = subprocess.check_output(["git", "status", "--porcelain=v1", "-z", "-uall", "--no-renames"])
    return any(not name[3:].endswith(b".md") for name in names.split(b"\0") if name)


def diagnose(output, rows):
    found = {}
    for line in output.splitlines():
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
        dict(
            id="HARNESS-001", check="fastCheck", detail=output[-1600:], fix="첫 실패 작업과 원인 로그를 확인한 뒤 다시 실행하세요."
        )
    ]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--stop", action="store_true")
    args = parser.parse_args()
    os.chdir(ROOT)
    if args.stop and (json.load(sys.stdin).get("stop_hook_active") is True or not changed()):
        return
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
        ["./gradlew", "fastCheck", "--console=plain"],
        timeout=270,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    issues = diagnose(result.stdout, rows) if result.returncode else []
    target = ROOT / "build/reports/harness/check.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(dict(passed=not issues, issues=issues), ensure_ascii=False, indent=2))
    if issues:
        print("\n".join(result.stdout.splitlines()[-60:]), file=sys.stderr)
        for issue in issues[:8]:
            print("[{id}] {detail}\n{fix}".format(**issue), file=sys.stderr)
        raise SystemExit(2)
    if not args.stop:
        print("fastCheck passed")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print("[HARNESS-002]", error, file=sys.stderr)
        sys.exit(2)
