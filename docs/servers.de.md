# Server

Das Panel arbeitet mit beliebig vielen FiveM-Servern: einem Live-Server, einem Live- und einem
Testserver, mehreren Servern auf einem Host oder Servern auf anderen Hosts über SSH. Eingerichtet
werden sie unter **Einstellungen → Server** (`/settings/servers`, nur für Admins).

## Felder

| Feld | Bedeutung |
|---|---|
| Name | Wird überall angezeigt; zum Bestätigen von Stoppen, Neustarten und Löschen tippst du ihn ein. Eindeutig |
| Schlüssel | Wird beim Anlegen aus dem Namen gebildet (`Test Server` → `test-server`) und bleibt dann fest. Steht in Adressen und in der API |
| Art | `TEST` oder `LIVE`: bestimmt Warnungen, Bestätigungen und welcher Satz txAdmin-Rechte gilt |
| Reihenfolge | Reihenfolge in Listen und in der Server-Auswahl |
| Hauptserver | Der Server, dessen Spiel-Datenbank und Bridge das Panel für Spieler, Charaktere, Fahrzeuge und alles andere nutzt, was Spieldaten liest oder schreibt. Nur für ihn kennt das Panel die Spieler online mit Namen und den Wartungsmodus, und nur seine Bridge darf ans Panel melden. Genau einer; wähle einen anderen, um die Aufgabe zu übergeben (die Seite fragt vor dem Wechsel nach). Um nur Charaktere, Fahrzeuge und Lager eines anderen Servers anzusehen, nimm stattdessen die [Server-Auswahl](#spieldaten-eines-anderen-servers) |
| Dateizugriff | Kein Dateizugriff, lokaler Ordner oder SSH |
| Ordner `resources/` | Absoluter Pfad des Resources-Ordners |
| Datenordner | Datenordner des FXServers mit `server.cfg`; leer = übergeordneter Ordner von `resources/` |
| txAdmin-Profil | Profilordner von txAdmin mit `admins.json` und `data/playersDB.json`, wird nur vom [Import](import.de.md) gelesen; leer = `default` neben dem Datenordner, wenn dieser direkt in einem Ordner namens `txData` liegt |
| SSH: Host, Port, Benutzer, Schlüssel | Nur für SSH. Der Schlüssel ist ein **Pfad auf dem Panel-Rechner** (Docker: `/ssh/…`); der private Schlüssel selbst wird nie gespeichert |
| txAdmin: Adresse, Benutzer, Passwort | Eigenes txAdmin-Konto mit genau den Rechten, die das Panel braucht ([txAdmin-Konto](#txadmin-account)) |
| Adresse des FXServers | Der FXServer selbst; liefert `players.json` (Spielerzahl) |
| Spiel-Datenbank | MySQL/MariaDB des Servers. Jeder Server bekommt einen eigenen Verbindungspool, der bei der ersten Nutzung aufgebaut und nach jeder Änderung am Server neu aufgebaut wird |
| Zeitzone der Spiel-Datenbank | Die Zeitzone, in der die Spiel-Datenbank ihre Zeiten schreibt, meist die des Spielservers (`Europe/Berlin`). Leer = die [Systemzeitzone](configuration.de.md#time-zone) des Panels. Das Panel rechnet jede Zeit um, die es dort liest oder schreibt; die Seiten zeigen sie in der Systemzeitzone |
| Bridge | Adresse (`http://<host>:30120/te_bridge`) und Schlüssel der Resource [te_bridge](bridge.de.md). Jeder Server bekommt einen eigenen Schlüssel; er steht auf dem Spielserver als `te_bridge_key` und wird nie verschickt, beide Seiten signieren damit jede Anfrage; **Schlüssel erzeugen** legt einen an und zeigt ihn einmal. Das Panel sendet an die Bridge des Hauptservers und nimmt Meldungen nur von dessen Bridge an, von dessen Host oder einem **weiteren erlaubten Absender** (Adressen oder Netze, für ein Panel in Docker, hinter NAT oder Proxy: [te_bridge](bridge.de.md#panel-in-docker-hinter-nat-oder-proxy)) |
| Framework | Meldet te_bridge (ESX, QBCore, Qbox), wenn du **Verbindung testen** drückst; nur lesbar. Bestimmt das Framework-Profil der [Zuordnung der Spiel-Datenbank](game-database.de.md), sofern du dort keins auswählst |
| Im Spiel erkannt | Meldet te_bridge beim selben Test: je [Integrations-Bereich](bridge-api.de.md#integrationen) (Framework, Inventar, Tanken, Schlüssel …) die Einstellung, das genutzte Skript mit Version und ob der eingebaute Rückfall antwortet und warum. Nur lesbar; geändert wird auf dem Spielserver in `te_bridge/config/config.lua`. Darunter, von einer te_bridge, die das prüft: Resources, die eine neuere te_bridge brauchen, und neuere Releases der laufenden Resources ([Update-Prüfung](configuration.de.md#update-prufung)); **Updates** im Menü spielt sie ein ([te-Resources aktualisieren](installation.de.md#updating-resources)) |

Passwörter und Schlüssel werden mit `panel.secret-key` verschlüsselt
([Konfiguration](configuration.de.md#geheimer-schlussel)). Sie gehen nie zurück an den Browser: Das Formular
zeigt nur, ob ein Wert gesetzt ist, ein leeres Feld behält ihn. Ändert sich die Adresse, zu der ein
Geheimnis gehört (txAdmin-Adresse, Datenbank-Host oder -Port, Bridge-Adresse), und du trägst kein neues
Geheimnis ein, wird das gespeicherte verworfen. Sonst würde es reichen, einen Server auf einen anderen
Host zu richten, um es auszulesen.

**Verbindung testen** liest die Ordner, meldet sich bei txAdmin an, verbindet sich mit der
Spiel-Datenbank und fragt die Bridge; danach ruft die Bridge das Panel zurück (**Bridge zum Panel**), das
findet eine falsche `te_bridge_url` und einen abgelehnten Absender. Es ändert nichts außer dem gemeldeten
Framework und den Integrationen.

Jede Zeile endet mit **OK**, **Fehler** oder **Nicht geprüft**. **Nicht geprüft** ist kein Fehler der Verbindung:
Der Test konnte nicht laufen. Das betrifft heute **Bridge zum Panel** mit einer te_bridge, die älter als das Panel
ist (sie kennt die Route `/v1/server/panel-check` noch nicht); spiel die te_bridge aus demselben Release wie das Panel
ein, die Zeile nennt die Version, die auf dem Server läuft. Eine fehlgeschlagene Verbindung zur Spiel-Datenbank wird
in Worten gesagt (Benutzer oder Passwort falsch, Datenbank fehlt, Benutzer ohne Rechte darauf, Server nicht
erreichbar); alles andere zeigt die Meldung des Treibers.

**Anfragen der Bridge** zeigt die letzte Anfrage, die das Panel von der Bridge dieses Servers angenommen
hat, und die letzte abgelehnte, mit Zeit, Absender-Adresse und Grund (seit dem letzten Start des Panels;
nur Anfragen mit gültiger Signatur). War die Absender-Adresse der Grund, trägt **Diesen Absender erlauben**
sie bei den weiteren erlaubten Absendern ein. Eine Ablehnung erscheint auch als Karte im Dashboard von
Ownern und Administratoren. Abgelehnt, weil der Server nicht der Hauptserver ist, ist ein Hinweis, kein
Fehler.

**Löschen** eines Servers entfernt seine Verbindungsdaten, seine Config-Dateien im Panel und deren
Verlauf. Auf dem Server selbst ändert sich nichts; das txAdmin-Aktionsprotokoll bleibt mit dem Namen des
Servers in der Datenbank.

Jede Änderung landet im Protokoll (Einstellungen → Protokoll) mit altem und neuem Wert, Geheimnisse nur
als „geändert". SSH- und Datenbank-Port zählen erst, wenn ihr Host eingetragen ist; ein Server ohne SSH oder
Datenbank protokolliert also keinen Vorgabe-Port.

## txAdmin-Konto { #txadmin-account }

Das Panel meldet sich mit einem eigenen Konto bei txAdmin an, nicht mit deinem und nicht mit dem
Master-Konto: Seine Aktionen stehen dann unter diesem Namen in txAdmin, und seine Rechte lassen sich
einschränken, ohne jemand anderen zu berühren. Leg es je Server in txAdmin unter **Admins → Add Admin** an:
ein Name wie `te-panel`; Discord- und Cfx.re-ID braucht es nicht. Diese Rechte anhaken (Namen wie in
txAdmin 8):

| txAdmin-Recht | Wofür | Vergeben |
|---|---|---|
| `control.server` (Start/Stop Server + Scheduler) | Starten, Stoppen, Neustart, Restart-Plan | immer |
| `console.view` (Console: View) | Live-Konsole | wenn jemand die Konsole im Panel liest |
| `console.write` (Console: Write) | In die Konsole schreiben | nur, wenn jemand im Panel schreiben darf |
| `server.log.view` (View Server Logs) | Server-Log | für den Reiter Logs |
| `txadmin.log.view` (View System Logs) | System- und Aktions-Log | für den Reiter Logs |
| `commands.resources` (Start/Stop Resources) | Resource-Knöpfe | **nur Testserver**; auf Live-Servern steuert das Panel nie Resources, dort weglassen |

Sonst nichts: kein *All permissions*, keine Admin-Verwaltung, keine Einstellungen, keine Spieler-Aktionen
(Bannen, Verwarnen, Kicken …) und kein *server.cfg*-Editor (Config-Dateien gehen über
den [Dateizugriff](#dateizugriff)). Status und Resource-Liste brauchen kein Recht. Der
[Import](import.de.md) liest die Dateien von txAdmin, nicht über dieses Konto.

Ohne `console.write` bleibt die Konsole dieses Servers nur lesbar: Das Panel fragt txAdmin nach den Rechten
des Kontos und sperrt die Eingabe mit einem Hinweis, ein trotzdem gesendeter Befehl (auch über die API) wird
abgelehnt und als fehlgeschlagen protokolliert. txAdmin selbst würde einen solchen Befehl ohne Antwort
verwerfen. Nach dem Vergeben des Rechts in txAdmin die Seite neu laden.

Für ein neues Konto zeigt txAdmin ein vorläufiges Passwort. Melde dich damit einmal im Browser an und setz
das endgültige Passwort, dann trag dieses im Panel ein; mit dem vorläufigen bricht die Anmeldung des
Panels mit einem Hinweis ab. Nach mehreren falschen Passwörtern sperrt txAdmin Anmeldungen von der Adresse
des Panels für 15 Minuten.

## Rechte

Rechte werden **je Art vergeben, nicht je Server**: ein Satz für Testserver, einer für Live-Server.

| Recht | Test | Live |
|---|---|---|
| Server starten, stoppen, neu starten | `canControlTxAdminTest` | `canControlTxAdminLive` |
| Restart-Plan ändern | `canManageTxAdminScheduleTest` | `canManageTxAdminScheduleLive` |
| Resources sehen | `canViewTxAdminResourcesTest` | `canViewTxAdminResourcesLive` |
| Resources steuern | `canManageTxAdminResourcesTest` | — (nur über die Konsole) |
| Konsole lesen | `canViewTxAdminConsoleTest` | `canViewTxAdminConsoleLive` |
| In die Konsole schreiben | `canUseTxAdminConsoleTest` | `canUseTxAdminConsoleLive` |
| Logs sehen | `canViewTxAdminLogsTest` | `canViewTxAdminLogsLive` |
| Alle Config-Dateien | `canManageTxAdminConfigsTest` | `canManageTxAdminConfigsLive` |

Warum je Art: Was beim Vertrauen den Unterschied macht, ist, ob auf einem Server gespielt wird, nicht
welcher von drei Testservern es ist. Der Satz an Rechten bleibt gleich groß, egal wie viele Server es
gibt, ein neuer Server braucht keine neuen Freigaben, und wechselt ein Server die Art, rutscht er sofort
in den anderen Satz. Einzelne Config-Dateien lassen sich trotzdem je Server und Datei freigeben.

## Dateizugriff

Das Panel fasst nur Dateien **unterhalb der beiden Ordner** eines Servers an. Jeder Pfad wird an einer
Stelle geprüft, für lokale Ordner und SSH gleichermaßen, bevor irgendetwas passiert:

- kein `..`, keine Backslashes, keine Laufwerksbuchstaben, keine Steuerzeichen;
- symbolische Links werden zuerst aufgelöst; ein Pfad, der den Ordner verlässt, wird abgelehnt, ebenso
  ein ins Leere zeigender Link;
- Config-Dateien (`server.cfg`, `configs/*.cfg`) dürfen gar kein symbolischer Link sein;
- der Ordner selbst lässt sich weder überschreiben noch löschen.

Geschrieben wird ganz oder gar nicht: Der Inhalt geht in eine temporäre Datei, wird per SHA-256
verglichen und ersetzt erst dann das Ziel. Eine vorhandene Datei behält Besitzer, Modus und Inode. Eine
neue Datei übernimmt Besitzer und Modus von ihrem Ordner, eine neue Config-Datei von `server.cfg`. Den
Besitzer weiterzugeben braucht root; ohne gehören neue Dateien dem Panel-Benutzer. Lass FXServer dann
unter demselben Benutzer laufen oder gib beiden eine gemeinsame Gruppe.

Nicht erlaubt als Ordner: ganze Laufwerke und Ordner der obersten Ebene, `/etc`, `/proc`, `/sys`,
`/dev`, `/boot`, unter Windows `Windows`, `Program Files` und `ProgramData`, und (lokal) alles, was sich mit
dem eigenen Datenordner des Panels überschneidet.

## SSH

Voraussetzungen auf dem Server: ein SSH-Benutzer mit Zugriff auf die Ordner und das SFTP-Subsystem des
SSH-Servers (bei OpenSSH von Haus aus an). Das Panel liest und schreibt Dateien per SFTP und führt dafür auf
dem Server keinen Befehl aus; es braucht also weder eine bestimmte Shell noch weitere Werkzeuge. `rsync` auf
dem Server ist freiwillig: Deploy-Anfragen nehmen es, wenn es da ist, und kopieren sonst Datei für Datei per
SFTP, siehe [Deploy-Anfragen](#deploy-anfragen). Der Panel-Rechner braucht `ssh-keyscan` für **Host-Key
abfragen**, `ssh` und `rsync` nur für den schnelleren rsync-Weg (alles im Docker-Image enthalten).

Bei einem Spielserver unter Windows mit OpenSSH-Server trägst du die Ordner als `C:/FXServer/resources` ein
(oder `/C:/FXServer/resources`, die Schreibweise von SFTP). Windows kennt keine POSIX-Besitzer und -Modi: neue
Dateien bekommen die Rechte ihres Ordners. Das ist neu in 1.1.0 und unter Windows 11 getestet, unter Windows
Server noch nicht, siehe [Windows](windows.de.md#spielserver-unter-windows).

1. Lege für das Panel ein Schlüsselpaar ohne Passphrase an und leg den privaten Schlüssel dort ab, wo
   das Panel ihn lesen kann (Docker: der unter `/ssh` eingebundene Ordner, lesbar für `PUID`).
2. Trag den öffentlichen Schlüssel in `~/.ssh/authorized_keys` des SSH-Benutzers ein (Windows, Konto der
   Administratorengruppe: `C:\ProgramData\ssh\administrators_authorized_keys`, siehe
   [Windows](windows.de.md#openssh-server-einrichten)).
3. Speichere den Server im Panel mit dem Dateizugriff **SSH**.
4. **Host-Key abfragen** zeigt die Fingerabdrücke, die der Server vorlegt. Vergleiche mindestens einen
   davon **auf dem Server selbst**. Dieser Befehl listet die Fingerabdrücke aller Host-Keys, egal wo der
   Server sie ablegt. Der Port ist der, auf dem sshd **auf dem Server selbst** lauscht
   (`sudo sshd -T | grep -i '^port'`), meist 22. Nur ohne Portweiterleitung oder NAT dazwischen ist es der
   im Panel eingetragene Port; die Panel-Seite zeigt den Befehl mit dem eingetragenen Port und, wenn der
   nicht 22 ist, auch mit 22:

   ```bash
   ssh-keyscan -p 22 127.0.0.1 | ssh-keygen -lf -
   ```

   Oder aus den Schlüsseldateien: `sudo sshd -T | grep -i '^hostkey'` nennt sie (meist
   `/etc/ssh/ssh_host_*_key`, auf manchen Systemen woanders), dann je Datei `ssh-keygen -lf <Datei>.pub`.
   Das Panel zeigt SHA-256-Fingerabdrücke, wie aktuelles OpenSSH von Haus aus.

   Auf einem **Windows-Server** mit OpenSSH gibt es weder `sudo` noch `sshd -T`. Der `ssh-keyscan`-Befehl oben
   geht auch in der PowerShell; die Schlüsseldateien liegen in `C:\ProgramData\ssh` und sind nur für
   Administratoren lesbar, also in einer PowerShell als Administrator:

   ```powershell
   ssh-keygen -lf C:\ProgramData\ssh\ssh_host_ed25519_key.pub
   ```

5. **Bestätige** sie („Diese Schlüssel bestätigen"). Ohne bestätigte Host-Keys verbindet sich das
   Panel nicht.

Ab dann werden nur genau diese Schlüssel akzeptiert (`StrictHostKeyChecking=yes`, eine
`known_hosts`-Datei je Server unterhalb von `<panel.data-dir>/ssh`, aus der Datenbank geschrieben). Deine
eigene `~/.ssh/config` und `known_hosts` werden nicht benutzt. Legt ein Server einen anderen Schlüssel
vor, bricht jeder Zugriff mit einem Fehler ab: Nach einer Neuinstallation vergleichst und bestätigst du
den neuen Schlüssel; andernfalls sitzt womöglich jemand dazwischen. Ändern sich Host oder Port, fallen die
bestätigten Schlüssel weg.

Das Panel schickt feste Skripte über SSH. Pfade und Inhalte gehen über die Standardeingabe, nie als Teil
einer Befehlszeile.

## Aufgaben

Zwei Aufgaben werden in der Serverliste unter **Aufgaben** verteilt. Steht dort „Automatisch",
übernimmt der einzige Server der passenden Art die Aufgabe; gibt es zwei Kandidaten, übernimmt sie
keiner, bis du einen auswählst.

| Aufgabe | Übliche Art | Was sie bewirkt |
|---|---|---|
| Arbeitsserver | Test | Hierhin schreibt das Panel generierte Dateien (Items, Shops, Garagen, Wirtschaft). Standard-Quelle neuer Deploy-Anfragen. Die Neustart-Knöpfe der Inventar-Seiten wirken auf ihn |
| Standard-Ziel | Live | Vorausgewähltes Ziel neuer Deploy-Anfragen. Das Veröffentlichen von Items, Shops, Crafting oder Garagen legt eine Anfrage vom Arbeitsserver an diesen Server an. Erst eine Übertragung auf diesen Server gilt als veröffentlicht |

## Welcher Server wofür genutzt wird

| Funktion | Server |
|---|---|
| txAdmin (`/fivem/txadmin`) | jeder Server mit txAdmin-Zugang, umgeschaltet über `?server=<key>` |
| Configs | jeder Server mit Dateizugriff und Datenordner |
| Spieler online mit Namen, Wartungsmodus | der Hauptserver |
| Waffenkatalog (`weapons.lua`) | der Hauptserver |
| Spieldaten (Spieler, Charaktere, Fahrzeuge, Jobs …), Bridge | der Hauptserver; auf den Seiten Charaktere, Fahrzeuge und Lager der dort gewählte Server ([unten](#spieldaten-eines-anderen-servers)) |
| Generierte Lua-Dateien, Neustart-Knöpfe der Inventar-Seiten | der Arbeitsserver |
| Deploy-Anfragen | Quelle und Ziel je Anfrage gewählt; vorausgewählt aus den Aufgaben |
| API `/api/v1/txadmin/{server}/…` | nur Testserver, `GET /api/v1/txadmin/servers` listet sie |
| API Deploy-Anfragen | Quelle: nur Testserver; Ziel: jeder Server mit Dateizugriff (`GET /api/v1/deploy-servers`) |

## Spieldaten eines anderen Servers

Haben zwei Server eine Spiel-Datenbank, etwa zwei Live-Server oder ein Live- und ein Testserver, siehst du dir den
zweiten an, ohne den Hauptserver umzustellen. Unter der Überschrift von **Charaktere**, **Fahrzeuge** und
**Lager** steht **Spieldaten von [Server] Wechseln**; die Liste enthält jeden Server mit Spiel-Datenbank.

- Die Wahl gilt nur für dich und bis zur Abmeldung; alle anderen sehen weiter den Hauptserver.
- Sie gilt für alle Spieldaten-Seiten: die Listen, einen Charakter, seine Jobs und sein Handy, ein Fahrzeug, ein
  Lager. Änderungen auf diesen Seiten gehen ebenfalls an den gewählten Server, über seine Spiel-Datenbank und seine
  Bridge — eine Seite zeigt nie den einen Server und ändert den anderen.
- Die Detailseiten (Charakter, Fahrzeug, Lager, Handy) nennen den Server unter ihrer Überschrift.
- Solange ein anderer Server gewählt ist, zeigt jede Spieldaten-Seite eine Warnung mit **Zurück zum Hauptserver**.
  Auf einer Detailseite bleibt der Knopf auf der Seite und zeigt denselben Charakter, dasselbe Fahrzeug oder Lager
  auf dem Hauptserver; gibt es ihn dort nicht, landest du auf der Liste.
- Sie gibt keine Rechte: jede Seite braucht dieselben Rechte wie vorher, und es gibt die Seiten nur mit ihrem
  Modul. Spielerakte (`/user/…`), Live-Karte, Spieler online und Reports bleiben beim Hauptserver.

Einen anderen Server zum **Hauptserver** zu machen, ändert all das für alle; die Server-Seite fragt vor dem
Speichern nach.

## Mehrere Server { #mehrere-server }

Ein Panel kann die Rechte eines Live- und eines Testservers führen. Jeder eingerichtete Server mit
Bridge-Schlüssel darf das Panel aufrufen.

- **Rechte und Einstellungen** gelten auf jedem Server: Tool-, IC-Menü- und FiveM-Gruppen, die Teamliste, der
  Kick-Filter der Wartung, die Bann-Prüfung beim Verbinden, Banns und Verwarnungen aus dem Staff-Menü,
  Team-Aktionen.
- **Spielerdaten** kommen nur vom Hauptserver: Spieler online, Spielzeit, Beitritte und Charaktere, Dienst,
  Reports, Anti-Cheat-Ereignisse. Solche Meldungen eines anderen Servers nimmt das Panel mit `204` an und
  verwirft sie, ohne Eintrag unter *Anfragen der Bridge* und ohne Karte im Dashboard.
- **Wo eine Gruppe gilt**: Jede Tool-, IC-Menü- und FiveM-Gruppe hat *Gilt auf* mit *Allen Servern*
  (Standard), *Nur Live-Servern*, *Nur Testservern* oder *Ausgewählten Servern*. Auf einem Server außerhalb zählt
  die Gruppe nicht: eine Tool-Gruppe außerhalb macht das Mitglied dort im Spiel zu keinem Teammitglied, eine
  IC-Gruppe lässt nur die eigenen IC-Rechte übrig, eine FiveM-Gruppe wird nicht vergeben. Die Standardgruppe
  gilt immer. Admins und Owner zählen überall. Die Panel-Rechte im Browser ändern sich nicht.
- **Schalter je Server** (Server-Seite, Karte *Weitere Server*, nicht beim Hauptserver): *Banns prüfen*
  (Standard an) prüft Panel-Banns und Bann-Umgehung, wenn sich ein Spieler mit diesem Server verbindet;
  *Team-Aktionen protokollieren* (Standard an) übernimmt die Team-Aktionen dieses Servers ins Protokoll, mit dem
  Server vermerkt. Der Hauptserver tut immer beides.
- Der Wartungsmodus gilt nur für den Hauptserver. Eigene Meldungen (Rechte neu laden, Gruppenänderungen,
  Wartung, Oberflächen-Design) schickt das Panel weiter nur an den Hauptserver; ein anderer Server holt die
  Rechte, wenn sich ein Spieler verbindet oder einen Charakter lädt, und die Gruppen beim Start von te_bridge.

## Deploy-Anfragen

Eine Deploy-Anfrage nennt ihren **Quell-** und ihren **Zielserver**: zwei beliebige verschiedene Server
mit Zugriff auf ihren Ordner `resources/`, lokal oder über SSH, Test oder Live in jeder Richtung. „Nur
löschen" hat keine Quelle.

| Quelle | Ziel | Weg |
|---|---|---|
| lokal | lokal | ein `rsync` auf dem Panel-Rechner |
| lokal | SSH, oder SSH → lokal | ein `rsync` über SSH |
| SSH | SSH | über das Panel: Alles wird zuerst nach `<panel.data-dir>/transfer` geholt und dann hochgeschoben; die beiden Server müssen einander nicht erreichen. Braucht freien Speicherplatz für den größten Pfad |

`rsync` nimmt das Panel, wenn der Panel-Rechner es hat (nie, wenn das Panel direkt unter Windows läuft) und
jeder per SSH erreichte Server es anbietet: Das Panel fragt einen solchen Server einmal (`rsync --version` über
SSH, die Antwort gilt zehn Minuten), ein Spielserver unter Windows zählt nie. Verglichen wird der Inhalt der Dateien, nicht Größe und Zeit. Sonst kopiert das Panel den Pfad
selbst, Datei für Datei per SFTP oder über seinen lokalen Dateizugriff, auf denselben Wegen wie in der Tabelle:
Das Ergebnis ist gleich (Dateien, die nur das Ziel hat, bleiben; Symlinks bleiben Symlinks), nur wird jede Datei
neu geschrieben, statt unveränderte zu überspringen, große Pfade dauern also länger. Dateien jeder Größe gehen
als Datenstrom, keine liegt als Ganzes im Speicher. Symlinks unter Windows anzulegen, auf dem Panel-Rechner oder
auf einem Spielserver, braucht den Entwicklermodus oder das Recht, symbolische Links zu erstellen. Sicherung,
Zurückspielen und Zurückrollen nehmen denselben Weg wie der Transfer.

Eine Anfrage, deren Quelle und Ziel derselbe Ordner sind oder ineinander liegen, lehnt das Panel schon
beim Anlegen und Ändern ab, und die Deploy-Liste bietet für eine solche Anfrage keinen Transfer an. Bevor
sich etwas ändert, prüft das Panel jeden Pfad auf beiden Seiten und diese Regel noch einmal. Jeder Pfad, den es auf dem Ziel schon gibt, wird vorher
gesichert, immer auf dem Panel-Rechner (`<panel.data-dir>/deploy-backups`, aufbewahrt für
`deploy.backup-retention-days` Tage, eine Einstellung im Reiter „Betrieb"). Schlägt ein Pfad
fehl, wird jeder Pfad mit Sicherung zurückgespielt. Ein späteres Zurückrollen löscht jeden Pfad auf dem
Ziel und kopiert die Sicherung zurück; Pfade, die neu waren, werden entfernt, und mit ihnen die Ordner,
die der Transfer für sie angelegt hat, sobald sie leer sind. Zurückrollen wird abgelehnt, sobald der
Zielserver auf einen anderen Host oder Ordner zeigt als zur Zeit der Sicherung. Wer wann zurückgerollt
hat und das Protokoll je Pfad bleiben an der Anfrage. Sicherungsordner heißen nach Datum und Uhrzeit in
der Zeitzone des Panels.

Nach dem Kopieren bekommen die Dateien den Besitzer des Ordners `resources/` (sofern das Recht besteht,
Dateien abzugeben) und schlichte Modi: Ordner etwa `755`, keine Datei ausführbar, alle dürfen lesen.

Übertragen, Zurückrollen und eine Anfrage als erledigt markieren brauchen **Deploy-Anfragen verwalten**
plus das Recht für die Art des Zielservers:

| Recht | Test | Live |
|---|---|---|
| Deploy-Anfragen ausführen | `canTransferDeployRequestsTest` | `canTransferDeployRequestsLive` |

Einen eigenen Schritt „Freigeben“ gibt es nicht: Der Start des Transfers ist die Freigabe, dieses Recht für den
Zielserver entscheidet also, wer auf ihn übertragen darf. Wie man eine Anfrage stellt, überträgt und zurückrollt,
steht im Handbuch unter [Deploy-Anfragen](handbook/deploy.de.md).
