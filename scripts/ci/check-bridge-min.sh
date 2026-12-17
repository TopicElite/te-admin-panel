#!/usr/bin/env bash
# Every resource that uses te_bridge must name the oldest te_bridge it works with: the manifest entry
# `te_bridge_min 'X.Y.Z'` (docs/bridge-api.md#versions). te_bridge checks it at every start, and each release
# publishes it in versions.json so the update notice can say which te_bridge an update needs.
#
#   scripts/ci/check-bridge-min.sh [--max X.Y.Z] [resource-folder ...]
#
# Without folders: every te_*/ folder with an fxmanifest.lua in the current directory (te_bridge itself is skipped).
# --max: te_bridge_min must not be newer than this version (the release that ships the resource; a pre-release or
# -SNAPSHOT counts as its number, as te_bridge judges it).
#
# A resource uses te_bridge when its manifest depends on it (dependency/dependencies entry 'te_bridge') or loads a
# file of it ('@te_bridge/…'), or when one of its Lua files calls it (exports["te_bridge"], exports.te_bridge, or
# loads '@te_bridge/…'). The word alone is not enough: a comment ("works without te_bridge") is no use, and a call
# through exports without a manifest entry is one. Lua comments (from -- to the end of the line) are ignored.
#
# Exit 0 = all fine, 1 = at least one finding, 2 = wrong call. In GitHub Actions each finding is an ::error:: line.
# Bash 3.2 (macOS) and Git Bash.
set -euo pipefail

max=""
if [ "${1:-}" = "--max" ]; then
    [ $# -ge 2 ] || { echo "check-bridge-min: --max needs a version" >&2; exit 2; }
    max=$2
    shift 2
fi

semver='^[0-9]+\.[0-9]+\.[0-9]+$'
if [ -n "$max" ]; then
    max=${max%%-*}   # a pre-release (1.1.0-rc.1) ships the te_bridge of 1.1.0
    printf '%s' "$max" | grep -Eq "$semver" || { echo "check-bridge-min: --max '$max' is not X.Y.Z" >&2; exit 2; }
fi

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

# Lua text without comments (-- to the end of the line; block comments --[[ ]] lose their first line only, which is
# enough here: a call hidden in a block comment is no finding worth a false alarm either way).
uncommented() { sed -e 's/--.*$//' "$@" 2>/dev/null || true; }

uses_bridge() {   # folder
    local dir=$1 manifest=$1/fxmanifest.lua
    # Manifest: 'te_bridge' as a quoted entry (dependency, dependencies { … }) or a file of te_bridge.
    if uncommented "$manifest" | grep -Eq "['\"](te_bridge|@te_bridge/[^'\"]*)['\"]"; then
        return 0
    fi
    # Code: exports["te_bridge"], exports['te_bridge'], exports.te_bridge, or a file of te_bridge.
    local lua
    lua=$(find "$dir" -type f -name '*.lua' ! -path "$manifest" 2>/dev/null)
    [ -n "$lua" ] || return 1
    # shellcheck disable=SC2086 # file names of resources have no spaces (checked by the manifest test)
    uncommented $lua | grep -Eq "exports[[:space:]]*(\[[[:space:]]*['\"]te_bridge['\"][[:space:]]*\]|\.te_bridge([^A-Za-z0-9_]|$))|@te_bridge/"
}

newer() {   # a b → true when a > b (X.Y.Z)
    [ "$1" != "$2" ] && [ "$(printf '%s\n%s\n' "$1" "$2" | sort -t. -k1,1n -k2,2n -k3,3n | tail -n 1)" = "$1" ]
}

checked=0
for dir in "$@"; do
    dir=${dir%/}
    manifest=$dir/fxmanifest.lua
    name=$(basename "$dir")
    [ "$name" = te_bridge ] && continue
    if [ ! -f "$manifest" ]; then
        report "$manifest" "no fxmanifest.lua"
        continue
    fi
    checked=$((checked + 1))
    entries=$(uncommented "$manifest" | sed -n -E "s/^[[:space:]]*te_bridge_min[[:space:]]*\(?[[:space:]]*['\"]([^'\"]*)['\"].*/\1/p")
    count=$(printf '%s' "$entries" | grep -c '' || true)
    if [ "$count" -gt 1 ]; then
        report "$manifest" "$name has $count te_bridge_min entries, keep one"
        continue
    fi
    if [ -z "$entries" ]; then
        if uses_bridge "$dir"; then
            report "$manifest" "$name uses te_bridge but its manifest has no te_bridge_min 'X.Y.Z' (the oldest te_bridge with every export it calls)"
        fi
        continue
    fi
    if ! printf '%s' "$entries" | grep -Eq "$semver"; then
        report "$manifest" "$name: te_bridge_min '$entries' is not X.Y.Z"
        continue
    fi
    if [ -n "$max" ] && newer "$entries" "$max"; then
        report "$manifest" "$name needs te_bridge >= $entries, but this release ships te_bridge $max"
    fi
done

if [ "$findings" -gt 0 ]; then
    echo "check-bridge-min: $findings finding(s) in $checked resource(s)" >&2
    exit 1
fi
echo "check-bridge-min: $checked resource(s) fine"
