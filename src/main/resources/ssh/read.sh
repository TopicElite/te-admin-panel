set -u
IFS= read -r -d "" path
IFS= read -r -d "" max_bytes
[ -f "$path" ] || exit 44
[ "$(stat -c %s -- "$path")" -le "$max_bytes" ] || exit 45
exec cat -- "$path"
