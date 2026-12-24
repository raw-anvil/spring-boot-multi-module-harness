#!/usr/bin/env bash
set -eu
cd "${CLAUDE_PROJECT_DIR:-$(git rev-parse --show-toplevel)}" || exit 2
./gradlew agentCheck -Pstop --continue --console=plain -q >&2 || exit 2
