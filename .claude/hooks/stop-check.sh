#!/usr/bin/env bash
set -eu
exec python3 "$CLAUDE_PROJECT_DIR/scripts/check.py" --stop
