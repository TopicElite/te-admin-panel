#!/bin/sh
# Entrypoint of the TE Admin Panel image.
#
# Started as root only to align the panel user with PUID/PGID and to prepare /data, then drops
# to that user for good. Started with `--user` (not root), it skips that step and runs as given.
# Arguments are passed on to the application (e.g. --server.port=9090).
set -eu

DATA_DIRS="/data/char-backups /data/transcripts /data/deploy-backups /data/items /data/ssh"

if [ "$(id -u)" = "0" ]; then
    PUID="${PUID:-$(id -u panel)}"
    PGID="${PGID:-$(id -g panel)}"

    # The panel never runs as root, not even on request (docs/security.md).
    if [ "$PUID" = "0" ] || [ "$PGID" = "0" ]; then
        echo "entrypoint: PUID/PGID 0 (root) is not allowed, use the owner of the mounted folders instead" >&2
        exit 1
    fi

    if [ "$PGID" != "$(id -g panel)" ]; then
        groupmod --non-unique --gid "$PGID" panel
    fi
    if [ "$PUID" != "$(id -u panel)" ]; then
        usermod --non-unique --uid "$PUID" panel
    fi

    # shellcheck disable=SC2086
    mkdir -p $DATA_DIRS
    # Only walk the tree when ownership is off (first start or a changed PUID/PGID).
    if [ "$(stat -c '%u:%g' /data)" != "$PUID:$PGID" ]; then
        chown -R panel:panel /data
    else
        # shellcheck disable=SC2086
        chown panel:panel $DATA_DIRS
    fi
    chown panel:panel /home/panel

    # shellcheck disable=SC2086
    # --no-new-privs: nothing started by the panel (ssh, rsync) can gain privileges again
    exec setpriv --reuid="$PUID" --regid="$PGID" --init-groups --no-new-privs -- \
        java $JAVA_OPTS -jar /app/te-admin-panel.jar "$@"
fi

# shellcheck disable=SC2086
mkdir -p $DATA_DIRS 2>/dev/null || true
# shellcheck disable=SC2086
exec java $JAVA_OPTS -jar /app/te-admin-panel.jar "$@"
