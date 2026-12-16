# Creates a folder and its missing parents, each with the owner and mode of the folder it is in.
make_folders() {
  [ -d "$1" ] && return 0
  local parent=${1%/*}
  make_folders "$parent" || return 1
  mkdir -- "$1" || return 1
  chown --reference="$parent" -- "$1" 2>/dev/null
  chmod --reference="$parent" -- "$1"
}
