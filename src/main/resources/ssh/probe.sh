set -u
IFS= read -r -d "" root
IFS= read -r -d "" count
root_real=$(realpath -e -- "$root" 2>/dev/null) || root_real=
printf "%s\0" "$root_real"
[ -n "$root_real" ] || exit 0
for ((i = 0; i < count; i++)); do
  IFS= read -r -d "" relative
  IFS=/ read -r -a segments <<< "$relative"
  current=$root_real
  depth=0
  for segment in "${segments[@]}"; do
    next="$current/$segment"
    [ -e "$next" ] || [ -L "$next" ] || break
    current=$next
    depth=$((depth + 1))
  done
  real=$(realpath -e -- "$current" 2>/dev/null) || real=
  printf "%s\0%s\0" "$depth" "$real"
done
