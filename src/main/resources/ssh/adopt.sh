set -u
IFS= read -r -d "" path
IFS= read -r -d "" owner_like
if [ -L "$path" ]; then exit 0; fi
[ -e "$path" ] || exit 44
chown -R --reference="$owner_like" -- "$path" 2>/dev/null
chmod -R a-x,u+rwX,go+rX -- "$path" || exit 1
