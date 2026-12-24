#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
rm -f build/reports/harness/verify-failure.json
count_query="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()"
phase=build
status=
container=
pid=
: >"$tmp/server.log"
cleanup() {
  result=$?
  trap - EXIT
  if [[ $result != 0 ]]; then
    rows=$(sql "$count_query" 2>/dev/null || true)
    python3 scripts/diagnostics.py "$tmp" "$phase" "$status" "$rows" || echo "Report unavailable" >&2
  fi
  if [[ -n "$pid" ]]; then
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  fi
  if [[ -n "$container" ]]; then docker rm -fv "$container" >/dev/null || result=1; fi
  rm -rf "$tmp"
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
./gradlew :spring-harness-api:bootJar :spring-harness-api:writeLauncher --console=plain
phase=mysql
export MYSQL_DATABASE=harness MYSQL_USER=harness
export MYSQL_PASSWORD="$(openssl rand -hex 24)"
container=$(docker run -d -p 127.0.0.1::3306 -e MYSQL_DATABASE -e MYSQL_USER -e MYSQL_PASSWORD \
  -e MYSQL_RANDOM_ROOT_PASSWORD=yes mysql:8.0.46)
port=$(docker port "$container" 3306/tcp | cut -d: -f2)
sql() {
  docker exec "$container" sh -c \
    'MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -u"$MYSQL_USER" "$MYSQL_DATABASE" -NBe "$1"' _ "$1"
}
deadline=$((SECONDS+120))
until sql "SELECT 1" >/dev/null 2>&1; do
  (( SECONDS < deadline )) || { echo "MySQL readiness timeout" >&2; exit 1; }
  sleep 1
done
phase=startup
export DB_URL="jdbc:mysql://127.0.0.1:$port/harness?sslMode=DISABLED&allowPublicKeyRetrieval=true"
export DB_USER="$MYSQL_USER" DB_PASSWORD="$MYSQL_PASSWORD"
"$(cat spring-harness-api/build/verify/java)" -jar spring-harness-api/build/libs/harness.jar --spring.profiles.active=local \
  --server.address=127.0.0.1 --server.port=0 >"$tmp/server.log" 2>&1 &
pid=$!
deadline=$((SECONDS+90))
until grep -q 'Started Application' "$tmp/server.log"; do
  kill -0 "$pid"
  (( SECONDS < deadline )) || { echo "Spring readiness timeout" >&2; exit 1; }
  sleep 1
done
http=$(sed -nE 's/.*Tomcat started on port ([0-9]+).*/\1/p' "$tmp/server.log" | tail -1)
url="http://127.0.0.1:$http"
expect() {
  want=$1
  shift
  phase="http-$want"
  status=$(curl -D "$tmp/headers" -sS --max-time 10 -o "$tmp/body" -w '%{http_code}' "$@")
  printf 'HTTP %s\n' "$status"
  python3 scripts/diagnostics.py "$tmp" request "$status"
  [[ "$status" == "$want" ]] || { echo "Expected HTTP $want" >&2; exit 1; }
}
source scripts/requests.sh
