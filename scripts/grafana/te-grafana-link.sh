#!/bin/bash
# te-grafana-link — links Grafana accounts to Discord IDs for the TE Admin Panel
# (Settings → Integrations → Grafana, "Grafana-Zugänge der Teammitglieder verwalten").
#
# Install on the Grafana host as /usr/local/sbin/te-grafana-link (root:root, 0755) and allow the
# panel user to run it through sudo without a password, nothing else:
#
#   panel ALL=(root) NOPASSWD: /usr/local/sbin/te-grafana-link
#
# The panel calls it without a shell and with fixed arguments (`sudo -n te-grafana-link …`).
#
# Grafana links Discord logins through user_auth (auth_module = oauth_generic_oauth, auth_id = Discord ID).
# The e-mail field is no use for that: Discord overwrites it on login with the real address. The
# Grafana API can neither read nor write user_auth and refuses to disable linked users
# ("Could not disable external user"), hence this script. Everything else goes through the API.
#
#   te-grafana-link find <discordId>                 -> Grafana user ID or empty
#   te-grafana-link link <grafanaUserId> <discordId>
#   te-grafana-link disable|enable <grafanaUserId>   (never server admins or service accounts)
#
# GRAFANA_DB and GRAFANA_AUTH_MODULE may be set in the sudoers environment if your setup differs.
set -euo pipefail

DB=${GRAFANA_DB:-/var/lib/grafana/grafana.db}
MODULE=${GRAFANA_AUTH_MODULE:-oauth_generic_oauth}

[ "$(id -u)" = 0 ] || { echo "te-grafana-link must run as root." >&2; exit 64; }
[[ "$MODULE" =~ ^[a-z_]{1,40}$ ]] || { echo "Invalid auth module." >&2; exit 64; }

num() { [[ "$1" =~ ^[0-9]{1,20}$ ]] || { echo "Invalid number." >&2; exit 64; }; }
q() { sqlite3 -cmd ".timeout 5000" "$DB" "$1"; }

case "${1:-}" in
  find)
    [ $# -eq 2 ] || { echo "Usage: te-grafana-link find <discordId>" >&2; exit 64; }
    num "$2"
    q "SELECT a.user_id FROM user_auth a JOIN user u ON u.id = a.user_id WHERE a.auth_module = '$MODULE' AND a.auth_id = '$2' ORDER BY a.id LIMIT 1;"
    ;;
  link)
    [ $# -eq 3 ] || { echo "Usage: te-grafana-link link <grafanaUserId> <discordId>" >&2; exit 64; }
    num "$2"; num "$3"
    [ "$(q "SELECT count(*) FROM user WHERE id = $2 AND is_service_account = 0;")" = 1 ] || { echo "Grafana user not found." >&2; exit 65; }
    [ "$(q "SELECT count(*) FROM user_auth WHERE auth_module = '$MODULE' AND auth_id = '$3';")" = 0 ] || { echo "Discord ID is already linked." >&2; exit 65; }
    [ "$(q "SELECT count(*) FROM user_auth WHERE user_id = $2;")" = 0 ] || { echo "Grafana user is already linked." >&2; exit 65; }
    q "INSERT INTO user_auth (user_id, auth_module, auth_id, created) VALUES ($2, '$MODULE', '$3', datetime('now'));"
    echo ok
    ;;
  disable|enable)
    [ $# -eq 2 ] || { echo "Usage: te-grafana-link disable|enable <grafanaUserId>" >&2; exit 64; }
    num "$2"
    [ "$(q "SELECT count(*) FROM user WHERE id = $2 AND is_admin = 0 AND is_service_account = 0;")" = 1 ] || { echo "User not found or protected." >&2; exit 65; }
    v=0; [ "$1" = disable ] && v=1
    q "UPDATE user SET is_disabled = $v, updated = datetime('now') WHERE id = $2 AND is_admin = 0 AND is_service_account = 0;"
    echo ok
    ;;
  *)
    echo "Usage: te-grafana-link find|link|disable|enable …" >&2; exit 64
    ;;
esac
