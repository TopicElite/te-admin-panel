#!/usr/bin/env bash
# Every NUI with a build step (a package.json below a te_*/ folder) is built again from its sources, and the built
# files in the repository must equal the result. The built files stay committed because server owners install the
# resources without Node; this check makes sure they are never older than the sources.
#
#   scripts/ci/check-nui-builds.sh [--local] [folder-with-package.json ...]
#
# Without folders: every tracked te_*/**/package.json outside node_modules. Each folder runs `npm ci` and
# `npm run build`; afterwards `git status` of its resource must be clean (changed, deleted or new files all count).
# By default npm runs in the container image below, so the result does not depend on the Node of the machine;
# --local uses the npm on PATH instead (same Node major version recommended).
#
# Exit 0 = every build equals the repository, 1 = at least one differs or failed, 2 = wrong call.
# In GitHub Actions each finding is an ::error:: line. Bash 3.2 (macOS) and Git Bash.
set -euo pipefail

IMAGE="node:24-bookworm-slim"

local_npm=0
if [ "${1:-}" = "--local" ]; then
    local_npm=1
    shift
fi
case "${1:-}" in -*) echo "usage: scripts/ci/check-nui-builds.sh [--local] [folder ...]" >&2; exit 2 ;; esac

root=$(git rev-parse --show-toplevel)
cd "$root"

folders=()
if [ $# -gt 0 ]; then
    for f in "$@"; do folders+=("${f%/}"); done
else
    while IFS= read -r pkg; do
        case "$pkg" in */node_modules/*) continue ;; esac
        folders+=("$(dirname "$pkg")")
    done < <(git ls-files -- ':(glob)te_*/**/package.json')
fi

if [ ${#folders[@]} -eq 0 ]; then
    echo "check-nui-builds: no NUI with a build step"
    exit 0
fi

error() {
    if [ -n "${GITHUB_ACTIONS:-}" ]; then echo "::error::$1"; else echo "ERROR: $1" >&2; fi
}

build() {
    local folder=$1
    local steps="npm ci --no-audit --no-fund --loglevel=error && npm run build"
    if [ "$local_npm" -eq 1 ]; then
        (cd "$folder" && sh -c "$steps")
    else
        # Own user id, so the files written into the checkout stay removable for the next run; HOME for the npm cache.
        docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$root":/code -w "/code/$folder" "$IMAGE" sh -c "$steps"
    fi
}

failed=0
for folder in "${folders[@]}"; do
    [ -f "$folder/package.json" ] || { error "$folder: no package.json"; failed=1; continue; }
    resource=${folder%%/*}
    echo "== $folder"
    if ! build "$folder"; then
        error "$folder: the build failed"
        failed=1
        continue
    fi
    changes=$(git status --porcelain --untracked-files=all -- "$resource")
    if [ -n "$changes" ]; then
        error "$folder: the committed build differs from the sources. Run 'npm ci && npm run build' in $folder and commit the result."
        echo "$changes"
        failed=1
    fi
done

exit "$failed"
