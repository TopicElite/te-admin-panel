set -u
IFS= read -r -d "" path
make_folders "$path" || exit 1
