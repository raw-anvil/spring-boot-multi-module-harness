url="$url/partners"
count_query="SELECT COUNT(*) FROM partner"
expect 201 -H 'Content-Type: application/json' -d '{"name":"Sample"}' "$url"
cp "$tmp/body" "$tmp/created"
id=$(python3 -c 'import json,uuid,sys; print(uuid.UUID(json.load(sys.stdin)["id"]))' <"$tmp/body")
expect 200 "$url/$id"
python3 - "$tmp" "$id" <<'PY'
import json, pathlib, sys
for path in ('body', 'created'):
    if json.loads((pathlib.Path(sys.argv[1])/path).read_text()) != dict(id=sys.argv[2], name='Sample'):
        raise SystemExit('Check the HTTP payload against the registered partner.')
PY
phase=storage
saved=$(sql "SELECT name FROM partner WHERE id=UUID_TO_BIN('$id') AND created_at=updated_at")
[[ "$saved" == Sample ]] || { echo "Missing DB row or invalid audit timestamps" >&2; exit 1; }
echo "MySQL: $id $saved"
expect 400 -H 'Content-Type: application/json' -d '{}' "$url"
expect 400 "$url/invalid"
expect 404 "$url/00000000-0000-0000-0000-000000000000"
phase=final-count
[[ $(sql 'SELECT COUNT(*) FROM partner') == 1 ]]
echo "Partner API and database verified."
