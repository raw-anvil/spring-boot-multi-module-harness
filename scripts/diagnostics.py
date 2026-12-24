import json
import re
import sys
import time
from pathlib import Path


def events(folder):
    with (folder / "server.log").open(errors="replace") as stream:
        for line in stream:
            try:
                event = json.loads(line)
            except ValueError:
                continue
            if isinstance(event, dict):
                yield event


def check_request(folder, status):
    headers = (folder / "headers").read_text()
    ids = re.findall(r"^X-Request-ID: ([a-f0-9-]{36})$", headers, re.I | re.M)
    seen = folder / "requests"
    if len(ids) != 1 or (seen.exists() and ids[0] in seen.read_text().splitlines()):
        raise ValueError("Return a unique X-Request-ID header")
    for _ in range(30):
        if any(e.get("requestId") == ids[0] and e.get("message") == "HTTP " + status for e in events(folder)):
            with seen.open("a") as out:
                print(ids[0], file=out)
            return
        time.sleep(0.05)
    raise ValueError("Match X-Request-ID and status to the structured HTTP log")


def report(folder, phase, status, rows):
    summary = []
    for event in events(folder):
        item = {
            k: v
            for k, v in event.items()
            if k in ("@timestamp", "log.level", "error.type", "requestId")
            and isinstance(v, str)
            and re.fullmatch(r"[\w.:+Z-]{1,128}", v)
        }
        if re.fullmatch(r"HTTP \d{3}", str(event.get("message"))):
            item["message"] = event["message"]
        summary.append(item)
    body = folder / "body"
    data = dict(
        phase=phase,
        status=status,
        responseBytes=body.stat().st_size if body.exists() else 0,
        partnerRows=int(rows) if rows.isdigit() else None,
        events=summary[-10:],
    )
    target = Path("build/reports/harness/verify-failure.json")
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(data, indent=2))
    print(target, json.dumps(data), file=sys.stderr)


if __name__ == "__main__":
    folder, phase, status, *rows = sys.argv[1:]
    if phase == "request":
        check_request(Path(folder), status)
    else:
        report(Path(folder), phase, status, rows[0])
