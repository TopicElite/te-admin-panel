# TE Admin Panel

Ein selbst gehostetes Web-Panel für den Betrieb einer FiveM-Roleplay-Community: Dein Team meldet sich
mit Discord an, verwaltet Spieler, Charaktere und Sanktionen, beantwortet Tickets, steuert txAdmin und
rollt Resources auf deine Spielserver aus — alles an einem Ort, mit fein abgestuften Rechten für jedes
Teammitglied.

- **Ein Panel für Spiel und Discord.** Spieler- und Charakterdaten aus der Spiel-Datenbank, ein
  Discord-Bot für Tickets, Sanktionen, Logs und Community-Funktionen und die
  [Bridge-Resource](bridge.de.md), die den Spielserver anbindet.
- **Modular.** Jede Funktion ist ein [Modul](modules.de.md), das du abschalten kannst. Ein
  abgeschaltetes Modul hat keine Seiten, keine API-Routen, keine Hintergrundaufgaben und keine
  Discord-Listener.
- **Fein abgestufte Rechte.** [Owner](owner-and-permissions.de.md) stehen in der Konfiguration, Admins
  werden von den Ownern ernannt, und jedes Teammitglied bekommt genau die Rechte seiner Tool-Gruppen
  oder Discord-Rollen.
- **Dein Auftritt.** Name, Logos, Farben und die Texte, die das Panel nach Discord und ins Spiel
  schickt, sind Einstellungen, kein Code.
- **Deine Infrastruktur.** Panel-Datenbank MariaDB, MySQL oder PostgreSQL; Spielserver auf demselben
  Host oder per SSH auf anderen Hosts, so viele du willst. ESX, QBCore und Qbox über die
  [Zuordnung der Spiel-Datenbank](game-database.de.md).

## Drei Teile

Diese Doku hat drei Teile, oben als Reiter:

- **[Handbuch](handbook/index.de.md)** für das Team: wie man mit dem Panel arbeitet. Das Panel zeigt es auch
  selbst an, passend zur installierten Version.
- **Administration** für Betreiber: Installation, Einrichtung und Betrieb — dieser Teil.
- **[Entwicklung](contributing.de.md)** für Mitwirkende: lokale Umgebung, Architektur, API und
  Bridge-Schnittstelle.

## Wo du anfängst

| Du willst … | Lies |
|---|---|
| das Panel installieren | [Installation](installation.de.md), dann [Konfiguration](configuration.de.md); unter Windows zuerst [Windows](windows.de.md) |
| den ersten Start hinter dich bringen | [Owner, Admins und der erste Start](owner-and-permissions.de.md) und die [Einrichtungs-Führung](setup-guide.de.md) |
| deinen Spielserver anbinden | [Server](servers.de.md), [te_bridge](bridge.de.md), [te_staff](te-staff.de.md) und [Zuordnung der Spiel-Datenbank](game-database.de.md) |
| Discord einrichten | [Discord](discord.de.md) und, für Single Sign-on, [Login-Anbieter](login-providers.de.md) |
| bestehende Banns und Spieler übernehmen | [Import](import.de.md) |
| es sicher betreiben | [Sicherheit](security.de.md) |
| mitentwickeln | [Mitmachen](contributing.de.md), [Entwicklung](development.de.md) und [Kotlin für Java-Entwickler](kotlin-for-java-developers.de.md) |

## Schnellstart mit Docker

Voraussetzungen: Docker Engine 24+ mit Compose v2, ein Discord-Konto und etwa 2 GB Arbeitsspeicher.

Nimm die neueste Version von der [Releases-Seite](https://github.com/TopicElite/te-admin-panel/releases)
und setz sie für `<version>` ein (ohne das führende `v`). Vor dem ersten Release gibt es noch kein Image;
wie du den Entwicklungsstand ausprobierst, steht unter [Installation → Welche Version](installation.de.md#welche-version).

```bash
mkdir te-admin-panel && cd te-admin-panel
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/docker-compose.yml
curl -fsSL -o .env https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/.env.example
# .env anpassen: PANEL_SECRET_KEY, PANEL_OWNERS, PANEL_BASE_URL, Datenbank-Passwort, PANEL_VERSION=<version>
docker compose up -d
docker compose logs -f panel
```

Beim ersten Start öffnet das Panel eine Einrichtungsseite und fragt nach einem Einmal-Code, den es ins
Log schreibt. Danach führt dich die Einrichtungs-Führung im Panel durch Discord-Login, Bot, Rollen,
Kanäle und deine Spielserver.

## Lizenz

Freie Software unter der GNU Affero General Public License v3.0 oder einer späteren Version
(`AGPL-3.0-or-later`). Wenn du eine geänderte Fassung für andere über ein Netzwerk betreibst, musst du
ihnen den Quellcode dieser Fassung anbieten.
