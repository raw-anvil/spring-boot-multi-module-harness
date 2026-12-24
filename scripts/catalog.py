import csv
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = "config/rules.tsv"
PREFIX = {"db": "DB", "architecture": "ARCH", "rules": "RULE", "build": "BUILD"}


def read(text):
    rows = list(csv.DictReader(text.splitlines(), delimiter="\t"))
    index = {}
    for row in rows:
        if set(row) != {"id", "case", "check", "diagnostic", "valid", "fix"} or not all(row.values()):
            raise ValueError("Fill every catalog column")
        if row["id"] in index:
            raise ValueError("Duplicate rule ID " + row["id"])
        index[row["id"]] = row
    return index


def validate(rows, expected, previous):
    labels = {label: PREFIX[lane] for lane, groups in expected.items() for group in groups for label in group}
    if len(rows) != len(labels) or {r["case"] for r in rows.values()} != set(labels):
        raise ValueError("Restore the missing case in config/rules.tsv or scripts/expected.json")
    for rid, row in rows.items():
        label = row["case"]
        if not re.fullmatch(labels[label] + r"-\d{3}", rid):
            raise ValueError("Use the correct lane ID for " + label)
        valid = "cleanStop" if label == "hook" else "schemaContract" if labels[label] == "DB" else "fastCheck"
        if row["valid"] != valid:
            raise ValueError("Restore positive control for " + rid)
    for rid, old in previous.items():
        if rid not in rows or any(
            rows[rid][key] != old[key] for key in ("case", "check", "diagnostic", "valid")
        ):
            raise ValueError(f"{rid} removed or changed. Restore the existing contract and add a new ID.")


def verify_tools(rows):
    checks = ET.parse(ROOT / "config/checkstyle/checkstyle.xml")
    enabled = {node.attrib["name"] for node in checks.iter("module")} - {"Checker", "TreeWalker"}
    covered = {r["diagnostic"] for r in rows.values() if r["check"].startswith("checkstyle")}
    if enabled != covered:
        raise ValueError(f"Checkstyle configuration and probes differ: {enabled ^ covered}")
    pmd = ET.parse(ROOT / "config/pmd.xml")
    enabled = {rule.attrib["ref"].split("/")[-1] for rule in pmd.findall("{*}rule")}
    covered = {r["diagnostic"] for r in rows.values() if r["check"] == "pmdMain"}
    if "CognitiveComplexity" in covered:
        covered.add("AvoidDeeplyNestedIfStmts")
    if enabled != covered:
        raise ValueError(f"PMD configuration and probes differ: {enabled ^ covered}")


def load(base=None):
    rows = read((ROOT / CATALOG).read_text())
    verify_tools(rows)
    previous = {}
    if base:
        if not re.fullmatch(r"[a-f0-9]{40}|HEAD", base):
            raise ValueError("Expected a full base commit")
        if subprocess.check_output(["git", "ls-tree", base, "--", CATALOG], cwd=ROOT):
            previous = read(
                subprocess.check_output(["git", "show", base + ":" + CATALOG], cwd=ROOT, text=True)
            )
    validate(rows, json.loads((ROOT / "scripts/expected.json").read_text()), previous)
    return rows


def cases():
    return {row["case"]: row for row in load().values()}


def contract(index, label, diagnostic):
    row = index[label]
    if row["diagnostic"] != diagnostic:
        raise ValueError(f"[{row['id']}] Expected {row['diagnostic']!r}, got {diagnostic!r}")
    return row


if __name__ == "__main__":
    print("Catalog validated", len(load(sys.argv[1] if len(sys.argv) > 1 else None)))
