#!/usr/bin/env bash
# Every resource carries its own version (SemVer) and gets a new one only when it changed since its last release.
# This compares each resource with the version it had in its last release and says what a release has to do.
#
#   scripts/ci/resource-versions.sh panel   [options] [resource ...]   # te-admin-panel: tags vX.Y.Z
#   scripts/ci/resource-versions.sh scripts [options] [resource ...]   # te-scripts: tags <resource>-vX.Y.Z
#
#   --base <ref>        compare every resource with this ref instead of its last release tag
#   --tag-prefix <p>    look for the release tags under refs/tags/<p> (a copy fetched from the public repository)
#   --exclude <tag>     ignore this tag (the release being built points at HEAD already)
#   --check             exit 1 when a resource changed without a new version, or still says -SNAPSHOT
#   --ship <file>       write the resources a release attaches, one "<resource> <version>" per line
#   --ignore <glob>     leave matching files inside a resource out of the comparison (repeatable; relative to the
#                       resource folder, e.g. '**/NOTES.md' for files that never ship)
#
# panel: the resources are te_bridge te_staff te_jobs te_world; the last release is the highest final tag vX.Y.Z.
# scripts: every top-level te_* folder with an fxmanifest.lua (or the resources named); the last release of each is
# its highest final tag <resource>-vX.Y.Z. "Changed" means any tracked file of the folder in the working tree differs
# from the last release,
# apart from the version line of fxmanifest.lua. Per resource one line: name, released version (- = never), version
# now, changed/unchanged/new, and what to do. Bash 3.2 (macOS) and Git Bash.
set -euo pipefail

usage() { sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
[ $# -ge 1 ] || usage
kind=$1; shift
case "$kind" in panel|scripts) ;; *) usage ;; esac

base_ref="" prefix="" exclude="" check=0 ship="" resources="" ignores=""
while [ $# -gt 0 ]; do
    case "$1" in
        --base) base_ref=$2; shift 2 ;;
        --tag-prefix) prefix=$2; shift 2 ;;
        --exclude) exclude=$2; shift 2 ;;
        --check) check=1; shift ;;
        --ship) ship=$2; shift 2 ;;
        --ignore) ignores="$ignores $2"; shift 2 ;;
        -*) usage ;;
        *) resources="$resources $1"; shift ;;
    esac
done

repo=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$repo"

if [ -z "$resources" ]; then
    if [ "$kind" = panel ]; then
        resources="te_bridge te_staff te_jobs te_world"
    else
        resources=$(for f in te_*/fxmanifest.lua; do [ -f "$f" ] && dirname "$f"; done)
    fi
fi

# <ref> <resource>; ref "." = the working tree (bump.sh checks before committing)
manifest_version() {
    { if [ "$1" = . ]; then cat "$2/fxmanifest.lua"; else git show "$1:$2/fxmanifest.lua"; fi; } 2>/dev/null \
        | sed -n -E "s/^version[[:space:]]*['\"]([^'\"]+)['\"].*/\1/p" | head -n 1
}

# Highest final release tag of a resource (sort -V orders 1.10.0 after 1.9.0).
last_tag() {   # <resource>
    local pattern
    if [ "$kind" = panel ]; then pattern='v[0-9]*.[0-9]*.[0-9]*'; else pattern="$1-v[0-9]*.[0-9]*.[0-9]*"; fi
    git tag -l "$prefix$pattern" \
        | sed "s|^$prefix||" \
        | grep -E '(^|-)v[0-9]+\.[0-9]+\.[0-9]+$' \
        | { if [ -n "$exclude" ]; then grep -vxF "$exclude"; else cat; fi; } \
        | sed -E 's/^(.*v)([0-9.]+)$/\2 \1\2/' | sort -V | tail -n 1 | cut -d' ' -f2 || true
}

# The folder at <ref> and in the working tree (tracked files), without the version line of the manifest.
changed_since() {   # <ref> <resource>
    local specs=() glob
    for glob in $ignores; do specs+=(":(exclude,glob)$2/$glob"); done
    git diff --quiet "$1" -- "$2" ":(exclude)$2/fxmanifest.lua" ${specs[@]+"${specs[@]}"} || return 0
    [ "$(git show "$1:$2/fxmanifest.lua" 2>/dev/null | grep -Ev '^version[[:space:]]')" \
      != "$(grep -Ev '^version[[:space:]]' "$2/fxmanifest.lua")" ]
}

newer() {   # <a> <b>: a sorts after b (an -suffix sorts before its release)
    [ "$1" != "$2" ] && [ "$(printf '%s\n%s\n' "${1%%-*}" "${2%%-*}" | sort -V | tail -n 1)" = "${1%%-*}" ] \
        && { [ "${1%%-*}" != "${2%%-*}" ] || case "$1" in *-*) false ;; *) true ;; esac; }
}

annotate() {   # <error|warning> <resource> <text>
    if [ -n "${GITHUB_ACTIONS:-}" ]; then echo "::$1 file=$2/fxmanifest.lua::$2: $3"; else echo "  $1: $2: $3"; fi
}

errors=0
[ -z "$ship" ] || : > "$ship"
printf '%-22s %-14s %-16s %-10s %s\n' resource released now state action
for r in $resources; do
    [ -f "$r/fxmanifest.lua" ] || { annotate error "$r" "no fxmanifest.lua"; errors=$((errors + 1)); continue; }
    now=$(manifest_version . "$r")
    if [ -n "$base_ref" ]; then ref=$base_ref; else tag=$(last_tag "$r"); ref=${tag:+refs/tags/$prefix$tag}; fi
    released=""; [ -z "$ref" ] || released=$(manifest_version "$ref" "$r")
    snapshot=0; case "$now" in *-SNAPSHOT|*-snapshot) snapshot=1 ;; esac
    action="" level=""

    if [ -z "$released" ]; then
        state=new
        if [ $snapshot = 1 ]; then level=error; action="first release: set a version (bump.sh)"; else action="release $now"; fi
    elif changed_since "$ref" "$r"; then
        state=changed
        if [ "$now" = "$released" ]; then level=error; action="changed since $released: raise its version"
        elif [ $snapshot = 1 ]; then level=error; action="changed: set the release version (bump.sh)"
        elif ! newer "$now" "$released"; then level=error; action="$now is not newer than $released"
        else action="release $now"; fi
    else
        state=unchanged
        if [ "$now" = "$released" ]; then action="-"
        elif [ $snapshot = 1 ]; then level=error; action="unchanged: set back to $released (bump.sh)"
        elif ! newer "$now" "$released"; then level=error; action="$now is not newer than $released"
        else level=warning; action="raised to $now without a change"; fi
    fi

    printf '%-22s %-14s %-16s %-10s %s\n' "$r" "${released:--}" "$now" "$state" "$action"
    if [ "$level" = error ]; then errors=$((errors + 1)); fi
    if [ -n "$level" ] && { [ $check = 1 ] || [ "$level" = warning ]; }; then annotate "$level" "$r" "$action"; fi
    if [ -n "$ship" ] && [ "$now" != "$released" ] && [ $snapshot = 0 ]; then echo "$r $now" >> "$ship"; fi
done

if [ $check = 1 ] && [ $errors -gt 0 ]; then
    echo "resource-versions: $errors resource(s) not ready for a release" >&2
    exit 1
fi
