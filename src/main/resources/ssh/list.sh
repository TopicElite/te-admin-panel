set -u
IFS= read -r -d "" path
[ -d "$path" ] || exit 44
find "$path" -mindepth 1 -maxdepth 1 -printf "%f\0%y\0%s\0%T@\0"
