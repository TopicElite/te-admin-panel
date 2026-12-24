#!/usr/bin/env bash
# te_staff must never be a requirement of another resource: with te_staff a resource may use it, without it the
# resource still works (its own admin UI and command; entry points through the te_bridge area admin). This fails on
#   - a manifest that names te_staff as dependency (dependency/dependencies entry 'te_staff') or loads '@te_staff/…'
#   - Lua code outside te_staff and te_bridge that calls exports.te_staff / exports["te_staff"] or loads '@te_staff/…'
# te_bridge is the one place that talks to te_staff (routes of the panel, provider of the area admin), always behind
# GetResourceState and pcall. Other resources go through te_bridge instead.
#
#   scripts/ci/check-staff-optional.sh [resource-folder ...]
#
# Without folders: every te_*/ folder with an fxmanifest.lua in the current directory (te_staff itself is skipped).
# Lua comments (from -- to the end of the line) are ignored.
# Exit 0 = all fine, 1 = at least one finding. In GitHub Actions each finding is an ::error:: line.
# Bash 3.2 (macOS) and Git Bash.
set -euo pipefail

if [ $# -eq 0 ]; then
    for m in te_*/fxmanifest.lua; do
        [ -f "$m" ] || continue
        set -- "$@" "${m%/fxmanifest.lua}"
    done
fi

findings=0
report() {   # file, message
    findings=$((findings + 1))
    if [ -n "${GITHUB_ACTIONS:-}" ]; then
        echo "::error file=$1::$2"
    else
        echo "$1: $2" >&2
    fi
}

uncommented() { sed -e 's/--.*$//' "$1" 2>/dev/null || true; }

checked=0
for dir in "$@"; do
    dir=${dir%/}
    name=$(basename "$dir")
    [ "$name" = te_staff ] && continue
    manifest=$dir/fxmanifest.lua
    [ -f "$manifest" ] || continue
    checked=$((checked + 1))
    if uncommented "$manifest" | grep -Eq "^[[:space:]]*dependency[[:space:]]*\\(?[[:space:]]*['\"]te_staff['\"]|['\"]@te_staff/"; then
        report "$manifest" "$name requires te_staff; te_staff must stay optional (use the te_bridge area admin, docs/bridge-api.md#admin-tools)"
    fi
    # dependencies { … }, on one line or several
    if uncommented "$manifest" | awk '/^[[:space:]]*dependencies[[:space:]]*\{/{inside=1} inside && /['"'"'"]te_staff['"'"'"]/{found=1} inside && /\}/{inside=0} END{exit found?0:1}'; then
        report "$manifest" "$name lists te_staff in dependencies; te_staff must stay optional"
    fi
    [ "$name" = te_bridge ] && continue
    while IFS= read -r file; do
        [ -n "$file" ] || continue
        [ "$file" = "$manifest" ] && continue
        if uncommented "$file" | grep -Eq "exports[[:space:]]*(\[[[:space:]]*['\"]te_staff['\"][[:space:]]*\]|\.te_staff([^A-Za-z0-9_]|$))|@te_staff/"; then
            report "$file" "$name calls te_staff directly; go through te_bridge (area admin) so it works without te_staff"
        fi
    done < <(find "$dir" -type f -name '*.lua' 2>/dev/null | LC_ALL=C sort)
done

if [ "$findings" -gt 0 ]; then
    echo "check-staff-optional: $findings finding(s) in $checked resource(s)" >&2
    exit 1
fi
echo "check-staff-optional: $checked resource(s) fine"
