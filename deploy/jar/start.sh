#!/bin/sh
# Starts the TE Admin Panel from the JAR in this folder, with the settings from panel.env.
# For a quick test or inside screen/tmux. For a server, use the systemd unit instead
# (deploy/systemd/te-admin-panel.service, docs/installation.md).
#
#   ./start.sh                       # runs in the foreground, Ctrl+C stops it
#   ./start.sh --server.port=9090    # arguments are passed on to the panel
set -eu

cd "$(dirname "$0")"

if [ "$(id -u)" = "0" ]; then
    echo "Do not run the panel as root. Create a user for it (docs/installation.md)." >&2
    exit 1
fi
if [ ! -f panel.env ]; then
    echo "panel.env is missing: copy panel.env.example to panel.env and fill it in." >&2
    exit 1
fi

set -a
# shellcheck disable=SC1091
. ./panel.env
set +a

: "${PANEL_DATA_DIR:=$(pwd)/data}"
export PANEL_DATA_DIR
mkdir -p "$PANEL_DATA_DIR"
chmod 0750 "$PANEL_DATA_DIR"

JAR=$(ls te-admin-panel*.jar 2>/dev/null | head -n 1)
if [ -z "$JAR" ]; then
    echo "No te-admin-panel*.jar in $(pwd)." >&2
    exit 1
fi

# shellcheck disable=SC2086
exec java ${JAVA_OPTS:--XX:MaxRAMPercentage=75} -jar "$JAR" "$@"
