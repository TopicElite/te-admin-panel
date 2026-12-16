set -u
IFS= read -r -d "" path
rm -rf -- "$path"
if [ -e "$path" ] || [ -L "$path" ]; then exit 1; fi
