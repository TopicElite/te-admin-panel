# Sicherheit

Was das Panel tut, um sich und seine Nutzer zu schützen, und was du tun solltest, wenn du es betreibst.
Geheimnisse in den Einstellungen, Owner, den Einrichtungscode und SSH-Host-Keys behandeln
[Konfiguration](configuration.de.md), [Owner und Rechte](owner-and-permissions.de.md) und
[Server](servers.de.md).

## HTTP-Header

Jede Seite geht mit diesen Headern raus:

| Header | Wert |
|---|---|
| `Content-Security-Policy` | siehe unten |
| `X-Frame-Options` | `DENY` — keine fremde Seite kann das Panel in einen Frame laden |
| `X-Content-Type-Options` | `nosniff` |
| `Referrer-Policy` | `strict-origin-when-cross-origin` |
| `Permissions-Policy` | Kamera, Mikrofon, Standort, Zahlung, USB, serielle Schnittstelle, Bluetooth und Bewegungssensoren aus |
| `Strict-Transport-Security` | `max-age=31536000`, **nur bei HTTPS-Anfragen** und ohne `includeSubDomains` |

HSTS setzt voraus, dass das Panel weiß, dass die Anfrage über HTTPS kam. Hinter einem Reverse Proxy muss
der Proxy `X-Forwarded-Proto: https` mitschicken (das Panel läuft mit
`server.forward-headers-strategy=framework`).

### Content Security Policy

```
default-src 'self'; script-src 'self' 'nonce-<new per request>'; style-src 'self' 'unsafe-inline';
img-src * data: blob:; media-src * data: blob:; font-src 'self' data:; connect-src 'self';
worker-src 'self' blob:; object-src 'none'; base-uri 'self'; frame-src 'none'; frame-ancestors 'none'
```

- **Skripte** laufen nur aus den eigenen Dateien des Panels und aus Inline-`<script>`-Blöcken, die die
  Nonce der Anfrage tragen. Inline-Event-Handler (`onclick="…"`), `javascript:`-URLs, `eval` und Skripte
  von fremden Hosts sind gesperrt. Eingeschleustes Markup kann also keinen Code ausführen, selbst wenn das
  Escaping versagt hat. Alle Fremdbibliotheken (Chart.js, FullCalendar, CodeMirror, emoji-mart) liefert
  das Panel selbst aus (`static/vendor/`); es lädt nichts von einem CDN.
- **Bilder und Videos** dürfen von jedem Host kommen, weil Avatare sowie Item- und Shop-Bilder als
  Adressen eingetragen werden.
- Keine Plugins, kein fremdes `<base>`, keine Frames im oder um das Panel; Skripte dürfen nur mit dem
  Panel sprechen.
- **Styles** behalten `'unsafe-inline'`: Die Templates tragen Tausende `style`-Attribute, und sie alle in
  Klassen zu verschieben, brächte wenig — Styles können keine Skripte ausführen.

**Für Entwickler:** Ein neuer `<script>`-Block braucht `th:nonce="${cspNonce}"`, und Templates und
Skripte dürfen keine Inline-Event-Handler oder `javascript:`-URLs enthalten — sonst schlägt
`TemplateSecurityTest` fehl. Elemente nennen stattdessen eine Aktion (`data-action="save"`,
`data-action-change="…"`, …), und die Seite registriert sie einmal mit
`TEActions.register({ save(el, event) { … } })` (`static/js/actions.js`). Werte erreichen Skripte über
`data-`-Attribute, nie indem man sie in den Skripttext schreibt.

## Escaping

- Thymeleaf escapt standardmäßig alles. `th:utext` und `[(…)]` tun das nicht; jede Verwendung braucht eine
  Begründung in der Liste von `TemplateSecurityTest`, der bei einer neuen ohne Eintrag fehlschlägt. Heute
  gibt es genau eine: den Changelog-Text, den `ChangelogMarkdown` vollständig escapt, bevor er Fett,
  Kursiv und Code hinzufügt.
- In Skripten kommt Text mit `textContent` in die Seite. Wo HTML als String entsteht, läuft jeder Wert von
  Nutzern, Discord, der Spiel-Datenbank oder dem Server durch `escapeHtml()` (`static/js/utils.js`,
  escapt `& < > " '`). Adressen für `href`/`src` laufen zusätzlich durch `safeUrl()`, das nur `http(s)`
  und relative Pfade durchlässt (kein `javascript:`).

## Client-Adresse

Rate Limits, die IP-Prüfung der Spielserver-Bridge, die Protokolle der API-Tokens und das
Sicherheitsprotokoll nutzen alle die Adresse des Clients. Das Panel nimmt sie aus der TCP-Verbindung. Nur
wenn diese Verbindung von einem **vertrauenswürdigen Proxy** kommt, glaubt es `X-Forwarded-For` — und auch
dann nur dem Eintrag, den dieser Proxy rechts angehängt hat; alles weiter links hat der Client geschrieben
und kann gefälscht sein. Bei mehreren vertrauenswürdigen Proxys hintereinander geht das Panel den Header
von rechts durch, bis es eine Adresse erreicht, die keiner von ihnen ist.

Vertrauenswürdig sind immer Loopback (`127.0.0.0/8`, `::1`: ein Reverse Proxy auf demselben Host) und
alles, was du in `panel.trusted-proxies` (`PANEL_TRUSTED_PROXIES`) einträgst: IPv4-/IPv6-Adressen oder
Netze mit Präfix, durch Kommas getrennt, gelesen beim Start, dazu das Wort `gateway` für das Gateway des
Panel-Containers. Hostnamen werden abgelehnt.

Typische Aufbauten:

| Aufbau | Was das Panel sieht | `panel.trusted-proxies` |
|---|---|---|
| Reverse Proxy auf dem Host, Panel als JAR auf `127.0.0.1` | Loopback | nichts einzutragen |
| Reverse Proxy auf dem Host, Panel in Docker mit `127.0.0.1:8080:8080` | das Gateway des Compose-Netzes | `gateway` (Standard in `deploy/.env.example`) oder seine Adresse, z. B. `172.18.0.1` |
| Reverse Proxy in einem Container im Docker-Netz des Panels | den Proxy-Container | **nur die feste Adresse des Proxys**, z. B. `172.28.0.10` ([Installation](installation.de.md#proxy-als-container)) — nie das Netz oder das Gateway |
| Panel in Docker mit öffentlichem Port und ohne Reverse Proxy | für alle das Gateway | **nichts** — stell einen Proxy davor |

!!! warning "Proxy als Container: seine Adresse eintragen, nicht sein Netz"
    Wo Docker die Absenderadresse nicht erhalten kann, erreicht jeder Client einen veröffentlichten Port
    **über das Gateway** des Docker-Netzes: bei Docker Desktop (Windows, macOS) immer, bei rootless Docker
    und bei Verbindungen vom Host selbst über Dockers userland-proxy. Ein Proxy-Container hängt dann das
    Gateway an `X-Forwarded-For` an. Ist das Gateway ebenfalls vertrauenswürdig — weil ein ganzes Netz wie
    `172.16.0.0/12` eingetragen ist —, ginge das Panel weiter zu dem Eintrag, den der Client selbst
    geschrieben hat, und jeder Client könnte sich seine Adresse aussuchen: an den Rate Limits und der Sperre
    falscher Einrichtungs-Codes vorbei, an der IP-Bindung der API-Tokens und an der Absender-Prüfung der
    Bridge (Token bzw. Signatur bleiben nötig).

    Das Panel liest deshalb beim Start die Gateways seiner eigenen Netze (aus `/proc/net/route`) und glaubt
    einem Gateway nur als direktem Gegenüber — einem Reverse Proxy auf dem Host —, nie als Eintrag in
    `X-Forwarded-For`. Enthält ein eingetragenes Netz das Gateway, warnt das Startprotokoll. Trag trotzdem
    die feste Adresse des Proxy-Containers ein: Dann gilt auch sonst nichts in diesem Netz als Proxy.

Trag nur Proxys ein, die `X-Forwarded-For` selbst setzen und über die **jede** Anfrage das Panel erreicht.
Kommen Clients an einer eingetragenen Adresse vorbei zum Panel — etwa über einen Docker-Port, der auf allen
Schnittstellen veröffentlicht ist, während das Gateway eingetragen ist —, können sie sich die Adresse
aussuchen, die das Panel sieht. Ohne vorgeschalteten Proxy zeigt ein veröffentlichter Docker-Port jeden
Client als Gateway, sodass sich alle ein Rate-Limit-Budget teilen.

## Rate Limits

Je Client-Adresse (siehe oben), im Speicher — ein Neustart setzt die Zähler zurück:

| Was | Grenze | Antwort |
|---|---|---|
| Login starten (`/oauth2/authorization/…`) und Rücksprung vom Anbieter (`/login/oauth2/code/…`) | 30 pro Minute | 429 mit `Retry-After` |
| `/setup` und alles darunter | 30 pro Minute | 429 mit `Retry-After` |
| Falsche Einrichtungscodes | 5 pro Minute, dann 1 Minute gesperrt, verdoppelt bis 1 Stunde | Meldung auf der Seite |
| Bridge (`/api/fivem/**`, `/api/internal/**`): Anfragen ohne gültige Signatur oder wiederholt ([Bridge](bridge-api.de.md#signierte-anfragen)); eine gültig signierte Anfrage von einer nicht erlaubten Adresse wird abgelehnt (403), aber nicht gezählt, sie erscheint stattdessen auf der Server-Seite ([te_bridge](bridge.de.md#panel-in-docker-hinter-nat-oder-proxy)) | 10 pro Minute, danach jede Anfrage von dieser Adresse | 429 mit `Retry-After` |
| API-Tokens (`/api/v1/**`) | 60 Anfragen pro Minute je Token, dazu Grenzen je Aktion | 429 |

Die eigenen Anfragen des Spielservers mit dem richtigen Schlüssel werden nie gezählt.

## Login-Weiterleitung

Die Adresse, an die ein Login-Anbieter den Nutzer zurückschickt, baut das Panel aus `panel.base-url`
(`<panel.base-url>/login/oauth2/code/<id>`), für Discord und jeden weiteren Anbieter. Ein gefälschter
`Host`- oder `X-Forwarded-Host`-Header kann den Login-Code deshalb nicht auf eine andere Seite umleiten.
Nur solange `panel.base-url` leer ist, kommt die Adresse aus der Anfrage — gedacht für die
Ersteinrichtung; die Einrichtungsseite weist dann darauf hin. Setz `PANEL_BASE_URL` auf die öffentliche
Adresse des Panels, bevor du live gehst.

Nach dem Login kehrt das Panel zu der Seite zurück, die angefragt war. Es nutzt dabei nur Pfad und Query
dieser Seite, nie einen Host: Protokollrelative Adressen (`//host`), Backslashes und Steuerzeichen fallen
weg, und der Nutzer landet stattdessen auf dem Dashboard. Formulare der Einrichtungs-Führung kehren nur zu
registrierten Schritten zurück.

## Uploads

| Wo | Erlaubt | Geprüft |
|---|---|---|
| Erscheinungsbild (Logos, Icons, Login-Bild) | PNG, JPEG, GIF, WebP, je nachdem, was ein Bild erlaubt; Größe und Abmessungen je Bild | Inhalt (Dateisignatur und Bildgröße), nie Name oder Content-Type; kein SVG |
| Item-Bilder | PNG, höchstens 10 MB | Inhalt: muss ein PNG sein; die Datei wird immer als `<item name>.png` gespeichert |
| Import (txAdmin, CSV/JSON) | Textdateien, höchstens 64 MB | kein binärer Inhalt, danach als JSON oder CSV geparst; nur Admins mit dem Import-Recht |

Die globale Upload-Grenze liegt bei 64 MB pro Datei und 70 MB pro Anfrage (`spring.servlet.multipart.*`);
ein vorgeschalteter Reverse Proxy braucht mindestens dieselbe Body-Größe. Hochgeladene Bilder gehen mit
`X-Content-Type-Options: nosniff` und einem Content-Type aus dem geprüften Format raus.

## Betrieb des Panels

### Docker

Das Image führt das Panel als unprivilegierten Nutzer `panel` aus. Der Entrypoint startet nur als root,
um `PUID`/`PGID` anzuwenden und `/data` vorzubereiten, und wechselt dann endgültig zu diesem Nutzer, mit
gesetztem `no_new_privs`. So kann nichts, was das Panel startet (ssh, rsync), wieder Rechte erlangen.
`PUID=0` oder `PGID=0` wird abgelehnt. Startest du mit `--user <uid>:<gid>`, überspringt der Entrypoint
diesen Schritt und läuft wie angegeben.

### systemd (JAR)

Nimm die mitgelieferte Unit `deploy/systemd/te-admin-panel.service`; wie du sie installierst und weitere
Pfade freigibst, steht in der [Installation](installation.de.md#als-jar-mit-systemd). Was sie für die
Sicherheit tut:

- Führt das JAR als eigenen Nutzer `te-panel` aus, nie als root, ohne jede Capability
  (`CapabilityBoundingSet=` leer) und mit `NoNewPrivileges`; Port 8080 braucht keine.
- `ProtectSystem=strict` macht das ganze Dateisystem schreibgeschützt; beschreibbar ist nur der
  Datenordner (`StateDirectory`, `/var/lib/te-panel`) sowie die FiveM-Ordner von Servern mit lokalem
  Dateizugriff, die du mit `ReadWritePaths` hinzufügst ([Server](servers.de.md)).
- `ProtectHome=true` blendet `/home` aus — leg SSH-Keys und FiveM-Ordner außerhalb ab oder gib genau sie
  frei.
- Eigenes `/tmp`, keine Geräte; Kernel-Parameter, Module, Logs, Uhr und Control Groups sind geschützt,
  Namespaces und SUID/SGID eingeschränkt, nur IP-, Unix- und Netlink-Sockets.
- `MemoryDenyWriteExecute` bleibt aus: Der Java-JIT braucht beschreibbaren und ausführbaren Speicher.
- `panel.env` enthält `PANEL_SECRET_KEY` und das Datenbank-Passwort: Modus `0600`, Eigentümer root.
- Lass Port 8080 auf `127.0.0.1` hinter einem Reverse Proxy, der HTTPS terminiert
  ([Client-Adresse](#client-adresse)).

## Beitritt zum Spielserver

Verbindet sich ein Spieler, fragt der Spielserver das Panel. Das Panel prüft in dieser Reihenfolge:
Discord-Mitgliedschaft (Schalter [Discord-Mitgliedschaft](discord.de.md#discord-membership), standardmäßig an),
die [Whitelist](discord.de.md#whitelist), wenn verlangt, Banns und Bann-Umgehung, dann Kontoalter und
CheaterStats (Modul `security`). Eine verlangte Prüfung, die sich nicht entscheiden lässt (Whitelist ohne Bot,
Mitgliedschaft ohne Bot), weist den Spieler ab, statt ihn hereinzulassen. Eine Discord-Kennung ist immer Pflicht.

Antwortet das Panel nicht, prüft der Spielserver selbst nach: nur Kontoalter und CheaterStats, keine Whitelist und
keine Banns. Beim Kontoalter folgt er dem Mindestwert, den das Panel mit seiner letzten Antwort gemeldet hat
(keiner, solange die Prüfung im Panel aus ist); bevor das Panel je geantwortet hat, gilt seine eigene Einstellung
(standardmäßig 14 Tage).

## Dateien und Zahlen aus Anfragen

- Ein Dateiname aus einer Anfrage oder aus der Spiel-Datenbank wird unterhalb seines Ordners aufgelöst
  und nach dem Normalisieren (`..`, absolute Pfade) darauf geprüft, dass er noch darin liegt: Item-Bilder,
  Import-Zwischenablage, SQL-Backups von Spieldaten. Dateien auf Spielservern laufen über einen einzigen
  abgesicherten Dateizugriff ([Server](servers.de.md)).
- Seitenzahlen werden ohne Überlauf in Zeilen-Offsets umgerechnet; negative Seiten zählen als erste Seite.

## Protokollierung

Werte von Spielern, Discord, Anfragen und dem Spielserver landen in Log-Meldungen. Damit keiner von ihnen
eine gefälschte Log-Zeile beginnen kann, schreibt das Panel Zeilenumbrüche in den Meldungen seiner eigenen
Logger (`de.topicelite.*`) und in den Meldungen der Exceptions, die sie loggen, als Text `\n` / `\r`
(ebenso `\u0085`, ` `, ` `). Stacktraces behalten ihre Zeilen; Meldungen von Spring, Tomcat oder
Liquibase bleiben, wie sie sind, damit Fehlerberichte beim Start lesbar bleiben.

Das passiert im Log-Layout, für jedes Pattern: Das Panel ersetzt logbacks `%m` / `%msg` / `%message` und
setzt `logging.exception-conversion-word=%safeWEx`. Alles andere ist das Standard-Logging von Spring Boot,
und die `logging.*`-Properties (`logging.pattern.console`, `logging.file.name`,
`logging.structured.format.*`, …) funktionieren wie in Spring Boot dokumentiert. Ein eigenes Pattern
behält den Schutz, solange es `%m` nutzt und das Exception-Wort nicht mit `%ex`/`%wEx` überschreibt.
Strukturiertes Logging (JSON) escapt Zeilenumbrüche von selbst.

### Spielerdaten im Log

Das Log enthält keine Charakter-Kennungen, Telefonnummern, Kennzeichen oder Charakternamen im Klartext. Wo eine
Admin-Aktion in der Game-DB geloggt wird (Charakter löschen, Telefonnummer oder Kennzeichen ändern, Handy-Apps,
Bundles, Backups), zeigt die Zeile kurze Masken: eine Charakter-Kennung behält ihre Form und die ersten vier
Zeichen der Lizenz (`char1:3f9a…`, eine citizenid `AB…`), eine Telefonnummer die letzten vier Ziffern (`…1234`),
ein Kennzeichen die ersten zwei Zeichen (`AB…`); Namen und Backup-Dateinamen fehlen. Den vollständigen Nachweis,
wer was geändert hat, hält die Notiz in der Akte des Spielers im Panel. Hat der Spieler keinen Panel-Nutzer, geht
die Notiz ins Protokoll des Panels (Einstellungen → Protokoll, Art „Spieldaten ohne Akten-Notiz“) statt ins
Text-Log.

### Fehlerseiten { #error-pages }

Ein Browser bekommt nie eine leere oder halbe Seite: Jeder Fehler (unbekannte Adresse, fehlende Berechtigung,
falsche Methode, fehlerhafte Anfrage, eine Exception, eine Seite, die beim Aufbauen scheitert) zeigt die
Fehlerseite des Panels in der Sprache der Person, auch auf der Login- und Einrichtungsseite und ohne
Anmeldung. Sie zeigt nie die Meldung oder den Stacktrace. Jeder Fehler außer „Seite nicht gefunden“ trägt eine
**Fehler-ID** aus acht Zeichen (zum Beispiel `K7QX2M9A`); dieselbe ID steht in der Log-Zeile mit den Details:

```bash
docker compose logs panel | grep K7QX2M9A          # Docker
grep K7QX2M9A /var/lib/te-panel/logs/te-admin-panel.log   # JAR
```

Serverfehler (5xx) stehen als `ERROR` mit Stacktrace im Log, andere Client-Fehler als eine `WARN`-Zeile, „Seite
nicht gefunden“ nur auf `DEBUG`; die Zeile nennt die Methode, die der Client gesendet hat. Eine Anfrage ohne
Pflichtfeld oder ein Upload ohne Datei wird mit 400 („Ungültige Anfrage“) beantwortet, nie mit einem Serverfehler. Adressen unter `/api/` (Bridge, API-Tokens) und Clients, die nicht nach HTML
fragen, bekommen wie bisher JSON (`timestamp`, `status`, `error`, `path`). Springs „Whitelabel Error Page“ ist
abgeschaltet.

## Abhängigkeiten und Updates

Das Panel läuft auf Java 25 (LTS), Kotlin und Spring Boot 4.2. Das Dependency Management von Spring Boot
legt die Versionen von Tomcat, Spring Framework, Spring Security, Thymeleaf, Jackson, Hibernate und den
JDBC-Treibern fest. Ein Patch-Release von Spring Boot bringt deren Sicherheitskorrekturen also mit; nur
Bibliotheken außerhalb davon (JDA, twitch4j, OkHttp, java-diff-utils) haben eine eigene Version in
`build.gradle.kts`.

| Prüfung | Wo | Wann |
|---|---|---|
| Trivy: Betriebssystem-Pakete des Images und jede Bibliothek im JAR | `.github/workflows/image-scan.yml` (meldet), `release.yml` (kritische Funde stoppen das Release) | bei Änderungen an den Build-Dateien, wöchentlich, bei jedem Release |
| CodeQL (`security-extended`; Log Injection ausgenommen, weil die Log-Ausgabe sie abfängt, siehe [Protokollierung](#protokollierung)) | `.github/workflows/codeql.yml`, Konfiguration `.github/codeql/codeql-config.yml` | bei Code-Änderungen, wöchentlich |
| Dependabot: Gradle, Docker-Basis-Images, Compose-Dateien, Actions | `.github/dependabot.yml` | wöchentlich |

So scannst du das Image lokal gegen deinen eigenen Build:

```bash
docker build --pull -t te-admin-panel:scan .
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.76.2 \
  image --scanners vuln --severity CRITICAL,HIGH te-admin-panel:scan
```

Die Java-Hauptversion wird von Hand angehoben (Toolchain, `Dockerfile`, Workflows), nie von Dependabot
allein. Wenn du das JAR selbst betreibst, halte deine Java-Laufzeit auf dem neuesten Update ihrer Version.

## Sicherheitslücken melden

Bitte eröffne kein öffentliches Issue. Wende dich vertraulich an die Maintainer, wie in `SECURITY.md` im
Repository beschrieben.
