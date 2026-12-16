# Writes stdin (after the arguments) to a file, completely or not at all. An existing file keeps its
# inode, owner and mode; a new one takes them from a reference file or its folder.
set -u
IFS= read -r -d "" path
IFS= read -r -d "" sha
IFS= read -r -d "" mode
IFS= read -r -d "" like
dir=${path%/*}
name=${path##*/}

digest() { sha256sum < "$1" | cut -d " " -f 1; }

if [ -e "$path" ]; then
  [ -f "$path" ] || exit 47
  [ "$mode" = CREATE ] && exit 46
else
  [ "$mode" = REPLACE ] && exit 44
fi
make_folders "$dir" || exit 1

tmp="$dir/.$name.panel-tmp"
rm -f -- "$tmp"
cleanup() { rm -f -- "$tmp"; }
trap cleanup EXIT
( umask 077; set -C; cat > "$tmp" ) || exit 1
[ "$(digest "$tmp")" = "$sha" ] || exit 48

if [ -e "$path" ]; then
  cat -- "$tmp" > "$path" || exit 1
else
  if [ -n "$like" ] && [ -f "$like" ]; then
    chown --reference="$like" -- "$tmp" 2>/dev/null
    chmod --reference="$like" -- "$tmp"
  else
    chown --reference="$dir" -- "$tmp" 2>/dev/null
    chmod "$(printf "%o" $((8#$(stat -c %a -- "$dir") & 8#666)))" -- "$tmp"
  fi
  mv -n -T -- "$tmp" "$path" || exit 1
  [ ! -e "$tmp" ] || exit 46
fi
[ "$(digest "$path")" = "$sha" ] || exit 48
