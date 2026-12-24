# Installation

Das Panel gibt es in zwei Formen, beide aus demselben Code gebaut:

| Form | Für | Dateien |
|---|---|---|
| **Container-Image** `ghcr.io/topicelite/te-admin-panel:<version>` | Hosts mit Docker | [`deploy/docker-compose.yml`](../deploy/docker-compose.yml), [`deploy/.env.example`](../deploy/.env.example) |
| **JAR** `te-admin-panel-<version>.jar` von der Release-Seite | Hosts, auf denen du Java selbst betreibst | [`deploy/systemd/te-admin-panel.service`](../deploy/systemd/te-admin-panel.service), [`deploy/jar/panel.env.example`](../deploy/jar/panel.env.example), [`deploy/jar/start.sh`](../deploy/jar/start.sh) |

Wenn du am Code arbeiten willst, lies stattdessen [Entwicklung](development.de.md). Panel oder Spielserver
unter Windows: lies zuerst [Windows](windows.de.md), dort steht, was dort geht und was nicht.

Egal, welche Form du wählst, das Panel braucht:

- eine **Panel-Datenbank**: MariaDB 10.6+, MySQL 8.0+ oder PostgreSQL 14+ ([Datenbanken](database.de.md)).
  Die Compose-Datei bringt MariaDB gleich mit;
- vier Werte: `PANEL_SECRET_KEY`, `PANEL_OWNERS`, `PANEL_BASE_URL` und das Datenbank-Passwort
  ([Konfiguration](configuration.de.md#erforderliche-properties));
- eine eigene **Discord-Application** für den Login. Die trägst du beim ersten Start im Panel ein,
  nicht in einer Datei ([erster Start](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code));
- einen **Reverse Proxy mit TLS** davor, sobald es um mehr als einen Test geht ([unten](#reverse-proxy));
  ein Test auf dem eigenen Rechner läuft ohne ([Adresse und Port](#adresse-und-port)).

Alles andere — Bot, Rollen, Kanäle, Spielserver, Module, Integrationen — richtest du im Panel ein;
die [Einrichtungs-Führung](setup-guide.de.md) führt dich nach dem ersten Login hindurch.

## Mit Docker

Voraussetzungen: Docker Engine 24+ mit Compose v2 (unter Windows und macOS: Docker Desktop), 2 GB
freier Arbeitsspeicher. Images gibt es für `linux/amd64` und `linux/arm64`.

### Welche Version

Jedes Release steht mit seinen Release-Notes auf der
[Releases-Seite](https://github.com/TopicElite/te-admin-panel/releases). Sein Image erscheint als
`ghcr.io/topicelite/te-admin-panel` mit diesen Tags:

| Tag | Zeigt auf |
|---|---|
| `<x.y.z>` (die Version von der Releases-Seite, ohne das führende `v`) | genau dieses Release; Vorabversionen (`1.2.0-rc.1`) bekommen nur dieses Tag |
| `<x.y>` | das neueste Bugfix-Release dieser Reihe |
| `latest` | das neueste endgültige Release |

Nimm das neueste Release von der Releases-Seite und leg es in `.env` mit `PANEL_VERSION` fest; dann
aktualisierst du nur, wenn du diese Zeile änderst ([Aktualisieren](#updating)). `latest` folgt
jedem Release von selbst, auch einem, dessen Notes vorher einen Handgriff verlangen.

**Vor dem ersten Release** ist die Releases-Seite leer und es gibt noch kein Image: Alles ist noch in
Entwicklung. Den Entwicklungsstand kannst du trotzdem ausprobieren, indem du das Image aus einem Checkout
des Repositorys selbst baust und `docker-compose.yml` und `.env.example` aus demselben Checkout nimmst:

```bash
git clone https://github.com/TopicElite/te-admin-panel.git && cd te-admin-panel
docker build -t te-admin-panel:dev .
```

Dann in `.env` `PANEL_IMAGE=te-admin-panel` und `PANEL_VERSION=dev` setzen. So ein Build meldet eine
`-SNAPSHOT`-Version und zeigt keinen Update-Hinweis. Er ist zum Ausprobieren gedacht, nicht für den
Betrieb einer Community: Zum Aktualisieren holst du den neuen Stand und baust neu, und keine Release-Notes
sagen dir, was sich geändert hat.

### Dateien holen

Du brauchst zwei Dateien aus dem Ordner `deploy/` des Release, das du installierst (auf GitHub: das Tag
des Release, `v<version>`): `docker-compose.yml` und `.env.example`. **`.env.example` beginnt mit einem
Punkt**: Linux und macOS blenden solche Dateien aus (`ls -a` zeigt sie, im Finder ⌘ ⇧ . ), und manche
Download-Dialoge lassen den Punkt weg. Kopiere sie in eine Datei, die genau `.env` heißt, neben
`docker-compose.yml` — Compose liest nur diesen Namen:

```bash
mkdir -p /opt/te-panel && cd /opt/te-panel
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/docker-compose.yml
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/.env.example
cp .env.example .env
chmod 600 .env                   # nur du liest sie: geheimer Schlüssel und Datenbank-Passwort
```

Unter Windows (PowerShell, im Ordner mit beiden Dateien):

```powershell
Copy-Item .env.example .env
```

`ls -a` (Linux, macOS) bzw. `Get-ChildItem -Force` (Windows) muss jetzt `.env` zeigen. Trag die Werte
nicht in `.env.example` ein: Diese Datei liest das Panel nie.

### `.env` ausfüllen

| Wert | Was du einträgst |
|---|---|
| `PANEL_SECRET_KEY` | die Ausgabe von `openssl rand -base64 32` (ohne OpenSSL: beliebige 32 Zufallsbytes in Base64). Sichere ihn mit der Datenbank ([Backups](#backups)) |
| `PANEL_OWNERS` | deine Discord-Nutzer-ID (Discord → Einstellungen → Erweitert → Entwicklermodus, dann Rechtsklick auf deinen Namen → Nutzer-ID kopieren); mehrere durch Kommas getrennt |
| `PANEL_BASE_URL` | die Adresse, die du im Browser eintippst, mit `http://` oder `https://`, mit Port, wenn er nicht 80/443 ist, ohne Schrägstrich am Ende ([unten](#adresse-und-port)) |
| `SPRING_DATASOURCE_PASSWORD` | **Mitgelieferte MariaDB:** ein selbst gewähltes Passwort, der Container legt die Datenbank damit an. **Vorhandene Datenbank:** das Passwort des Nutzers, den du fürs Panel anlegst ([vorhandene Datenbank](#mit-einer-vorhandenen-datenbank)) |
| `PANEL_VERSION` | die gewählte Version ([oben](#welche-version)); das `#` vor der Zeile entfernen |

Alles Weitere in `.env.example` ist optional und dort erklärt.

### Mit einer vorhandenen Datenbank

Die Compose-Datei startet eine eigene MariaDB. Willst du stattdessen einen MariaDB-, MySQL- oder
PostgreSQL-Server nutzen, den du schon betreibst — auf demselben Host oder einem anderen —, erledige vor
dem ersten `docker compose up` diese vier Schritte:

1. **Datenbank und Nutzer anlegen** mit dem Snippet für deinen Typ unter
   [Datenbanken](database.de.md#2-vorhandener-server-neue-datenbank-und-eigener-benutzer). Das Panel
   verbindet sich aus dem Container, der Host-Teil des Nutzers muss also zur Adresse des Compose-Netzes
   passen, nicht `localhost` sein (MariaDB/MySQL: `'te_panel'@'172.16.0.0/255.240.0.0'` oder `'%'`;
   PostgreSQL: eine Zeile in `pg_hba.conf` für `172.16.0.0/12`). Außerdem muss der Datenbankserver auf
   einer Adresse lauschen, die der Container erreicht, nicht nur auf `127.0.0.1` (`bind-address` bei
   MariaDB/MySQL, `listen_addresses` bei PostgreSQL). Die genauen Zeilen stehen unter
   [Datenbank auf dem Docker-Host](database.de.md#datenbank-auf-dem-docker-host).
2. **Drei Zeilen in `.env` ausfüllen** (das `#` davor entfernen):

   ```ini
   SPRING_DATASOURCE_URL=jdbc:mysql://host.docker.internal:3306/te_panel
   SPRING_DATASOURCE_USERNAME=te_panel
   SPRING_DATASOURCE_PASSWORD=<Passwort dieses Nutzers>
   ```

   Im Container sind `127.0.0.1` und `localhost` der Container selbst: Für eine Datenbank auf dem
   Docker-Host lautet die Adresse **`host.docker.internal`** (die mitgelieferte `docker-compose.yml` stellt
   den Namen auch unter Linux bereit). Eine Datenbank auf einem anderen Host behält ihren Namen oder ihre
   IP. Für MariaDB `jdbc:mariadb://…`, für PostgreSQL `jdbc:postgresql://…:5432/…`
   ([JDBC-URLs](database.de.md#verbindungseinstellungen)). `PANEL_DB_NAME` wird dann nicht gebraucht.
3. **Die mitgelieferte MariaDB aus `docker-compose.yml` entfernen:** den ganzen Dienst `mariadb:`, den
   Block `depends_on:` im Dienst `panel` und die Zeile `mariadb-data:` unter `volumes:` am Ende. Danach
   endet der Dienst `panel` und beginnt `volumes:` so (die Kommentare darunter bleiben):

   ```yaml
       logging:
         driver: json-file
         options:
           max-size: "20m"
           max-file: "5"

   volumes:
     panel-data:
   ```

4. **Datei prüfen:** `docker compose config --quiet` gibt nichts aus, wenn sie gültig ist, und
   `docker compose config --services` nennt nur noch `panel`.

Schon einmal mit der mitgelieferten MariaDB gestartet? Dann bleibt ihr Volume mit den alten Daten nach dem
Wechsel liegen. Läuft das Panel auf der neuen Datenbank, zeigt `docker volume ls` es als
`<Projekt>_mariadb-data`, und `docker volume rm <Projekt>_mariadb-data` löscht es — nur, wenn du den Inhalt
nicht mehr brauchst.

### Adresse und Port

Zwei Zeilen in `.env` bestimmen, wo das Panel erreichbar ist; beide sind auskommentiert und gelten dann
mit ihren Vorgaben:

| Zeile | Vorgabe | Bedeutung |
|---|---|---|
| `PANEL_BIND` | `127.0.0.1` | die Host-Adresse, auf der der Port veröffentlicht wird: `127.0.0.1` = nur von diesem Rechner aus |
| `PANEL_PORT` | `8080` | der Port auf dem Host; ändern, wenn `8080` belegt ist |

`PANEL_BASE_URL` muss genau dem entsprechen, was du im Browser öffnest, denn der Discord-Login schickt
dich dorthin zurück. Drei übliche Fälle:

| Fall | `.env` | Im Browser öffnen |
|---|---|---|
| **Server mit Reverse Proxy** (der Normalfall) | `PANEL_BASE_URL=https://panel.example.org`, `PANEL_BIND` und `PANEL_PORT` unverändert | `https://panel.example.org`; der Proxy zeigt auf `127.0.0.1:8080` ([Reverse Proxy](#reverse-proxy)) |
| **Test auf dem eigenen Rechner**, ohne Proxy | `PANEL_BASE_URL=http://localhost:8080` (mit deinem `PANEL_PORT`) | `http://localhost:8080` |
| **Test im eigenen Netz**, ohne Proxy | `PANEL_BIND=0.0.0.0`, `PANEL_BASE_URL=http://192.168.1.20:8080` (die Adresse des Hosts) und `PANEL_TRUSTED_PROXIES=` leer | `http://192.168.1.20:8080` |

Ohne TLS gehen Anmeldungen und Geheimnisse unverschlüsselt durchs Netz: die letzten beiden nur zum Testen
nutzen und den Port nie ins Internet freigeben. Sobald `PANEL_BIND` nicht `127.0.0.1` ist,
`PANEL_TRUSTED_PROXIES` leeren, sonst können Clients ihre Adresse fälschen ([Sicherheit](security.de.md#client-adresse)).

Im [Discord Developer Portal](https://discord.com/developers/applications) braucht deine Application
`<PANEL_BASE_URL>/login/oauth2/code/discord` als Redirect unter **OAuth2 → Redirects**, zum Beispiel
`http://localhost:8080/login/oauth2/code/discord`. Änderst du `PANEL_BASE_URL` später, ändere auch den
Redirect.

### Starten

```bash
docker compose up -d
docker compose logs -f panel     # auf "Started" warten, Einrichtungs-Code notieren
```

Beim ersten Start öffnest du das Panel, gibst den Einrichtungs-Code aus dem Log ein (er liegt auch im
Volume als `/data/setup-code`) und trägst deine Discord-Application ein.

**So sieht der erste Start aus.** Das Panel legt zuerst seine Tabellen an; das dauert meist eine bis
anderthalb Minuten, auf langsamen Rechnern (Docker Desktop, Datenbank wird gleichzeitig angelegt) zwei bis drei
(PostgreSQL ist schneller als MySQL). `Started` steht erst am Ende im Log, also bis dahin abwarten. Dabei stehen im Log Zeilen, die wie Fehler aussehen, aber
normal sind: `SQL Precondition failed. Expected '1' got '0'` (eine Änderung für einen anderen
Datenbanktyp wird übersprungen) und bei MariaDB/MySQL ein paar `WARN … Due to mariadb SQL limitations, … will lose primary key/autoincrement/not null settings`
(bei MySQL `mysql`; ein allgemeiner Hinweis von Liquibase; die Tabellen des Panels behalten ihre Schlüssel). Nur eine Zeile
mit `ERROR` und Stacktrace oder ein fehlendes `Started` heißt, dass etwas schiefging. Die Zeiten im Log
sind in **UTC** (`…Z`), egal welche Zeitzone der Host oder das Panel nutzt; die Seiten des Panels zeigen
die [Systemzeitzone](configuration.de.md#time-zone).

**Was wo liegt:**

| Pfad im Container | Volume / Mount | Inhalt |
|---|---|---|
| `/data` | `panel-data` | Alles, was das Panel schreibt: Einrichtungs-Code, Uploads, Ticket-Transkripte, Backups, bestätigte SSH-Host-Keys. Sichere es |
| `/ssh` | `./ssh`, nur lesbar | Private Schlüssel für Server auf anderen Hosts ([SSH](#spielserver-auf-anderen-hosts-ssh)) |
| `/servers/<name>` | deine FiveM-Ordner | Spielserver auf demselben Host ([unten](#spielserver-auf-demselben-host)) |

Der Container startet nur als root, um dem Panel-Nutzer die IDs `PUID`/`PGID` zu geben und ihm `/data`
zu übereignen; danach wechselt er endgültig zu diesem Nutzer (`PUID=0` wird abgelehnt). Die
Compose-Datei entzieht alle übrigen Capabilities und setzt `no-new-privileges`
([Sicherheit](security.de.md#docker)). Das Log geht nach stdout (`docker compose logs`), Docker rotiert es.

**Eine andere Datenbank:** [mit einer vorhandenen Datenbank](#mit-einer-vorhandenen-datenbank).

**Grenzen im Container.** Die Grafana-Konto-Verknüpfung ruft auf dem Host ein Hilfsprogramm über `sudo`
auf und funktioniert im Container nicht; der Rest des Grafana-Moduls schon ([Integrationen](integrations.de.md#konto-verknupfung-optional)).

## Als JAR mit systemd

Voraussetzungen: Linux mit systemd (unter Windows siehe [als Windows-Dienst](#als-windows-dienst)), eine Java-25-Laufzeit (neuere Java-Versionen sollten funktionieren)
und `ssh-keyscan` (Paket `openssh-client`), wenn das Panel Server per SSH verwaltet. `rsync` und `ssh` sind
freiwillig: Mit ihnen nehmen Deploy-Anfragen rsync, wo der Spielserver es auch hat, ohne sie kopieren sie Datei
für Datei. Eine
Headless-Laufzeit genügt, ein JDK braucht das Panel nicht:

| System | Befehl |
|---|---|
| Debian 13, und Ubuntu, wenn `apt-cache policy openjdk-25-jre-headless` eine Version zeigt | `apt install openjdk-25-jre-headless openssh-client rsync` |
| Andere | eine Java-25-Laufzeit deiner Distribution oder [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?version=25) (JRE) |

`java -version` muss danach 25 oder neuer melden.

### Dateien holen

Von der [Releases-Seite](https://github.com/TopicElite/te-admin-panel/releases) brauchst du die JAR mit
ihrer Prüfsumme, aus dem Ordner `deploy/` desselben Releases (Tag `v<version>`) die Unit und die Vorlage
der Einstellungen:

```bash
mkdir -p /root/te-panel && cd /root/te-panel
base=https://github.com/TopicElite/te-admin-panel
curl -fsSLO $base/releases/download/v<version>/te-admin-panel-<version>.jar
curl -fsSLO $base/releases/download/v<version>/te-admin-panel-<version>.jar.sha256
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/systemd/te-admin-panel.service
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/jar/panel.env.example
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/jar/start.sh
sha256sum -c te-admin-panel-<version>.jar.sha256      # muss "OK" melden
```

Die Unit startet das Panel über `start.sh`, das auch [Panel-Updates](#panel-update) ausführt.

### Datenbank

Leg zuerst die Datenbank und ihren Nutzer an, mit dem Snippet für deinen Typ unter
[Datenbanken](database.de.md#2-vorhandener-server-neue-datenbank-und-eigener-benutzer). Auf demselben Host
verbindet sich das Panel über `127.0.0.1`, der MariaDB-/MySQL-Nutzer ist also `'te_panel'@'localhost'`
([JAR auf demselben Host](database.de.md#3-die-jar-ohne-docker-betreiben)). Die Namen in `panel.env.example`
(`te_panel` für Datenbank und Nutzer) sind dieselben wie im Snippet.

### Installieren

Als root ausführen, im Ordner mit den heruntergeladenen Dateien:

```bash
# Nutzer ohne Login, Home = Datenordner
useradd --system --home-dir /var/lib/te-panel --shell /usr/sbin/nologin te-panel

# Programm
install -d -m 0755 /opt/te-panel
install -m 0644 te-admin-panel-<version>.jar start.sh /opt/te-panel/

# Einstellungen: systemd liest sie als root und reicht sie ans Panel weiter, sonst liest sie niemand
install -d -m 0700 /etc/te-panel
install -m 0600 panel.env.example /etc/te-panel/panel.env
openssl rand -base64 32          # → PANEL_SECRET_KEY in /etc/te-panel/panel.env
```

Fülle `/etc/te-panel/panel.env` jetzt aus (`nano /etc/te-panel/panel.env`): Datenbank-Passwort, geheimer
Schlüssel, Owner, öffentliche Adresse; URL und Nutzer passen schon zum Datenbank-Snippet. Dann der Dienst:

```bash
install -m 0644 te-admin-panel.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now te-admin-panel
journalctl -u te-admin-panel -f  # auf "Started" warten, Einrichtungs-Code notieren
```

Der Datenordner ist `/var/lib/te-panel` (systemd legt ihn an); dort schreibt das Panel neben dem Journal
auch seine Log-Datei (`logs/te-admin-panel.log`). Der erste Start dauert eine Weile und schreibt harmlose
Liquibase-Hinweise, alle Zeiten in UTC ([so sieht der erste Start aus](#starten)).

### Adresse und Port (JAR)

Das Panel lauscht auf `SERVER_ADDRESS:SERVER_PORT` aus `panel.env` (`127.0.0.1:8080`): nur vom Host
selbst erreichbar, richtig für einen [Reverse Proxy](#reverse-proxy) auf demselben Host. Für einen **Test
ohne Proxy** von einem anderen Rechner aus änderst du zwei Zeilen in `panel.env` und startest neu:

```ini
SERVER_ADDRESS=0.0.0.0
PANEL_BASE_URL=http://192.168.1.20:8080      # Adresse des Hosts und SERVER_PORT
```

`PANEL_TRUSTED_PROXIES` lässt du weg (in `panel.env.example` auskommentiert): Als JAR vertraut das Panel
dann nur Loopback, und das ist mit und ohne Proxy auf demselben Host richtig. Der Redirect im Discord
Developer Portal und die Warnung zu TLS gelten wie unter [Adresse und Port](#adresse-und-port).

### Ohne systemd

Für einen kurzen Test oder in `screen`/`tmux`: Leg die JAR, `start.sh` (aus `deploy/jar/`) und eine
ausgefüllte `panel.env` in einen Ordner und starte `./start.sh` als normaler Nutzer. Der Datenordner ist
dann `./data`. Liegen mehrere JARs im Ordner, startet `start.sh` die höchste Version (`1.10.0` vor `1.9.0`, ein
Release vor seinem `-SNAPSHOT`); eine Datei `current` daneben mit dem Dateinamen einer JAR wählt stattdessen diese.
Nichts startet das Panel neu, wenn es stoppt oder der Host neu startet — nimm auf einem
Server also die systemd-Unit.

### Härtung

Die Unit startet das Panel als `te-panel` ohne jede Capability, mit schreibgeschütztem System
(`ProtectSystem=strict`), ohne Zugriff auf `/home` (`ProtectHome=true`), mit eigenem `/tmp` und
`NoNewPrivileges`. [Sicherheit](security.de.md#betrieb-des-panels) erklärt die Einstellungen. Schreiben
darf es nur in seinen Datenordner — und in die Pfade, die du mit `ReadWritePaths` ergänzt:

```ini
# systemctl edit te-admin-panel
[Service]
ReadWritePaths=/srv/fivem/live /srv/fivem/test
```

FiveM-Ordner unter `/home` bleiben durch `ProtectHome=true` verborgen. Verschieb sie entweder (zum
Beispiel nach `/srv/fivem`) oder gib genau sie frei:

```ini
[Service]
ProtectHome=tmpfs
BindPaths=/home/fivem/server
```

`systemd-analyze security te-admin-panel` zeigt, was noch offen ist.

- **Starte das Panel nie als root.** Es schreibt Dateien in deine Spielserver; als root genügte ein
  Fehler, um alles auf dem Host zu überschreiben.
- **Geheimer Schlüssel:** `panel.env` enthält `PANEL_SECRET_KEY` und das Datenbank-Passwort — Modus
  `0600`, Besitzer root; systemd reicht die Werte ans Panel weiter. Sichere den Schlüssel getrennt vom
  Datenbank-Dump.
- **Grafana-Konto-Verknüpfung** ruft ein festes Hilfsprogramm über `sudo` auf, was `NoNewPrivileges`
  blockiert. Nur wenn du sie brauchst: `systemctl edit te-admin-panel` → `NoNewPrivileges=false` und
  `RestrictSUIDSGID=false`, und in sudoers genau diesen einen Befehl erlauben
  ([Integrationen](integrations.de.md#konto-verknupfung-optional)).

## Als Windows-Dienst

> **Unter Windows 11 getestet**, unter Windows Server 2022/2025 noch nicht. Die Dateien unten sind neu in
> 1.1.0; die Schritte liefen wie beschrieben unter Windows 11 mit WinSW 2.12.0 (Dienst startet, läuft als
> sein virtuelles Konto, Login, Dateizugriff, Deploy-Anfrage mit Rollback). Noch nicht getestet: Dienst
> stoppen und neu starten. Was das Panel dort kann und was nicht, steht unter
> [Windows](windows.de.md#panel-als-windows-dienst) — Deploy-Anfragen kopieren zum Beispiel Datei für Datei, weil Windows kein `rsync` hat.

Voraussetzungen: Windows Server 2019 oder neuer, oder Windows 10/11, mit

- einer Java-25-Laufzeit, zum Beispiel der JRE von
  [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?version=25) als MSI (im Installer „Set
  JAVA_HOME“ oder „Add to PATH“ wählen) — `java -version` muss 25 melden;
- Windows PowerShell 5.1 (Teil von Windows) oder PowerShell 7;
- [WinSW](https://github.com/winsw/winsw/releases) 2.x (`WinSW-x64.exe`, MIT-Lizenz), dem Dienst-Wrapper.
  Er gehört nicht zum Release; lade ihn selbst herunter;
- dem OpenSSH-Client (Windows-Feature „OpenSSH-Client“, auf aktuellen Versionen vorinstalliert), wenn das
  Panel Server über SSH verwaltet: **Host-Key abfragen** startet sein `ssh-keyscan`. Der Dateizugriff selbst
  läuft in Java (SFTP).

Das Panel liegt in einem Ordner, unten `C:\te-panel`: die JAR, `start.ps1`, `panel.env`, die Dienst-Datei
und der Datenordner `data`. `start.ps1` ist das Windows-Gegenstück zu `start.sh`: Es liest `panel.env`, setzt
`PANEL_DATA_DIR` (Standard `data` daneben) und verweigert den Start als Administrator oder SYSTEM. Der Dienst
startet genau dieses Skript, ein Test in der Konsole und der Dienst nutzen also dieselben Einstellungen.

### Dateien holen (Windows)

In **PowerShell als Administrator**:

```powershell
$v = '<version>'
$dir = 'C:\te-panel'
New-Item -ItemType Directory -Force $dir, "$dir\data", "$dir\logs" | Out-Null
Set-Location $dir
$base = 'https://github.com/TopicElite/te-admin-panel'
$raw = "https://raw.githubusercontent.com/TopicElite/te-admin-panel/v$v/deploy"
Invoke-WebRequest -UseBasicParsing "$base/releases/download/v$v/te-admin-panel-$v.jar" -OutFile "te-admin-panel-$v.jar"
Invoke-WebRequest -UseBasicParsing "$base/releases/download/v$v/te-admin-panel-$v.jar.sha256" -OutFile "te-admin-panel-$v.jar.sha256"
Invoke-WebRequest -UseBasicParsing "$raw/jar/start.ps1" -OutFile start.ps1
Invoke-WebRequest -UseBasicParsing "$raw/jar/panel.env.example" -OutFile panel.env
Invoke-WebRequest -UseBasicParsing "$raw/windows/te-admin-panel.xml" -OutFile te-admin-panel.xml
# muss True ausgeben
(Get-FileHash "te-admin-panel-$v.jar" -Algorithm SHA256).Hash -eq ((Get-Content "te-admin-panel-$v.jar.sha256") -split '\s+')[0]
```

Speichere `WinSW-x64.exe` aus den WinSW-Releases als `C:\te-panel\te-admin-panel.exe`: WinSW liest die
XML-Datei mit demselben Namen.

Leg die Datenbank wie unter [Datenbank](#datenbank) an; ein MariaDB, MySQL oder PostgreSQL für Windows auf
demselben Rechner geht genauso. Dann füllst du `panel.env` aus (`notepad C:\te-panel\panel.env`), wie beim
JAR mit systemd. Ein geheimer Schlüssel für `PANEL_SECRET_KEY`:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

`PANEL_DATA_DIR` lässt du weg (dann `C:\te-panel\data`). `JAVA_HOME` darf in `panel.env` stehen, wenn Java
nicht im System-`PATH` liegt.

### Dienst einrichten

Weiter als Administrator, in `C:\te-panel`:

```powershell
.\te-admin-panel.exe install
# eigenes virtuelles Konto statt LocalSystem: kein Passwort, keine Rechte außer den unten vergebenen
sc.exe config te-admin-panel obj= "NT SERVICE\te-admin-panel"

# den Ordner lesen nur Administratoren, SYSTEM und der Dienst (panel.env enthält die Geheimnisse) …
icacls C:\te-panel /inheritance:r /grant:r "*S-1-5-32-544:(OI)(CI)F" "*S-1-5-18:(OI)(CI)F" "NT SERVICE\te-admin-panel:(OI)(CI)RX"
# … und schreiben darf der Dienst nur in seine Daten- und Log-Ordner
icacls C:\te-panel\data /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
icacls C:\te-panel\logs /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"

Start-Service te-admin-panel
Get-Content C:\te-panel\logs\te-admin-panel.out.log -Wait   # auf "Started" warten, Einrichtungscode notieren
```

Ohne die Zeile `sc.exe config` läuft der Dienst als LocalSystem, und `start.ps1` verweigert den Start. Der
Dienst startet automatisch (verzögert, nach einer Datenbank auf demselben Rechner) und wird bei einem Fehler
neu gestartet. In `logs\` steht die Konsolenausgabe; die eigene Logdatei des Panels ist
`data\logs\te-admin-panel.log`. Der Einrichtungscode steht auch in `data\setup-code`.

Adresse und Port gehen wie unter [Adresse und Port (JAR)](#adresse-und-port-jar). Für einen Test ohne Proxy
mit `SERVER_ADDRESS=0.0.0.0` muss auch die Windows-Firewall den Port durchlassen:
`New-NetFirewallRule -DisplayName "TE Admin Panel" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow`.

### Ordner und SSH-Schlüssel für den Dienst

Das virtuelle Konto `NT SERVICE\te-admin-panel` darf nur, was du ihm freigibst — das Gegenstück zu
`ReadWritePaths` in der systemd-Unit. Für Spielserver auf demselben Rechner:

```powershell
icacls C:\FXServer\server-data /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
icacls C:\FXServer\txData /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
```

In den Server-Einstellungen trägst du solche Ordner mit Schrägstrichen ein: `C:/FXServer/server-data/resources`.

Ein SSH-Schlüssel für Server auf anderen Hosts kommt nach `C:\te-panel\data\keys\`. Lesen soll ihn
nur der Dienst:

```powershell
icacls C:\te-panel\data\keys\id_ed25519 /inheritance:r /grant:r "NT SERVICE\te-admin-panel:R"
```

In den Server-Einstellungen ist der Schlüsselpfad dann `C:/te-panel/data/keys/id_ed25519`. Der
Schlüsselpfad darf keine Leerzeichen enthalten (das Serverformular lehnt sie ab), halte den Panel-Ordner also
frei davon.

### Starten, aktualisieren, entfernen

- **Ohne Dienst**, für einen kurzen Test: als normaler Nutzer (nicht als Administrator) in `C:\te-panel`
  `powershell -ExecutionPolicy Bypass -File .\start.ps1`. Strg+C beendet es.
- **Neu starten** nach einer Änderung an `panel.env`: `Restart-Service te-admin-panel`.
- **Aktualisieren:** mit einem Klick im Dashboard ([Panel-Update](#panel-update)) oder von Hand:
  `Stop-Service te-admin-panel`, neue JAR wie oben holen und prüfen, `Start-Service te-admin-panel`. `start.ps1`
  startet die höchste Version der `te-admin-panel-*.jar` (ein Release vor seinem `-SNAPSHOT`), die alte JAR kann also
  für den Rückweg liegen bleiben; eine bestimmte startet, wenn ihr Dateiname in einer Datei `current` im App-Ordner
  steht (`current` löschen = wieder die höchste Version).
- **Entfernen:** `Stop-Service te-admin-panel`, dann `.\te-admin-panel.exe uninstall`.

- **Starte das Panel nie als Administrator.** Es schreibt Dateien in deine Spielserver; mit
  Administratorrechten genügte ein Fehler, um alles auf dem Rechner zu überschreiben.
- **Grafana-Konto-Verknüpfung** braucht `sudo` und geht unter Windows nicht
  ([Integrationen](integrations.de.md#konto-verknupfung-optional)).

## Mehrere Panels auf einem Host

Zwei Installationen auf einem Rechner, etwa ein Test-Panel neben dem Live-Panel, laufen nebeneinander, solange
jede ihren eigenen Namen, Port und ihre eigenen Daten hat:

- **Compose-Projektname.** `docker-compose.yml` nennt das Projekt `te-admin-panel`; eine zweite Kopie in einem
  anderen Ordner mit demselben Namen übernähme Container und Volumes der ersten. Gib der zweiten in ihrer `.env`
  einen eigenen Namen: `COMPOSE_PROJECT_NAME=te-admin-panel-test` (oder starte sie mit
  `docker compose -p te-admin-panel-test …`, dann braucht jeder spätere Befehl dasselbe `-p`). Die Volumes
  heißen dann `te-admin-panel-test_panel-data` usw., das Netz `te-admin-panel-test_default`.
- **Port und Adresse.** Eigener `PANEL_PORT` und die passende `PANEL_BASE_URL`
  ([Adresse und Port](#adresse-und-port)); hinter einem Reverse Proxy ein eigener Host-Name.
- **Sitzungs-Cookie.** Browser führen Cookies je Host-Name, nicht je Port: `localhost:8080` und
  `localhost:8090` teilen sie sich. Deshalb benennt jede Installation ihr Sitzungs-Cookie selbst, `TE_SESSION_`
  und acht zufällige Zeichen, beim ersten Start gewählt und in ihrer Datenbank gemerkt — zwei Panels in einem
  Browser melden sich so nicht gegenseitig ab. Dafür ist nichts zu tun; einen eigenen Namen setzt
  `PANEL_SESSION_COOKIE=<name>` in der `.env` (JAR: `panel.env`; Springs `SERVER_SERVLET_SESSION_COOKIE_NAME` geht auch und gewinnt). Zwei Instanzen an **derselben**
  Datenbank teilen sich ihre Sitzungen und damit auch den Namen.

Ältere Versionen des Panels nannten das Cookie überall `SESSION`. Nach einem Update nimmt das Panel es noch an,
bis es abläuft (ein Tag), und schreibt beim nächsten Login den neuen Namen — niemand wird abgemeldet. Erscheint
in einem Browser immer wieder „Abgemeldet“, schreibt ein älteres Panel unter demselben Host-Namen noch `SESSION`:
aktualisiere es, oder öffne eines der beiden unter einem anderen Host-Namen (`127.0.0.1` statt `localhost`).

## Reverse Proxy

Das Panel spricht reines HTTP. Davor gehört ein Reverse Proxy, der TLS terminiert und
`X-Forwarded-Proto` und `X-Forwarded-For` mitschickt; das Panel vertraut diesen Headern
(`server.forward-headers-strategy=framework`), es darf also **nur** über den Proxy erreichbar sein.
Lass es auf `127.0.0.1` (der Standard der Compose-Datei und von `panel.env.example`).

Für die Client-Adresse (Rate-Limits, Logs, die IP-Prüfung der Bridge) glaubt das Panel
`X-Forwarded-For` nur von einem vertrauenswürdigen Proxy. Als JAR hinter einem Proxy auf demselben Host
ist nichts zu tun (Loopback gilt als vertrauenswürdig). In Docker erreicht ein Proxy auf dem Host den
Container über das Gateway des Compose-Netzes; `deploy/.env.example` setzt deshalb
`PANEL_TRUSTED_PROXIES=gateway`, das das Panel beim Start durch die Adresse dieses Gateways ersetzt (das
Startprotokoll zeigt sie) — behalte das nur, solange `PANEL_BIND` auf `127.0.0.1` steht
([Sicherheit](security.de.md#client-adresse)). Läuft dein Proxy selbst als Container, siehe
[unten](#proxy-als-container).

`PANEL_BASE_URL` muss genau die Adresse sein, die deine Nutzer öffnen (`https://panel.example.org`):
Daraus baut das Panel die Login-Weiterleitung und jeden Link, den es nach Discord schickt.

**Caddy** (holt sich selbst ein Zertifikat):

```caddyfile
panel.example.org {
    reverse_proxy 127.0.0.1:8080
}
```

**nginx:**

```nginx
server {
    listen 443 ssl;
    http2 on;
    server_name panel.example.org;
    ssl_certificate     /etc/letsencrypt/live/panel.example.org/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/panel.example.org/privkey.pem;

    client_max_body_size 70m;    # Uploads bis 64 MB (Importe, Item-Bilder)

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $http_host;   # behält einen Nicht-Standard-Port
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        # Live-Updates (Dashboard, Live-Karte, Deploy-Fortschritt) sind Server-Sent Events
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_buffering off;
        proxy_read_timeout 1h;
    }
}
```

Trag im Discord Developer Portal `<PANEL_BASE_URL>/login/oauth2/code/discord` als Redirect ein.

### Proxy als Container

Läuft der Reverse Proxy als Container neben dem Panel, erreicht er das Panel im Compose-Netz statt über
einen veröffentlichten Port:

- `ports:` beim Dienst `panel` entfernen: Nur der Proxy veröffentlicht einen Port;
- dem Netz ein festes Subnetz und dem Proxy eine feste Adresse geben und **nur diese Adresse** in
  `PANEL_TRUSTED_PROXIES` eintragen — nie das Netz und nie sein Gateway. Bei Docker Desktop, rootless Docker
  oder dem userland-proxy erreicht jeder Client den Proxy über das Gateway, und ein vertrautes Gateway ließe
  Clients ihre Adresse wählen ([Sicherheit](security.de.md#client-adresse));
- der Proxy leitet an `panel:8080` weiter.

In `docker-compose.yml` (Ergänzungen zur Datei aus `deploy/`):

```yaml
services:
  panel:
    # ports: entfernt — nur über den Proxy erreichbar

  proxy:
    image: nginx:stable
    ports:
      - "443:443"
    volumes:
      - ./nginx.conf:/etc/nginx/conf.d/panel.conf:ro
      - /etc/letsencrypt:/etc/letsencrypt:ro
    networks:
      default:
        ipv4_address: 172.28.0.10
    depends_on: [panel]

networks:
  default:
    ipam:
      config:
        - subnet: 172.28.0.0/16
```

In `.env`: `PANEL_TRUSTED_PROXIES=172.28.0.10`. Im nginx-Block oben wird `proxy_pass` zu
`http://panel:8080`. Wähl ein Subnetz, das kein anderes Netz auf dem Host nutzt. Das Startprotokoll zeigt
`Trusted proxies for X-Forwarded-For: …`; eine Warnung dort über ein Netz, das das Gateway enthält, heißt:
Die Liste ist zu weit.

## Spielserver

Das Panel erreicht einen Spielserver auf bis zu vier Wegen: über die **Bridge-Resource** und die
**Spiel-Datenbank** für Spielerdaten, über **txAdmin** für Start/Stopp und die Konsole und über den
**Dateizugriff** (lokaler Ordner oder SSH) für Config-Dateien, generierte Lua-Dateien und
Deploy-Anfragen. All das richtest du je Server unter **Einstellungen → Server** ein
([Server](servers.de.md)). Welchen der folgenden Aufbauten du wählst, ändert nur den Dateizugriff.

Auf dem Spielserver nimmt die Bridge-Resource `te_bridge` nur ihre Geheimnisse aus der `server.cfg`,
immer mit `set` (nie `setr`, das schickt eine ConVar an jeden Client): `te_bridge_url`, `te_bridge_key`,
`te_bridge_allowed_ips` und, falls genutzt, `te_bridge_cheaterstats_token`. Alles andere — Debug-Ausgabe,
Framework, welches Tank-, Schlüssel- oder Inventar-Skript sie nutzt — ist eine Einstellung in
`te_bridge/config/config.lua`, die kein Update überschreibt ([te_bridge](bridge.de.md#einstellungen)). Den
Schlüssel liefert **Schlüssel erzeugen** auf der Server-Seite. `te_staff`, das Staff-Menü im Spiel, ist
optional und liegt dem Release als `te_staff-<version>.zip` bei; das Panel arbeitet ohne es ([te_staff](te-staff.de.md)).
Die `server.cfg` und jede andere `.cfg` als UTF-8 **ohne BOM** speichern: `Set-Content` der PowerShell schreibt
eins, und FXServer antwortet für die erste Zeile `No such command set` ([warum](bridge.de.md#verbinden)).

**Panel in Docker:** Die Anfragen der Bridge kommen im Container vom Gateway des Compose-Netzes an, nicht
vom Host der Bridge-Adresse, und das Panel lehnt sie ab, bis dieser Absender erlaubt ist. Die
Server-Seite zeigt die abgelehnte Adresse unter **Anfragen der Bridge** und erlaubt sie mit einem Klick;
[te_bridge → Panel in Docker, hinter NAT oder Proxy](bridge.de.md#panel-in-docker-hinter-nat-oder-proxy)
beschreibt beide Richtungen.

Woher te_bridge kommt (das Release-Asset `te_bridge-<version>.zip`), welche Adresse für deinen Aufbau in
`te_bridge_url` und ins Panel gehört, und eine Checkliste für beide Richtungen:
[te_bridge → Installation](bridge.de.md#installation).

### Spielserver auf demselben Host

**Ein Server.** Das Panel liest und schreibt die Ordner des Servers direkt.

- *JAR:* Nimm den FiveM-Ordner in `ReadWritePaths` auf (siehe oben) und gib `te-panel` Schreibrechte,
  entweder indem FXServer unter demselben Nutzer läuft oder über eine gemeinsame Gruppe:

  ```bash
  usermod -aG fivem te-panel
  chmod -R g+rwX /srv/fivem/server && find /srv/fivem/server -type d -exec chmod g+s {} +
  ```

  Im Panel: Dateizugriff **Lokaler Ordner**, Ordner `resources/` `/srv/fivem/server/resources`.
- *Docker:* Binde den Ordner in den Container ein und nimm den Pfad darin:

  ```yaml
  # docker-compose.yml, Dienst panel
  volumes:
    - /srv/fivem/server:/servers/live
  ```

  Setz `PUID`/`PGID` in `.env` auf den Besitzer der FiveM-Dateien (`id fivem`). Im Panel: Dateizugriff
  **Lokaler Ordner**, Ordner `resources/` `/servers/live/resources`.

  Läuft der Spielserver selbst in Docker und liegen seine Dateien in einem **benannten Volume** (nicht in
  einem Host-Ordner), bindest du stattdessen dieses Volume ein. `docker volume ls` zeigt seinen Namen
  (Compose setzt den Projektnamen davor, zum Beispiel `fivem_txdata`); trag es am Ende von
  `docker-compose.yml` als `external` ein, dort steht dieses Beispiel auskommentiert:

  ```yaml
  services:
    panel:
      volumes:
        - fivem-test:/servers/test
  volumes:
    fivem-test:
      external: true
      name: fivem_txdata
  ```

  `PUID`/`PGID` sind dann der Besitzer der Dateien im Volume
  (`docker run --rm -v fivem_txdata:/v alpine stat -c '%u:%g' /v`).

Spiel-Datenbank und txAdmin werden über Host und Port angesprochen. Aus einem Container heraus ist
`127.0.0.1` der Container selbst: Nimm `host.docker.internal`, den Host aus Sicht des Containers, und lass
MariaDB und txAdmin auf einer Adresse lauschen, die der Container erreicht (nicht nur `127.0.0.1`).
Docker Desktop kennt den Namen von selbst; unter Linux liefert ihn die Zeile
`extra_hosts: ["host.docker.internal:host-gateway"]`, die die mitgelieferte `docker-compose.yml` schon
enthält. Nimm sie nur heraus, wenn das Panel den Host nie erreichen soll.

**Zwei Server** (ein Testserver und ein Live-Server, der übliche Aufbau): Richte beide wie oben ein —
zwei Ordner, zwei Mounts oder zwei Einträge in `ReadWritePaths` — und trag beide im Panel ein, einen
mit der Art `TEST`, einen mit der Art `LIVE`. Markier den Live-Server als **Hauptserver**: Seine
Spiel-Datenbank und seine Bridge bedienen die Spielerseiten. Mit diesen beiden kopieren
Deploy-Anfragen vom Test- auf den Live-Server, und generierte Dateien (Items, Shops, Garagen) landen
zuerst auf dem Testserver ([Rollen](servers.de.md#aufgaben)). Rechte werden je Art vergeben, Test und Live
kannst du also verschiedenen Leuten geben.

### Spielserver auf anderen Hosts (SSH)

Für einen Server auf einem anderen Host nutzt das Panel SSH; Mischen ist kein Problem (Testserver
lokal, Live-Server per SSH oder umgekehrt). Deploy-Anfragen zwischen zwei SSH-Servern laufen über den
Panel-Host; die Server müssen einander nicht erreichen.

1. Leg auf dem Panel-Host einen Schlüssel ohne Passphrase an:

   ```bash
   # JAR: unterhalb des Datenordners (die Unit verbirgt /home)
   install -d -m 0700 -o te-panel -g te-panel /var/lib/te-panel/keys
   sudo -u te-panel ssh-keygen -t ed25519 -N '' -C te-admin-panel -f /var/lib/te-panel/keys/id_ed25519
   # Docker: neben docker-compose.yml, lesbar für PUID
   mkdir -p ssh && ssh-keygen -t ed25519 -N '' -C te-admin-panel -f ssh/id_ed25519 && chown -R 1000:1000 ssh && chmod 700 ssh
   ```

   **Ein vorhandener Schlüssel** geht auch, solange er keine Passphrase hat: Kopier den privaten
   Schlüssel unter beliebigem Namen nach `ssh/` (Docker) bzw. in den Ordner `keys` (JAR) und trag diesen
   Namen als Schlüsselpfad ein. Mit Docker muss der Panel-Nutzer (`PUID`) die Datei im Container lesen
   können:

   | Host | Rechte |
   |---|---|
   | Linux | `chown -R <PUID>:<PGID> ssh && chmod 700 ssh && chmod 600 ssh/*` (`1000:1000`, solange du `PUID`/`PGID` nicht geändert hast) |
   | Docker Desktop (Windows, macOS) | Besitzer und Rechte der Host-Datei kommen nicht eins zu eins im Container an; nichts einzustellen, solange die Prüfung unten klappt. Klappt sie nicht, setz `PUID`/`PGID` in `.env` auf deine eigenen IDs (`id -u`, `id -g`, macOS) und erstelle den Container neu |

   Prüf es im Container mit dem Panel-Nutzer; der Befehl gibt den öffentlichen Schlüssel aus oder sagt,
   warum ssh die Datei nicht nimmt (`Permission denied`, `UNPROTECTED PRIVATE KEY FILE`):

   ```bash
   docker compose exec --user 1000:1000 panel ssh-keygen -y -f /ssh/id_ed25519
   ```

   Unter Windows in der **PowerShell** ausführen. Git Bash schreibt `/ssh/id_ed25519` in einen
   Windows-Pfad um (`C:/Program Files/Git/ssh/…: No such file`); dort `MSYS_NO_PATHCONV=1 ` vor den Befehl
   setzen.

2. Trag auf dem Spielserver `id_ed25519.pub` in `~/.ssh/authorized_keys` des Nutzers ein, dem die
   FiveM-Dateien gehören. Der Spielserver braucht nur seinen SSH-Server mit SFTP (bei OpenSSH von Haus
   aus an); ist dort `rsync` installiert, gehen Deploy-Anfragen schneller. Ein Spielserver unter Windows nutzt
   den OpenSSH-Server von Windows; für ein Administratorkonto gehört der Schlüssel stattdessen nach
   `C:\ProgramData\ssh\administrators_authorized_keys`, unter Windows 11 getestet
   ([FXServer unter Windows](windows.de.md#openssh-server-einrichten)).
3. Im Panel: Dateizugriff **SSH**, Host, Port, Nutzer und Schlüsselpfad (JAR:
   `/var/lib/te-panel/keys/id_ed25519`, Docker: `/ssh/id_ed25519`).
4. **Host-Key abfragen**, einen Fingerabdruck **auf dem Spielserver** vergleichen, dann **bestätigen**.
   Ohne bestätigten Host-Key verbindet sich das Panel nicht. Auf dem Spielserver listet dieser Befehl die
   Fingerabdrücke aller seiner Host-Keys, egal wo sie liegen (mit dem Port, auf dem sshd dort lauscht,
   meist 22, auch wenn das Panel ihn über einen weitergeleiteten Port erreicht):

   ```bash
   ssh-keyscan -p 22 127.0.0.1 | ssh-keygen -lf -
   ```

   Die Server-Seite zeigt denselben Befehl mit dem eingetragenen Port (und mit 22, wenn der abweicht); [SSH](servers.de.md#ssh) nennt
   einen Weg über die Schlüsseldateien.

Schränk den Schlüssel auf dem Spielserver ein, wenn du kannst, zum Beispiel mit
`from="<IP des Panel-Hosts>"` davor in `authorized_keys`.

Für Spiel-Datenbank und txAdmin eines entfernten Servers ist ein privates Netz oder VPN zwischen den
Hosts besser, als ihre Ports zum Internet zu öffnen.

## Neu starten, stoppen, Änderungen übernehmen { #restart }

Änderungen an `.env`, `panel.env` oder `PANEL_OWNERS` wirken erst, wenn das Panel neu startet.
Einstellungen im Panel selbst brauchen keinen Neustart.

| Was | Docker (im Ordner mit `docker-compose.yml`) | JAR mit systemd |
|---|---|---|
| Neu starten, Einstellungen unverändert | `docker compose restart panel` | `systemctl restart te-admin-panel` |
| **Geänderte `.env` / `panel.env` übernehmen** | `docker compose up -d` — `restart` behält die alten Werte, weil Compose `.env` nur beim Anlegen des Containers liest | `systemctl restart te-admin-panel` |
| Geänderte `docker-compose.yml` / Unit übernehmen | `docker compose up -d` | `systemctl daemon-reload && systemctl restart te-admin-panel` (`systemctl edit` lädt selbst neu) |
| Stoppen | `docker compose stop` (oder `docker compose down`; beide behalten die Volumes — nie `-v` anhängen, das löscht die Daten) | `systemctl stop te-admin-panel` |
| Wieder starten | `docker compose up -d` | `systemctl start te-admin-panel` |
| Status und Log | `docker compose ps`, `docker compose logs -f panel` | `systemctl status te-admin-panel`, `journalctl -u te-admin-panel -f` |

Ohne systemd (`start.sh`): `Strg+C` stoppt das Panel, `./start.sh` startet es mit der aktuellen
`panel.env`.

Ein Neustart meldet niemanden ab: Die Sitzungen liegen in der Panel-Datenbank.

## Aktualisieren { #updating }

Das Panel zeigt Ownern und Admins auf dem Dashboard, wenn ein neueres Release erschienen ist; dafür
fragt es zweimal am Tag die Releases-API von GitHub und schickt sonst nichts
([Update-Prüfung](configuration.de.md#update-prufung), abschaltbar).

Lies zuerst die Release Notes: Sie sagen, wann ein Update mehr braucht, als das Programm zu ersetzen.

- *Docker:* `PANEL_VERSION` in der `.env` auf die neue Version setzen (mit `latest` musst du nichts
  ändern), dann `docker compose pull && docker compose up -d`. *Seit 1.2.0* zeigt die Update-Karte auf dem
  Dashboard diese Befehle zum Kopieren, für eine Shell und für PowerShell, samt Sicherung der Datenbank: mit dem
  Dienst `mariadb` der Compose-Datei läuft `mariadb-dump` in diesem Container, mit einer anderen Datenbank das
  Werkzeug ihrer Art (`mariadb-dump`, `mysqldump`, `pg_dump`), das nach dem Passwort fragt. Den eigenen Container
  aktualisiert das Panel nie.
- *JAR:* *seit 1.2.0* mit einem Klick im Dashboard, siehe [unten](#panel-update). Von Hand: Lade das neue JAR und
  seine `.sha256` aus dem Release herunter, prüfe es mit `sha256sum -c te-admin-panel-<version>.jar.sha256`, leg es
  nach `/opt/te-panel/` (`start.sh` nimmt die höchste Version) und starte mit `systemctl restart te-admin-panel` neu.

Das Panel aktualisiert sein Datenbankschema beim Start. **Sichere die Panel-Datenbank vor jedem
Update**; sobald sich das Schema geändert hat, gibt es keinen automatischen Weg zurück zu einer älteren
Version.

### Panel-Update mit einem Klick { #panel-update }

*Seit 1.2.0, nur JAR-Installationen.* Läuft das Panel über `start.sh` (Linux, die systemd-Unit oben) oder
`start.ps1` (Windows, WinSW), bietet die Update-Karte dem Owner **Jetzt einspielen**. Das Panel lädt die JAR dann nur
aus dem offiziellen Release und prüft ihre SHA-256 und Build-Attestation, sichert seine Datenbank nach
`<data>/update/backup/panel-<alte Version>-<Zeit>.sql.gz` (nur Zeilen, jede der drei Datenbanken, ohne Dump-Werkzeug;
die letzten drei bleiben), legt die JAR in den App-Ordner und startet sich über das Startskript neu (Exit-Code 75).
Es wartet, solange ein Deploy, ein Resource-Update, ein Import oder eine Massen-Entbannung läuft.
**Einstellungen → Betrieb → Panel-Updates mit einem Klick**: aus (Standard, zuerst einschalten), per Klick des Owners oder zusätzlich
Patch-Releases (`x.y.Z`) von selbst in einer gewählten Stunde; Minor- und Major-Releases brauchen immer den Klick.

Der App-Ordner ist `PANEL_APP_DIR`: `/var/lib/te-panel/app` in der systemd-Unit, `%BASE%\app` in der WinSW-Datei
(dort dem Dienstkonto Änderungsrechte geben, siehe Kommentar in der Datei); die JAR aus dem Release bleibt, wo sie
ist. Ältere Unit? Übernimm `ExecStart`, `PANEL_APP_DIR` und die Startgrenze aus
[`te-admin-panel.service`](../deploy/systemd/te-admin-panel.service) und installiere `start.sh`, sonst zeigt die
Karte weiter die Schritte von Hand.

Startet die neue JAR nicht:

- **Bevor sie die Datenbank geändert hat** (kein neues Liquibase-Changeset, etwa bei einer falschen Einstellung),
  geht das Startskript von selbst zur vorigen JAR zurück, und das Dashboard sagt es.
- **Nach einem Changeset** versucht es noch einmal und hört dann auf: Die alte JAR kennt das neue Schema nicht. Geh
  mit `--rollback` zur alten JAR zurück, lass sie ihr Schema in einer leeren Datenbank anlegen und spiel dann die
  Sicherung ein:

```bash
systemctl stop te-admin-panel
sudo -u te-panel env PANEL_DATA_DIR=/var/lib/te-panel PANEL_APP_DIR=/var/lib/te-panel/app \
  /bin/sh /opt/te-panel/start.sh --env-from-service --rollback
# Datenbank löschen und neu anlegen (Schnipsel in docs/database.de.md), dann:
systemctl start te-admin-panel      # die alte JAR legt ihr Schema an; auf "Started" warten
systemctl stop te-admin-panel
gunzip -c /var/lib/te-panel/update/backup/panel-<alt>-<zeit>.sql.gz | mariadb -u te_panel -p te_panel
systemctl start te-admin-panel
```

Unter Windows dasselbe mit `start.ps1 --rollback` im Panel-Ordner. Für PostgreSQL `psql -U te_panel te_panel` statt
`mariadb`. Die Sicherung enthält nur Zeilen und leert jede Tabelle,
bevor sie sie füllt, deshalb passt sie auch auf das Schema, das die alte JAR gerade angelegt hat.

### te-Resources { #updating-resources }

*Seit 1.2.0.* Die te-Resources eines Testservers lassen sich aus dem Panel aktualisieren, ein Live-Server übernimmt
ein getestetes Update zum nächsten Neustart: **Updates** im Menü
vergleicht, was läuft, mit den offiziellen Releases, lädt ein Release nur aus den offiziellen Repositories, prüft
seine SHA-256 und seine Build-Attestation (Sigstore), zeigt den Plan, behält die Dateien des Betreibers
(`config.lua`, `*.local.lua`, was die Resource in [`te_update_keep`](bridge-api.de.md#update-keep) nennt), sichert
den Ordner und lässt sich zurücknehmen ([Handbuch](handbook/txadmin.de.md#updates)). Dafür braucht es
Dateizugriff mit Schreibrecht auf den `resources`-Ordner des Servers und ausgehendes HTTPS zu `github.com`,
`api.github.com`, `release-assets.githubusercontent.com` und `tuf-repo-cdn.sigstore.dev`. Ohne GitHub-Token erlaubt
die Attestations-API 60 Anfragen je Stunde; ein Token (ohne Berechtigungen) gehört unter **Einstellungen → Betrieb**.

## Backups

| Was | Warum |
|---|---|
| Panel-Datenbank | Alles, was das Panel weiß |
| Datenordner (`/data` oder `/var/lib/te-panel`) | Uploads, Transkripte, Backups von Deploys und Charakteren, bestätigte Host-Keys |
| `PANEL_SECRET_KEY` | Ohne ihn lassen sich gespeicherte Geheimnisse (Bot-Token, Passwörter, API-Keys) nicht entschlüsseln. Bewahr ihn getrennt vom Datenbank-Backup auf |

## Release prüfen

Jedes Release auf GitHub enthält die JAR, ihre SHA-256-Prüfsumme und eine Software-Stückliste
(CycloneDX), dazu die FiveM-Resources als `te_bridge-<version>.zip`, `te_staff-<version>.zip`,
`te_jobs-<version>.zip` und `te_world-<version>.zip`, jede mit Prüfsumme und Build-Provenienz wie die JAR.
Images sind mit cosign signiert (keyless, Identität von GitHub Actions; prüfen mit cosign 3 oder neuer, ältere
Versionen melden „no signatures found“) und tragen die Build-Provenienz von Docker Buildx im Image selbst. Ab 1.1.0
hat das Image zusätzlich eine GitHub-Build-Attestierung in der Registry, `gh attestation` gilt dann für die JAR, die
ZIPs und das Image:

```bash
cosign verify ghcr.io/topicelite/te-admin-panel:<version> \
  --certificate-identity-regexp '^https://github.com/TopicElite/te-admin-panel/' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
gh attestation verify te-admin-panel-<version>.jar --repo TopicElite/te-admin-panel
gh attestation verify oci://ghcr.io/topicelite/te-admin-panel:<version> -R TopicElite/te-admin-panel
```

Dazu hängt am Release `versions.json` mit der Version jeder Resource des Releases; te_bridge liest die Datei, um
Updates in der Server-Konsole zu melden.
