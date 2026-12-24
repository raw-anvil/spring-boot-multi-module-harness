#!/usr/bin/env bash
# 작업을 끝낼 때 검사가 실패하면 끝내지 못하게 하고 결과를 돌려준다.
set -uo pipefail
input="$(cat)"
# 한 번 막은 뒤 다시 멈추는 시점이면 통과시킨다. 무한 반복 방지.
case "$input" in
  *'"stop_hook_active":true'*|*'"stop_hook_active": true'*) exit 0 ;;
esac
cd "$CLAUDE_PROJECT_DIR" || exit 0
git status --porcelain -uall | grep -qE '\.(java|kts)$' || exit 0
if ! out="$(./gradlew fastCheck --console=plain 2>&1)"; then
  printf '%s\n' "$out" | tail -60 >&2
  exit 2
fi
