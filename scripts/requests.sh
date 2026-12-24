expect 404 "$url/__harness_missing_$(openssl rand -hex 12)"
phase=storage
[[ $(sql "SELECT 1") == 1 ]]
echo "HTTP request logging and MySQL verified."
