#!/usr/bin/env bash
# Build or preview the documentation website in Docker, with the same packages as the Docs workflow
# (docs/requirements.txt). Nothing is installed on the host.
#
#   scripts/docs/mkdocs.sh serve   preview on http://localhost:8000/te-admin-panel/ (English)
#                                  and http://localhost:8000/te-admin-panel/de/ (German)
#   scripts/docs/mkdocs.sh build   strict build into site/, as in the workflow
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
mode="${1:-serve}"

case "$mode" in
  serve) command="mkdocs serve --dev-addr 0.0.0.0:8000"; ports=(-p 8000:8000) ;;
  build) command="mkdocs build --strict --site-dir site"; ports=() ;;
  *) echo "usage: $0 serve|build" >&2; exit 2 ;;
esac

"$root/scripts/docs/check-translations.sh"

tty=()
if [ -t 0 ]; then tty=(-it); fi

# The container runs as root: no bytecode caches in the checkout, and site/ is handed back to the calling
# user afterwards. Otherwise a CI runner without root cannot clean its workspace on the next checkout.
owner="$(id -u):$(id -g)"
# Rootless Docker: root in the container already is the calling user on the host, while the host uid
# inside the container would map to a foreign sub-uid the caller cannot delete.
if docker info --format '{{.SecurityOptions}}' 2>/dev/null | grep -q rootless; then owner="0:0"; fi
docker run --rm ${tty[@]+"${tty[@]}"} ${ports[@]+"${ports[@]}"} -v "$root":/docs -w /docs \
  -e NO_MKDOCS_2_WARNING=1 -e PYTHONDONTWRITEBYTECODE=1 python:3.15-slim \
  sh -c "pip install --quiet --root-user-action=ignore --disable-pip-version-check -r docs/requirements.txt && $command; status=\$?; [ -d site ] && chown -R $owner site; exit \$status"
