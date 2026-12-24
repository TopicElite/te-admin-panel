#!/usr/bin/env bash
# The manifest entry `te_update_keep { '<glob>', … }` names files a one-click update of the panel never overwrites or
# deletes (operator settings, generated files; docs/bridge-api.md#update-keep). The panel ignores a glob it cannot use,
# so a mistake would only show at the operator's update: this check finds it on every push.
#
#   scripts/ci/check-update-keep.sh [resource-folder ...]
#
# Without folders: every te_*/ folder with an fxmanifest.lua in the current directory. A glob must be relative, without
# a backslash, `.`, `..` or an empty folder name, and must not cover the whole resource (`**`, `*`) or its manifest.
# At most one te_update_keep entry per manifest. Lua comments (from -- to the end of the line) are ignored.
#
# Exit 0 = all fine, 1 = at least one finding. In GitHub Actions each finding is an ::error:: line. Bash 3.2 and Git Bash.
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

checked=0
for dir in "$@"; do
    dir=${dir%/}
    manifest=$dir/fxmanifest.lua
    [ -f "$manifest" ] || continue
    text=$(sed -e 's/--.*$//' "$manifest" | tr '\n' ' ')
    count=$(printf '%s' "$text" | grep -o 'te_update_keep' | grep -c '' || true)
    [ "$count" -eq 0 ] && continue
    checked=$((checked + 1))
    if [ "$count" -gt 1 ]; then
        report "$manifest" "$(basename "$dir") has $count te_update_keep entries, keep one"
        continue
    fi
    block=$(printf '%s' "$text" | sed -n -E "s/.*te_update_keep[[:space:]]*(\{[^}]*\}|\(?[[:space:]]*['\"][^'\"]*['\"]).*/\1/p")
    globs=$(printf '%s' "$block" | grep -oE "['\"][^'\"]*['\"]" | sed -E "s/^['\"]//; s/['\"]\$//" || true)
    if [ -z "$globs" ]; then
        report "$manifest" "te_update_keep without a quoted glob"
        continue
    fi
    while IFS= read -r glob; do
        case "$glob" in
            '' ) report "$manifest" "te_update_keep: empty glob" ;;
            /* | *\\* | [A-Za-z]:* ) report "$manifest" "te_update_keep '$glob': absolute or with a backslash" ;;
            '**' | '*' | '**/*' | fxmanifest.lua ) report "$manifest" "te_update_keep '$glob' would keep the whole resource or its manifest" ;;
            * )
                if printf '%s' "/$glob/" | grep -Eq '/\.\.?/|//'; then
                    report "$manifest" "te_update_keep '$glob': with . or .. or an empty folder name"
                fi
                ;;
        esac
    done <<EOT
$globs
EOT
done

if [ "$findings" -gt 0 ]; then
    echo "check-update-keep: $findings finding(s) in $checked manifest(s)" >&2
    exit 1
fi
echo "check-update-keep: $checked manifest(s) with te_update_keep fine"
