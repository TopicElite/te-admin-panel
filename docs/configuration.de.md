# Konfiguration

Das Panel wird an zwei Stellen konfiguriert:

- **Properties** (Umgebungsvariablen oder `application.properties`) enthalten nur, was das Panel
  braucht, bevor sich jemand anmelden kann.
- **Einstellungen** enthalten alles andere. Sie liegen in der Panel-Datenbank und werden in der
  Weboberfläche unter **Einstellungen** bearbeitet (`/settings`, nur Administratoren).

> Der Umzug von Properties in Einstellungen läuft noch. Heute decken die Einstellungen das
> Erscheinungsbild, den Discord-Bot, die Verbindung zum FiveM-Server, den Discord-Login und die Server
> mit Dateizugriff und txAdmin ab ([Server](servers.de.md)); die übrigen Properties in
> `application.properties` folgen.

## Erforderliche Properties

| Property | Umgebungsvariable | Zweck |
|---|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | JDBC-URL der Panel-Datenbank ([Datenbanken](database.de.md)). Ohne sie bricht das Panel beim Start ab und nennt die erlaubten Formen |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | Datenbank-Nutzer |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | Datenbank-Passwort |
| `panel.secret-key` | `PANEL_SECRET_KEY` | Hauptschlüssel für geheime Einstellungen, siehe unten |
| `panel.owners` | `PANEL_OWNERS` | Discord-IDs der Owner, durch Kommas getrennt ([Owner und Admins](owner-and-permissions.de.md)). Darf beim ersten Start fehlen: Die Einrichtung kann dann den ersten Login bis zum nächsten Neustart übernehmen. Eine Liste ohne gültige ID zählt nicht als fehlend |

Optional:

| Property | Umgebungsvariable | Standard | Zweck |
|---|---|---|---|
| `panel.data-dir` | `PANEL_DATA_DIR` | `data` (Docker: `/data`) | Ordner für Dateien, die das Panel selbst schreibt: `setup-code`, `recover`, `ssh/` (bestätigte Host-Keys), `branding/` (hochgeladene Bilder) |
| `panel.install` | `PANEL_INSTALL` | leer (Docker-Image: `docker`) | Wie das Panel installiert ist. `docker` lässt die Update-Karte die `docker compose`-Befehle zum Kopieren zeigen statt der JAR-Schritte; setzt das Image, nicht ändern |
| `panel.app-dir` | `PANEL_APP_DIR` | setzt `start.sh`/`start.ps1` | Ordner für die JARs von [Panel-Updates](installation.de.md#panel-update); `start.sh` und `start.ps1` setzen ihn zusammen mit `PANEL_LAUNCHER` und `PANEL_LAUNCHER_JAR`, die beiden nicht ändern |
| `panel.recover` | `PANEL_RECOVER` | `false` | `true` gibt bei diesem Start einen neuen Einrichtungs-Code aus ([Wiederherstellung](owner-and-permissions.de.md#wiederherstellung)) |
| `panel.session-cookie` | `PANEL_SESSION_COOKIE` | leer | Name des Sitzungs-Cookies; leer = einmal je Installation gewählt und in ihrer Datenbank gemerkt, damit sich zwei Panels unter einem Host-Namen nicht abmelden ([Installation](installation.de.md#mehrere-panels-auf-einem-host)) |
| `panel.trusted-proxies` | `PANEL_TRUSTED_PROXIES` | leer (nur Loopback) | Reverse Proxies, deren Eintrag in `X-Forwarded-For` das Panel neben Loopback glaubt: IP-Adressen oder Netze (`172.28.0.10`, `fd00::/8`) oder `gateway` (das Gateway des Panel-Containers, für einen Proxy auf dem Host), durch Kommas getrennt, beim Start gelesen. Ein Proxy-Container: nur seine feste Adresse, nie sein Netz. Nötig, wenn der Proxy das Panel von einer anderen Adresse aus erreicht, z. B. in Docker ([Client-Adresse](security.de.md#client-adresse)) |

Der Discord-Login (OAuth2-Client-ID und -Client-Secret) ist eine Einstellung. Fehlt er, startet das
Panel im Einrichtungsmodus und fragt nach einem Einmal-Code aus dem Log ([erster Start](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code)).

Den Discord-Bot (Token, Server, Zuordnung von Rollen und Kanälen) konfigurierst du unter
**Einstellungen → Discord** ([Discord](discord.de.md)). Das Panel startet auch ohne ihn; die
Discord-Funktionen bleiben aus, bis der Bot verbunden ist. Die wenigen übrigen `CONFIG_*`-Variablen
haben alle Standardwerte und wandern in späteren Schritten in die Einstellungen; siehe
`docker/dev/.env.example`.

| Property | Umgebungsvariable | Standard | Zweck |
|---|---|---|---|
| `panel.base-url` | `PANEL_BASE_URL` | leer | Öffentliche Adresse des Panels (z. B. `https://panel.example.com`): Redirect-URI jedes Login-Anbieters, Links in Discord-Nachrichten, die API-Anleitung. Leer = aus der jeweiligen Anfrage übernommen, nur für die erste Einrichtung gedacht ([Sicherheit](security.de.md#login-weiterleitung)) |

**Datenordner.** Alles, was das Panel selbst schreibt, liegt unter `panel.data-dir`: `setup-code`,
`recover`, `ssh/` (bestätigte Host-Keys), `branding/` (hochgeladene Bilder), `transcripts/`
(Ticket-Transkripte), `report-images/` (Screenshots von Reports aus dem Spiel), `char-backups/`
(SQL-Backups, bevor das Panel Spieldaten ändert), `deploy-backups/` (Backups von Deploy-Transfers),
`items/` (Item-Bilder) und `logs/te-admin-panel.log`. Sichere ihn zusammen mit der Datenbank. In Docker
ist es das Volume `/data`; das Image loggt nur nach stdout (`LOGGING_FILE_NAME=`).

### Geheimer Schlüssel

Geheime Einstellungen (API-Keys, Passwörter) werden mit AES-256-GCM verschlüsselt gespeichert. Der
Schlüssel ist `panel.secret-key`: 32 zufällige Bytes, Base64-kodiert. Erzeug ihn einmal:

```bash
openssl rand -base64 32
```

- Ohne gültigen Schlüssel startet das Panel nicht. Die Fehlermeldung nennt das Problem (fehlt, kein
  Base64, falsche Länge) und den Befehl oben.
- Bewahr den Schlüssel sicher auf und sichere ihn zusammen mit der Datenbank. Geht er verloren oder
  ändert er sich, lassen sich gespeicherte Geheimnisse nicht mehr entschlüsseln: Das Panel behandelt sie
  als nicht gesetzt, schreibt einen Fehler ins Log, und du musst sie neu eingeben.
- Der Schlüssel wird nie in der Datenbank gespeichert.

## Einstellungen

Die Einstellungen sind auf der Einstellungsseite in Reiter gegliedert. Jede Einstellung hat einen
Schlüssel, einen Typ, einen Standardwert und einen Hinweis, wann sie wirkt:

| Schlüssel | Reiter | Typ | Standard | Geheim | Wirkt |
|---|---|---|---|---|---|
| `general.panel-name` | Erscheinungsbild | Text (max. 60) | `TE Admin Panel` | nein | sofort |
| `branding.short-name` | Erscheinungsbild | Text (max. 12) | `TE` | nein | sofort |
| `branding.community-name` | Erscheinungsbild | Text (max. 60) | — | nein | sofort |
| `general.language` | Erscheinungsbild | `en` oder `de` | `en` | nein | sofort |
| `general.time-zone` | Erscheinungsbild | Zeitzone wie `Europe/Berlin` | `UTC` | nein | sofort |
| `branding.login-text` | Erscheinungsbild | Text (max. 200) | — („Melde dich mit Discord an“ in der Sprache der Besucher) | nein | sofort |
| `branding.accent` | Erscheinungsbild | Farbe `#rrggbb` | `#9fb0c6` | nein | sofort |
| `branding.accent-solid` | Erscheinungsbild | Farbe `#rrggbb` | `#566a84` | nein | sofort |
| `branding.imprint-url` | Erscheinungsbild | Text (http/https-URL) | — | nein | sofort |
| `branding.privacy-url` | Erscheinungsbild | Text (http/https-URL) | — | nein | sofort |
| `discord.bot-token` | Discord | Text | — | ja | neu verbinden, kein Neustart |
| `discord.guild-id` | Discord | Text (15–22 Ziffern) | — | nein | neu verbinden, kein Neustart |
| `discord.sends-to-discord` | Discord | Schalter | an | nein | sofort |
| `discord.whitelist-required` | Discord | Schalter | aus | nein | beim nächsten Beitritt ([Whitelist](discord.de.md#whitelist)) |
| `discord.membership-required` | Discord | Schalter | an | nein | beim nächsten Beitritt ([Discord-Mitgliedschaft](discord.de.md#discord-membership)) |
| `login.discord.client-id` | Anmeldung | Text (15–22 Ziffern) | — | nein | beim nächsten Login |
| `login.discord.client-secret` | Anmeldung | Text | — | ja | beim nächsten Login |

Der Reiter **Betrieb** enthält Grenzen und Aufbewahrungsfristen:

| Schlüssel | Standard | Zweck |
|---|---|---|
| `deploy.backup-retention-days` | `7` | Tage, die ein Deploy-Backup aufbewahrt wird (1–365); in dieser Zeit lässt sich ein Transfer zurückrollen |
| `ic-menu.team-action-retention-days` | `180` | Tage, die die Team-Aktionen aus dem Spiel aufbewahrt werden (1–3650), [te_bridge](bridge.de.md#discord-log-und-team-aktionen) |
| `fivem.inventory.slots` | `50` | Plätze eines Spielerinventars, wie die ox_inventory-ConVar `inventory:slots`; gilt, wenn das Panel Items offline vergibt |
| `fivem.inventory.max-weight` | `80000` | Traglast in Gramm, wie `inventory:weight` |
| `characters.delete.keep-plate-pattern` | leer | Regulärer Ausdruck für ganze Kennzeichen; beim Löschen eines Charakters sind passende Fahrzeuge als „behalten“ vorausgewählt. Leer = keine Vorauswahl |
| `factions.base-slots` | `0` | Mitgliederplätze jeder illegalen Fraktion; `0` = keine Platzregel, die Fraktionsseite zeigt keine Plätze |
| `factions.max-extra-slots` | `0` | Plätze, die eine illegale Fraktion dazukaufen darf |
| `factions.warns` | an | Fraktionswarns (Reiter, Knopf, Bekanntmachungs-Entwurf). Aus blendet sie aus; gespeicherte Warns bleiben |
| `factions.alliances` | an | Bündnisse zwischen Fraktionen. Aus blendet Reiter, Dialoge und Entwurf aus; gespeicherte Bündnisse bleiben |
| `factions.trial` | an | Testphase und Aufbauschutz. Aus: eine Fraktion im Entwurf wird direkt aktiv, Daten und Entwurf „Testphase posten“ sind ausgeblendet |
| `tickets.autoclose.reminder-hour` | `19` | Stunde (0–23, Systemzeitzone) der täglichen Erinnerung in Tickets, die sich selbst schließen |
| `support-ratings.deadline-hours` | `72` | Stunden, die eine Support-Bewertung offen bleibt (6–720); Erinnerungen nach einem Drittel, zwei Dritteln und fünf Sechsteln |
| `voice-support.wait-reminder-minutes` | `5` | Minuten (1–120), nach denen das Team erneut gepingt wird, wenn ein Spieler noch im Support-Warteraum sitzt |
| `livemap.locations` | leer | Orte auf der Live-Karte, je Zeile `Name\|X\|Y` (Spielkoordinaten) |
| `ic-menu.all-rights-group` | leer | FiveM-Gruppe (ACE-Gruppenname, z. B. `superadmin`), deren Mitglieder jede Rechteprüfung des IC-Menüs bestehen, auch außer Dienst, und daraus bannen und verwarnen dürfen. Leer = keine solche Gruppe. Eine Installation, die schon vor dieser Einstellung lief, behält `superadmin` |
| `update-check.enabled` | an | Nach neuen Panel-Versionen suchen ([Update-Prüfung](#update-prufung)) |
| `update-check.repository` | `TopicElite/te-admin-panel` | GitHub-Repository (`owner/name`), dessen Releases geprüft werden; nur für einen Fork mit eigenen Releases ändern |
| `update-panel.mode` | aus | Panel-Updates mit einem Klick, nur JAR-Installationen über `start.sh`/`start.ps1`: aus, per Klick des Owners oder zusätzlich Patch-Releases von selbst ([Panel-Update](installation.de.md#panel-update)) |
| `update-panel.hour` | 4 | Stunde (Systemzeitzone) für automatische Patch-Updates des Panels |
| `docs.website-url` | `https://topicelite.github.io/te-admin-panel/` | Adresse dieser Doku-Website. Das Handbuch zeigt das Panel selbst unter `/docs`, die Links zu Administration und Entwicklung führen hierher. Nur ändern, wenn du die Doku selbst hostest |

Der Reiter **Item-Bilder** legt fest, wo Item-Bilder liegen: im Panel, auf deinem eigenen Webserver oder in
ox_inventory auf einem Spielserver (`item-images.*`, siehe [Item-Bilder](items.de.md#item-bilder)), mit
Verbindungstest.

Die Inventarwerte spiegeln Einstellungen von Spiel-Resources, die das Panel nicht lesen
kann, wenn es in die Spiel-Datenbank schreibt; ändere sie gemeinsam.

### Update-Prüfung

Das Panel sagt Ownern und Admins Bescheid, wenn ein neueres Release erschienen ist: Eine Karte auf dem
Dashboard meldet „Version X ist verfügbar (du nutzt Y)“, verlinkt die Release Notes und das
[Aktualisieren](installation.de.md#updating) (auf der Doku-Website aus `docs.website-url`, in der Sprache
des Lesers; ein Fork mit eigenem `update-check.repository` und der Standard-Website bekommt die Seite im
eigenen Repository) und lässt sich für diese Version ausblenden, bis eine neuere erscheint. Der Reiter **Betrieb** zeigt die laufende Version, das neueste Release, ob die letzte
Prüfung geklappt hat, und einen Knopf **Jetzt prüfen**.

Das schickt das Panel, und sonst nichts:

```
GET https://api.github.com/repos/TopicElite/te-admin-panel/releases/latest
User-Agent: te-admin-panel/<running version>
Accept: application/vnd.github+json
```

- Kein Token, keine Instanz-ID, keine Nutzungsdaten. GitHub sieht die Anfrage mit der IP-Adresse deines
  Servers, wie jeden anderen Download von GitHub.
- Wann: fünf Minuten nach dem Start, dann um 04:23 und 16:23 ([Systemzeitzone](#time-zone)) und direkt, nachdem die
  Einstellung eingeschaltet oder das Repository geändert wurde.
- Es zählen nur stabile Releases: Entwürfe und Pre-Releases werden nie angeboten. Ein Pre-Release, das
  du betreibst (`1.2.0-rc.1`), ist älter als das Release mit derselben Nummer.
- Entwicklungs-Builds (`-SNAPSHOT`) werden geprüft, zeigen aber keine Karte auf dem Dashboard.
- Ohne Netzzugang, ohne Releases im Repository oder wenn das Rate Limit von GitHub erreicht ist
  (60 Anfragen pro Stunde und IP ohne Token), schreibt das Panel den Grund einmal ins Log und versucht
  es beim nächsten Lauf wieder.
- Die Release Notes werden nur verlinkt, nie im Panel angezeigt.

Zum Abschalten stellst du `update-check.enabled` im Reiter **Betrieb** aus, oder du startest das Panel
einmal mit `PANEL_SETTING_UPDATE_CHECK_ENABLED=false` (wird nur übernommen, solange die Einstellung nie
gespeichert wurde).

**Resources auf den Spielservern.** [te_bridge](bridge.de.md) prüft die Releases der Resources auf ihrem
Spielserver selbst und meldet die Funde mit ihrer Antwort auf den Verbindungstest (**Einstellungen → Server →
Verbindung testen**). Das Panel fragt dafür nichts selbst ab. Es zeigt die Funde auf der Serverseite unter
**Im Spiel erkannt** (neuere Versionen und Resources, die eine neuere te_bridge brauchen als die laufende) und
als Zeilen auf derselben Dashboard-Karte, für Owner und Admins, auch wenn das Panel selbst aktuell ist.
**Ausblenden** gilt für die gezeigten Zeilen, bis sich eine davon ändert. Eine te_bridge ohne diese Prüfung
meldet nichts, dann zeigt das Panel nichts. Abgeschaltet wird sie auf dem Spielserver
(`updateCheck = false` in `config/config.lua` von te_bridge, wirkt nach einem Neustart von te_bridge), nicht mit `update-check.enabled`.

Die Einstellungen der Integrationen (Grafana, Twitch, Plane, CheaterStats, Roadmap und Website) stehen
unter [Integrationen](integrations.de.md). Sie haben keinen eigenen Reiter, sondern je eine Seite unter
**Einstellungen → Integrationen**.

Den Reiter **Anmeldung** können nur Owner ändern; Admins sehen ihn nur lesend. Er listet auch die Owner
aus `panel.owners`.

**Geheimnisse** werden nie an den Browser zurückgeschickt. Die Seite zeigt nur, ob ein Wert gesetzt ist
und wann und von wem er zuletzt geändert wurde. Lässt du das Feld leer, bleibt der Wert erhalten;
**Leeren** entfernt ihn.

**Protokoll.** Jede Änderung wird mit altem und neuem Wert (bei Geheimnissen nur „geändert“) und dem
Urheber festgehalten. Der Reiter **Protokoll** auf der Einstellungsseite zeigt die neuesten Einträge;
er ist nur lesbar. Auch das Schalten von Modulen, Änderungen an der Zuordnung von Discord-Rollen und
-Kanälen, Vergabe und Entzug des Admin-Rechts, die Ersteinrichtung und Wiederherstellungen stehen dort.

Leerst du ein nicht geheimes Feld, fällt die Einstellung auf ihren Standardwert zurück.

## Sprache

Die Oberfläche gibt es auf **Englisch** und **Deutsch**. Welche eine Person sieht, entscheidet jede Anfrage neu:

1. die Sprache, die sie in ihrem Profil gewählt hat (**Design und Sprache**, `/profile/design`),
2. sonst die **Systemsprache** des Panels, `general.language` (Standard `en`).

Die Systemsprache wählt der Owner als ersten Schritt der [Ersteinrichtung](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code);
die Einrichtungsseite wechselt sofort, gespeichert wird die Wahl, sobald der Einrichtungs-Code eingegeben ist. Danach steht
sie unter **Einstellungen → Erscheinungsbild** und im ersten Schritt der Einrichtungs-Führung. Wird `/setup`
übersprungen, weil der Login-Anbieter vorbelegt ist, gilt der Standard bzw. `PANEL_SETTING_GENERAL_LANGUAGE=de`,
falls gesetzt. Login-Seite, `/setup` und Fehlerseiten erscheinen ebenfalls in der Systemsprache.

Die Sprache des Browsers (`Accept-Language`) zählt nicht: Fast jeder Browser schickt eine, sie würde die gewählte
Sprache also für fast alle überstimmen. Wer die andere Sprache lieber hat, wählt sie einmal im Profil. Texte, die das Panel an Discord oder ins Spiel
schickt, gehören nicht zur Oberfläche: Sie kommen aus den Discord-Vorlagen (Einstellungen → Discord → Vorlagen), die
das Panel in der Systemsprache schickt (eine Fassung je Sprache, siehe [Discord](discord.md)). Seiten, die noch nicht übersetzt sind, erscheinen weiter auf Deutsch; die Liste
wird mit jedem Release kürzer.

## Zeitzone { #time-zone }

Das Panel speichert jede Zeit in UTC und zeigt sie in seiner **Systemzeitzone** an, `general.time-zone` (Standard `UTC`).
Dieselbe Zone gilt für eingegebene Zeiten (Formulare, Importe ohne Versatz) und für die täglichen Aufgaben: Eine für
04:00 geplante Aufgabe läuft um 04:00 Uhr dieser Zone, nach einer Änderung richtet sich ihr nächster Lauf sofort nach
der neuen.

Der Owner wählt die Zone im ersten Schritt der [Ersteinrichtung](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code),
neben der Sprache; das Feld schlägt die Zone des Browsers vor. Danach steht sie unter **Einstellungen → Erscheinungsbild**
und im ersten Schritt der Einrichtungs-Führung. Vorbelegen: `PANEL_SETTING_GENERAL_TIME_ZONE=Europe/Berlin`.
Der Standard UTC ist nur ein Rückfall: Bis eine Zone gespeichert ist, bleibt das Feld leer und die Einrichtungs-Führung
hält ihren Schritt Erscheinungsbild offen. Wer UTC behalten will, speichert `UTC` bewusst (oder belegt es vor) oder
überspringt den Schritt.

- Eine andere Zone verschiebt nur die Anzeige und die nächsten Läufe; gespeicherte Zeiten bleiben, wie sie sind.
- Zeiten in Discord-Nachrichten gehen als Discord-Zeitstempel hinaus, jeder Leser sieht seine eigene Ortszeit.
- Jede Game-Datenbank kann eine eigene Zeitzone haben (Serverseite, **Zeitzone der Spiel-Datenbank**; leer = Systemzeitzone),
  denn ihre Datumsspalten enthalten die Ortszeit des Spielservers.
- Die API (`/api/v1`) antwortet mit ISO-Zeiten in UTC (`2026-12-08T09:30:00Z`).

## Erscheinungsbild

**Einstellungen → Erscheinungsbild** (`/settings/appearance`) passt das Aussehen des Panels an deine
Community an.

- **Name des Panels, Kurzname, Name der Community.** Der Name des Panels steht im Browser-Tab, in der
  Seitenleiste, auf der Login-Seite und in Texten, die das Panel schreibt. Der Kurzname wird genutzt,
  wo der volle zu lang ist (Präfix generierter Gutscheincodes). Der Name der Community erscheint in
  Texten wie der Begrüßungsnachricht; ohne ihn sagt das Panel „der Server“.
- **Akzentfarben.** Zwei Töne: die *Markierung* (Rahmen, aktive Einträge, Fokusring auf dunklen
  Flächen) und die *Fläche* (gefüllte Knöpfe mit weißer Schrift, Markierung im hellen Design). Beim
  Speichern wird der Kontrast geprüft: Die Markierung braucht auf den dunklen Flächen mindestens 3:1,
  die Fläche zu weißer Schrift mindestens 4,5:1. Mitglieder können unter **Design** ihren eigenen Akzent
  wählen; „Panel-Standard“ folgt deinem.
- **Bilder.** Favicon, Apple-Touch-Icon, Logo für dunkles und helles Design, Login-Bild. Ohne Upload
  gilt der neutrale Standard.

| Bild | Formate | Max. Größe | Form |
|---|---|---|---|
| Favicon | PNG | 256 KB | quadratisch, ab 32 × 32 |
| Apple-Touch-Icon | PNG | 512 KB | quadratisch, ab 120 × 120 |
| Logo (dunkel, hell) | PNG, JPEG, GIF, WebP | 1 MB | ab 16 × 16 |
| Login-Bild | PNG, JPEG, GIF, WebP | 5 MB | ab 64 × 64 |

Uploads werden in `<panel.data-dir>/branding` unter einem Namen gespeichert, den das Panel wählt; nimm
den Ordner in deine Backups auf. Der Typ wird aus dem Inhalt gelesen, nicht aus dem Dateinamen. **SVG
wird abgelehnt**, weil es Skripte enthalten kann. Die verwendeten Bilder werden ohne Login unter
`/branding/…` ausgeliefert (die Login-Seite braucht sie), jeder andere Dateiname antwortet mit 404. Ein
geändertes Bild bekommt eine neue Adresse, Browser zeigen es also sofort.

### Impressum und Datenschutzerklärung

Beide Adressen sind optional und müssen vollständige `http://`- oder `https://`-URLs sein. Sind sie
gesetzt, werden sie im Fuß jeder Seite verlinkt, auch auf der Login-Seite; sind sie leer, gibt es
keinen Link. Das Projekt liefert keine Rechtstexte mit: Verlinke deine eigenen.

> **Datenschutz.** Das Panel verarbeitet personenbezogene Daten: Discord-Konten deines Teams und deiner
> Spieler (ID, Name, Avatar, Rollen), IP-Adressen und Sitzungsdaten sowie Spielerdaten deines Servers
> (License- und Hardware-Kennungen, Charaktere, Spielzeit, Sanktionen, Notizen, Tickets, Log-Einträge).
> Als Betreiber bist du dafür verantwortlich. In der EU brauchst du in der Regel eine
> Datenschutzerklärung (Art. 13/14 DSGVO) für Team und Spieler, eine Rechtsgrundlage für jeden Zweck,
> Löschfristen und einen Weg, Auskunfts- und Löschanfragen zu beantworten. Verlinke deine Erklärung mit
> der **Datenschutz-Adresse**. Das Panel liefert seine Schriften und Skript-Bibliotheken selbst aus und
> kontaktiert kein CDN. Einige Seiten laden Bilder von Dritten (Discord-Avatare, Bilder der
> FiveM-Dokumentation, Bildadressen, die dein Team einträgt); nenne sie in deiner Erklärung.
> Item-Bilder kommen aus der Quelle, die im Reiter **Item-Bilder** gewählt ist ([Item-Bilder](items.de.md#item-bilder)):
> Bei der Quelle „Panel“ liefert das Panel sie unter `/item-images/<Datei>` ohne Anmeldung aus, beim „eigenen
> Webserver“ lädt der Browser sie von diesem Server — nenne ihn in deiner Erklärung.

## Spiel-Oberfläche { #game-ui }

**Einstellungen → Spiel-Oberfläche** (`/settings/game-ui`, Admins) legt das Aussehen der Oberflächen im Spiel fest,
die te_bridge und die darauf aufbauenden Resources zeigen. Jedes Feld ist freiwillig: leer (oder „Nicht gesetzt“)
behält te_bridge seinen eigenen Wert — `ui` in seiner Config, sonst den Standard.

| Schlüssel | Werte | Standard in te_bridge |
|---|---|---|
| `game-ui.accent` | Farbe `#rrggbb` (Textfeld mit Farbfeld daneben; **Panel-Akzent übernehmen** übernimmt die Markierungsfarbe des Panels) | `#9fb0c6` |
| `game-ui.font` | `fira` oder `dm-sans` | `fira` |
| `game-ui.corners` | `sharp` (eckig) oder `rounded` (abgerundet) | `sharp` |
| `game-ui.motion` | `normal`, `reduced` (kurze Überblendungen statt Bewegung) oder `off` | `normal` |
| `game-ui.glow` | `off` oder `on` | `off` |
| `game-ui.surface` | `opaque` (deckend) oder `translucent` (durchscheinend) | `opaque` |
| `game-ui.logo` | vollständige `https://`-Adresse oder der bloße Name einer Datei im Ordner `ui/logo/` von te_bridge (`png`, `jpg`, `jpeg`, `webp`, `svg`) | kein Logo |
| `game-ui.scale` | Zahl von `0.75` bis `1.5` | `1` |
| `game-ui.currency` | ISO-4217-Code wie `EUR` | `USD` |
| `game-ui.number-locale` | Sprachkennung wie `de-DE` | die Sprache der Resource |
| `game-ui.interaction` | `auto` (Target-Skript, wenn eines läuft, sonst Tasten-Hinweis), `target` (genauso) oder `prompt` (immer `[E] …`, auch neben ox_target/qb-target) — wie Spieler Interaktionspunkte benutzen, [Interaktion](bridge.de.md#interaction) | `auto` |

te_bridge holt die Werte beim Start, direkt nach jeder Änderung hier und zur Sicherheit alle 10 Minuten; eine
Änderung kommt also ohne Neustart im Spiel an. Ein Logo von einer Web-Adresse lädt das Spiel der Spieler; nenne den
Host in deiner Datenschutzerklärung.

## Einstellungen aus der Umgebung vorbelegen

Jede Einstellung lässt sich mit einer Umgebungsvariable vorbelegen, die nach ihrem Schlüssel benannt ist:
`PANEL_SETTING_` + der Schlüssel in Großbuchstaben, Punkte und Bindestriche durch Unterstriche ersetzt.

| Schlüssel | Umgebungsvariable |
|---|---|
| `discord.guild-id` | `PANEL_SETTING_DISCORD_GUILD_ID` |
| `general.panel-name` | `PANEL_SETTING_GENERAL_PANEL_NAME` |

Regeln:

1. Der Wert wird **beim Start übernommen, und nur solange die Datenbank für diese Einstellung keinen
   Wert hat**. Er wird geprüft wie eine Eingabe auf der Seite; ungültige Werte werden mit einer Warnung
   übersprungen.
2. Ab dann gewinnt die Datenbank. Ein abweichender Umgebungswert wird ignoriert, und das Panel schreibt
   eine Warnung ins Log (ohne den Wert). Ändere die Einstellung stattdessen auf der Einstellungsseite.
3. Die Übernahme erscheint im Protokoll als „Umgebung (PANEL_SETTING_…)“ (in der englischen Oberfläche „Environment (…)“).

Das ist für automatisierte Installationen gedacht (Docker, Provisionierung). `docker/dev/compose.yml`
nutzt es, um das Panel mit der mitgelieferten Spiel-Datenbank zu verbinden.

## Einrichtungs-Führung

Du musst nicht jede Einstellung selbst suchen: **Einstellungen → Führung** führt dich durch
Erscheinungsbild, Module, den Discord-Bot, Rollen, Kanäle, Server, Integrationen und das Team, mit
denselben Feldern und Endpunkten wie die Reiter. Ein Owner landet nach dem ersten Login dort. Ihr
Zustand wird aus den Einstellungen oben berechnet; sie speichert nur `onboarding.skipped` und
`onboarding.hidden`, die auf keinem Reiter erscheinen. Siehe [Einrichtungs-Führung](setup-guide.de.md).
