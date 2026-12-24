#!/bin/sh
# Starts the TE Admin Panel from the JAR in this folder, with the settings from panel.env.
# The systemd unit (deploy/systemd/te-admin-panel.service) starts this script too, with --env-from-service.
#
#   ./start.sh                       # runs in the foreground, Ctrl+C stops it
#   ./start.sh --server.port=9090    # arguments are passed on to the panel
#   ./start.sh --rollback            # next start uses the JAR that ran before the last panel update, then exits
#
# Which JAR: the name in <app>/current (written by a panel update), else the highest version of
# te-admin-panel-<version>.jar in <app>, else te-admin-panel.jar. <app> is PANEL_APP_DIR, default ./app when that
# folder exists, else this folder.
# An update ends the panel with exit code 75; this script then starts it again with the new JAR, and goes back to the
# previous one by itself only when the new one failed before changing the database (docs/installation.md#panel-update).
set -eu

SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
cd "$SCRIPT_DIR"

FROM_SERVICE=0
ROLLBACK=0
# The launcher's own switches are taken out, everything else goes to the panel.
for arg; do
    shift
    case "$arg" in
        --env-from-service) FROM_SERVICE=1 ;;
        --rollback) ROLLBACK=1 ;;
        *) set -- "$@" "$arg" ;;
    esac
done

if [ "$(id -u)" = "0" ]; then
    echo "Do not run the panel as root. Create a user for it (docs/installation.md)." >&2
    exit 1
fi

if [ "$FROM_SERVICE" = "0" ]; then
    if [ ! -f panel.env ]; then
        echo "panel.env is missing: copy panel.env.example to panel.env and fill it in." >&2
        exit 1
    fi
    set -a
    # shellcheck disable=SC1091
    . ./panel.env
    set +a
fi

: "${PANEL_DATA_DIR:=$SCRIPT_DIR/data}"
# An app folder next to the script counts without the variable, so a --rollback by hand finds the same state.
if [ -z "${PANEL_APP_DIR:-}" ] && [ -d "$SCRIPT_DIR/app" ]; then PANEL_APP_DIR=$SCRIPT_DIR/app; fi
: "${PANEL_APP_DIR:=$SCRIPT_DIR}"
export PANEL_DATA_DIR PANEL_APP_DIR
mkdir -p "$PANEL_DATA_DIR"
chmod 0750 "$PANEL_DATA_DIR"
UPDATE_DIR="$PANEL_DATA_DIR/update"
PENDING="$UPDATE_DIR/pending"
FAILED="$UPDATE_DIR/failed"

# A file name only, never a path: the state files are written by the panel and must not point anywhere else.
valid_jar() {
    case "$1" in
        */* | *\\* | ..*) return 1 ;;
    esac
    echo "$1" | grep -Eq '^te-admin-panel(-[0-9A-Za-z.+-]+)?\.jar$'
}

# key=value files of the update state; a missing key is empty.
state() {
    [ -f "$1" ] || return 0
    sed -n "s/^$2=//p" "$1" | head -n 1
}

set_current() {
    printf '%s\n' "$1" > "$PANEL_APP_DIR/current.tmp"
    mv "$PANEL_APP_DIR/current.tmp" "$PANEL_APP_DIR/current"
}

set_attempts() {
    sed "s/^attempts=.*/attempts=$1/" "$PENDING" > "$PENDING.tmp"
    mv "$PENDING.tmp" "$PENDING"
}

# The JAR the release shipped stays next to this script; updates land in PANEL_APP_DIR.
jar_path() {
    valid_jar "$1" || return 1
    for dir in "$PANEL_APP_DIR" "$SCRIPT_DIR"; do
        if [ -f "$dir/$1" ]; then
            echo "$dir/$1"
            return 0
        fi
    done
    return 1
}

# Which JAR starts: the file named in `current` when there is one, otherwise the highest version in both folders.
# Picking by name would start an older JAR next to a newer one (and minor 10 before minor 9) once one is kept for going back.
choose_jar() {
    if [ -f "$PANEL_APP_DIR/current" ]; then
        name=$(tr -d ' \t\r\n' < "$PANEL_APP_DIR/current")
        if ! valid_jar "$name"; then
            echo "current must name a te-admin-panel*.jar in $PANEL_APP_DIR, found '$name'." >&2
            return 1
        fi
        jar_path "$name" && return 0
        echo "current names $name, which is not in $PANEL_APP_DIR or $SCRIPT_DIR." >&2
        return 1
    fi
    # One line per JAR: major minor patch release(1)/pre-release(0) pre-release-text path; a name without a
    # version (te-admin-panel.jar) sorts lowest. A pre-release is older than the release of the same number.
    best=$(
        for dir in "$PANEL_APP_DIR" "$SCRIPT_DIR"; do
            for f in "$dir"/te-admin-panel*.jar; do
                [ -f "$f" ] || continue
                name=$(basename "$f")
                valid_jar "$name" || continue
                v=$(printf '%s\n' "$name" | sed -n 's/^te-admin-panel-\([0-9][0-9]*\.[0-9][0-9]*\.[0-9][0-9]*\)\(-[0-9A-Za-z.-]*\)\{0,1\}\.jar$/\1 \2/p')
                if [ -z "$v" ]; then
                    printf '0 0 0 0 - %s\n' "$f"
                    continue
                fi
                core=${v%% *}
                pre=${v#* }
                major=${core%%.*}
                rest=${core#*.}
                minor=${rest%%.*}
                patch=${rest#*.}
                if [ -z "$pre" ]; then
                    printf '%s %s %s 1 - %s\n' "$major" "$minor" "$patch" "$f"
                else
                    printf '%s %s %s 0 %s %s\n' "$major" "$minor" "$patch" "${pre#-}" "$f"
                fi
            done
        done | sort -k1,1n -k2,2n -k3,3n -k4,4n -k5,5 | tail -n 1 | cut -d' ' -f6-
    )
    if [ -z "$best" ]; then
        echo "No te-admin-panel*.jar in $PANEL_APP_DIR or $SCRIPT_DIR." >&2
        return 1
    fi
    echo "$best"
}

# What the last update left behind decides the JAR of this start.
decide() {
    [ -f "$PENDING" ] || return 0
    target=$(state "$PENDING" target)
    previous=$(state "$PENDING" previous)
    attempts=$(state "$PENDING" attempts)
    if ! valid_jar "$target" || [ ! -f "$PANEL_APP_DIR/$target" ]; then
        echo "Panel update: $target is not in $PANEL_APP_DIR, starting without the update." >&2
        mv "$PENDING" "$UPDATE_DIR/abandoned"
        return 0
    fi
    case "$attempts" in
        0 | "")
            set_current "$target"
            set_attempts 1
            echo "Panel update: starting $target." >&2
            ;;
        *)
            changed=$(state "$FAILED" changesets)
            if [ -f "$FAILED" ] && [ "$changed" = "0" ] && jar_path "$previous" > /dev/null; then
                # The new JAR failed before it touched the schema: the old one runs on this database as before.
                set_current "$previous"
                { cat "$PENDING"; echo "reason=$(state "$FAILED" reason)"; } > "$UPDATE_DIR/rolled-back"
                rm -f "$PENDING" "$FAILED"
                echo "Panel update to $target failed before changing the database, back to $previous." >&2
            elif [ "$attempts" = "1" ]; then
                rm -f "$FAILED"
                set_attempts 2
                echo "Panel update: $target did not start, trying once more." >&2
            else
                echo "Panel update to $target failed after changing the database. The previous JAR needs the database" >&2
                echo "backup from $UPDATE_DIR/backup/: restore it, then run '$0 --rollback' (docs/installation.md#panel-update)." >&2
                exit 1
            fi
            ;;
    esac
}

if [ "$ROLLBACK" = "1" ]; then
    previous=$(state "$PENDING" previous)
    [ -n "$previous" ] || previous=$(state "$UPDATE_DIR/last" previous)
    if ! jar_path "$previous" > /dev/null; then
        echo "No previous JAR known in $PANEL_APP_DIR or $SCRIPT_DIR." >&2
        exit 1
    fi
    set_current "$previous"
    rm -f "$PENDING" "$FAILED"
    echo "The next start uses $previous. Restore the database backup first if the schema changed." >&2
    exit 0
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then JAVA="$JAVA_HOME/bin/java"; else JAVA=java; fi

trap 'exit 143' TERM INT
while :; do
    decide
    JAR=$(choose_jar) || exit 1
    PANEL_LAUNCHER=2
    PANEL_LAUNCHER_JAR=$(basename "$JAR")
    export PANEL_LAUNCHER PANEL_LAUNCHER_JAR
    set +e
    # shellcheck disable=SC2086
    "$JAVA" ${JAVA_OPTS:--XX:MaxRAMPercentage=75} -jar "$JAR" "$@"
    rc=$?
    set -e
    # 75 = the panel installed an update and wants the new JAR; an unfinished update decides on the next round.
    if [ "$rc" = "75" ] || [ -f "$PENDING" ]; then
        continue
    fi
    exit "$rc"
done
