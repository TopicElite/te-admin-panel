# Entwicklung mit Docker

Diese Anleitung richtet mit Docker Compose eine lokale Entwicklungsumgebung für das TE Admin Panel ein:
das Panel selbst, eine Panel-Datenbank und auf Wunsch einen FiveM-Testserver mit txAdmin und eigener
Spiel-Datenbank.

Alle Dateien liegen in `docker/dev/`:

| Datei | Zweck |
|---|---|
| `compose.yml` | Dienste und Profile |
| `.env.example` | Jede Einstellung, die das Panel heute braucht, mit Platzhaltern — nach `.env` kopieren |
| `ssh/` (legst du an) | Schreibgeschützt unter `/ssh` im Panel-Container eingehängt (SSH-Keys, `known_hosts`) |

Das Image selbst entsteht aus dem `Dockerfile` im Wurzelverzeichnis des Repositorys.

## Voraussetzungen

- Docker Engine 24+ oder Docker Desktop mit **Compose v2.24+** (`docker compose version`).
- Etwa 4 GB Arbeitsspeicher für Docker. Den größten Teil davon braucht der Gradle-Build im Image.
- Eine eigene Discord-Anwendung für den Login (OAuth2-Client-ID und -Client-Secret). Ein Bot und ein
  Discord-Server (Guild) sind optional: Das Panel startet auch ohne sie ([Discord](discord.de.md)).
- Für den FiveM-Testserver: einen Cfx.re-Lizenzschlüssel von
  <https://portal.cfx.re/servers/registration-keys> und einen FiveM-Client zum Beitreten.

Die Befehle unten funktionieren in Bash und in PowerShell, wenn nichts anderes dabeisteht. Unter Windows
lies zuerst [Windows](#windows).

## Schnellstart

```bash
cp docker/dev/.env.example docker/dev/.env
# docker/dev/.env anpassen: PANEL_SECRET_KEY, PANEL_OWNERS und die beiden Datenbank-Passwörter
docker compose -f docker/dev/compose.yml up --build
```

Setz **beide** Passwörter (`SPRING_DATASOURCE_PASSWORD`, `FIVEM_DB_PASSWORD`) vor dem ersten Start:
Die Datenbank-Container übernehmen sie nur, wenn sie ihr Volume anlegen, und das Panel speichert das der
Spiel-Datenbank in seinen Einstellungen.

`PANEL_SECRET_KEY` ist Pflicht: Ohne gültigen Schlüssel verweigert das Panel den Start und gibt den
Befehl aus, mit dem du einen erzeugst. Erzeug ihn einmal und bewahr ihn auf
([Konfiguration](configuration.de.md#geheimer-schlussel)):

```bash
openssl rand -base64 32
```

Ohne OpenSSL, in PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Der erste Build lädt Gradle und alle Abhängigkeiten herunter (etwa fünf Minuten); spätere Builds nutzen
einen BuildKit-Cache. Der erste Start legt das Schema an und dauert etwa eine Minute, spätere Starts etwa
die Hälfte. Sobald im Log `Started AdminPanelApplication` steht, öffne <http://localhost:8080>.

**Der erste Start.** Trag deine Discord-ID in `PANEL_OWNERS` ein. Ohne Discord-Login in den Einstellungen
öffnet das Panel die Einrichtung unter `/setup` und fragt nach einem Einmal-Code. Den findest du im
Daten-Volume oder im Log:

```bash
docker compose -f docker/dev/compose.yml exec panel sh -c "cat /data/setup-code"
docker compose -f docker/dev/compose.yml logs --tail 50 panel
```

Die Einrichtung zeigt die Redirect-URL, die du im Discord Developer Portal einträgst (OAuth2 →
Redirects), lokal `http://localhost:8080/login/oauth2/code/discord`, und fragt nach Client-ID und
Client-Secret ([Ersteinrichtung](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code)).
Willst du sie überspringen, setz `PANEL_SETTING_LOGIN_DISCORD_CLIENT_ID` und
`PANEL_SETTING_LOGIN_DISCORD_CLIENT_SECRET` in `.env`.

Ein neuer Code für eine Wiederherstellung (auch wenn du falsche Zugangsdaten gespeichert hast und die
Einrichtungs-Sitzung weg ist):

```bash
docker compose -f docker/dev/compose.yml exec panel sh -c "touch /data/recover"
docker compose -f docker/dev/compose.yml restart panel
```

Nützliche Befehle:

```bash
docker compose -f docker/dev/compose.yml ps                 # Zustand und Health
docker compose -f docker/dev/compose.yml logs -f panel      # Panel-Log (stdout)
docker compose -f docker/dev/compose.yml up -d --build panel # nach Code-Änderungen neu bauen
docker compose -f docker/dev/compose.yml --profile "*" down     # alles stoppen, Daten behalten
docker compose -f docker/dev/compose.yml --profile "*" down -v  # alles stoppen, alle Volumes löschen
```

Ohne `--profile "*"` entfernt `down` nur das Panel und MariaDB: Dienste eines Profils laufen weiter, und
das Netz bleibt bestehen.

Panel, FXServer und alle Datenbanken laufen mit `restart: unless-stopped`: Startet Docker neu (etwa Docker
Desktop nach einem Neustart des Rechners), kommen sie von selbst wieder hoch, außer du hast sie gestoppt.

**Mehrere Checkouts (Git-Worktrees).** Der Projektname steht fest in `compose.yml`, deshalb steuert jeder
Checkout auf dem Rechner dieselben Container, Volumes und denselben Image-Tag. Gib einem zweiten Checkout
in seiner `.env` einen eigenen `COMPOSE_PROJECT_NAME`, ein eigenes `PANEL_IMAGE` und eigene Ports. Builds,
die gleichzeitig laufen, warten aufeinander, weil sie sich den Gradle-Cache teilen. Häng keinen Container
eines Checkouts in das Netz eines anderen: Namen gelten je Netz, und ein zweites `panel` dort lässt
`panel` auf zwei Container zeigen, sodass die Bridge einen Teil ihrer Meldungen an das falsche Panel
schickt.

## Windows

Getestet mit Docker Desktop (WSL-2-Backend) unter Windows 11.

- **Zeilenenden.** `.gitattributes` hält `gradlew`, das `Dockerfile` und alles in `docker/` auf LF, egal
  was `core.autocrlf` sagt. Der Rest der Quellen darf CRLF haben; das ändert die Liquibase-Prüfsummen
  nicht. `.env` darf CRLF-Zeilenenden haben.
- **Git Bash schreibt Container-Pfade um.** `exec panel cat /data/setup-code` scheitert dort mit
  `C:/Program Files/Git/data/setup-code`. Nimm `sh -c "…"` wie in dieser Anleitung, PowerShell oder
  `export MSYS_NO_PATHCONV=1`.
- **PowerShell hat kein `grep`.** Nimm `Select-String`, z. B.
  `docker compose -f docker/dev/compose.yml logs fivem | Select-String pin -Context 0,2`.
- **Ports.** Scheitert `up` mit „port is already allocated“ oder „access permissions“, belegt ein anderes
  Programm oder ein von Windows reservierter Bereich
  (`netsh interface ipv4 show excludedportrange protocol=tcp`) den Port. Wähl in `.env` einen anderen;
  bei `PANEL_PORT` passt du auch `PANEL_BASE_URL` und die Redirect-URL an.
- **SSH-Keys.** Dateien in `docker/dev/ssh` erscheinen im Container als `root` mit Modus `0777`. SSH
  akzeptiert die Keys trotzdem, weil es den Modus nur bei Dateien des eigenen Nutzers prüft.
- **`localhost`** löst zuerst auf IPv6 auf, während die Ports auf `127.0.0.1` lauschen. Browser stört das
  nicht; Skripte warten unter Umständen pro Verbindung einen Moment und sind mit `127.0.0.1` schneller.

## Das Image

Das `Dockerfile` hat zwei Stufen:

1. **Build:** Eclipse Temurin JDK 25 (`ARG JAVA_VERSION`, dieselbe Java-Version wie die
   Gradle-Toolchain), Gradle-Wrapper, `bootJar` ohne Tests. Die Tests laufen in der CI.
2. **Laufzeit:** Eclipse Temurin JRE 25 (der schlichte Tag `25-jre`, derzeit auf Ubuntu 26.04) mit
   `openssh-client` und `rsync`; das Panel ruft für Dateiübertragungen `ssh`, `rsync` und `cp` auf. Bau
   mit `docker build --pull` neu, um das neueste Basis-Image zu holen; neue Tags schlägt Dependabot vor.

| Thema | Verhalten |
|---|---|
| Nutzer | Läuft als unprivilegierter Nutzer `panel`. Der Entrypoint startet nur als root, um `PUID`/`PGID` anzuwenden und `/data` vorzubereiten, und gibt die Rechte dann endgültig ab (mit `no_new_privs`). `PUID`/`PGID` 0 wird abgelehnt. Die Build-Args `PUID`/`PGID` setzen die Standardwerte (1000). Siehe [Sicherheit](security.de.md#betrieb-des-panels). |
| `/data` | Alles, was das Panel schreibt: `char-backups/`, `transcripts/`, `deploy-backups/`, `items/` (Item-Bilder der Quelle „Panel“, ausgeliefert unter `/item-images/<file>`), `ssh/` (bestätigte Host-Keys, eine Datei je Server). |
| `/ssh` | Schreibgeschützt. Leg private Keys hier ab und trag ihren Pfad beim Server ein (**Einstellungen → Server**), z. B. `/ssh/id_ed25519`. Die Keys müssen für `PUID` lesbar sein. Host-Keys bestätigst du im Panel ([Server](servers.de.md#ssh)); eine `known_hosts`-Datei in diesem Ordner wird nicht genutzt. |
| Logs | Nur stdout (`docker compose logs`). |
| Health Check | `GET /login` muss mit 200 antworten. Er wandert später auf einen Health-Endpunkt von Actuator. |
| JVM-Optionen | `JAVA_OPTS` (Standard `-XX:MaxRAMPercentage=75 …`). Argumente nach dem Image-Namen gehen an Spring Boot, z. B. `--server.port=9090`. |

Das Image allein bauen:

```bash
docker build -t te-admin-panel .
```

## Profile

| Profil | Startet | Host-Ports (Standard) |
|---|---|---|
| *(keins)* | `panel`, `mariadb` | 8080 (Panel), 3306 (MariaDB) |
| `postgres` | + `postgres` | 5432 |
| `mysql` | + `mysql` | 3307 |
| `fivem` | + `fivem`, `fivem-db` | 30120 tcp/udp (Spiel), 40120 (txAdmin), 3308 (Spiel-Datenbank) |
| `qbcore` | + `qbcore`, `qbcore-db`, `qbcore-setup` (läuft je `up` einmal) | 30121 tcp/udp (Spiel), 3309 (Spiel-Datenbank) |
| `qbox` | + `qbox`, `qbox-db`, `qbox-setup` (läuft je `up` einmal) | 30122 tcp/udp (Spiel), 3310 (Spiel-Datenbank) |
| `sso` | + `keycloak` | 8180 (Keycloak) |

Profile schaltest du je Befehl mit `--profile <name>` ein oder dauerhaft in `.env`
(`COMPOSE_PROFILES=fivem,postgres`). Datenbank- und txAdmin-Ports sind nur an `127.0.0.1` gebunden; die
Spielports (30120–30122) sind auf allen Schnittstellen offen, damit ein FiveM-Client beitreten kann. Alle
Host-Ports lassen sich in `.env` ändern.

## Panel-Datenbank wechseln

Alle drei Datenbank-Dienste legen dieselbe Datenbank (`PANEL_DB_NAME`) und denselben Nutzer
(`SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`) an. Zum Wechseln startest du das Profil und
änderst die JDBC-URL in `.env`:

| Datenbank | Profil | `SPRING_DATASOURCE_URL` |
|---|---|---|
| MariaDB 11.4 (Standard) | — | `jdbc:mariadb://mariadb:3306/admin_panel` |
| MySQL 8.4 | `mysql` | `jdbc:mysql://mysql:3306/admin_panel` |
| PostgreSQL 17 | `postgres` | `jdbc:postgresql://postgres:5432/admin_panel` |

Treiber und SQL-Dialekt ergeben sich aus der URL; eine Treiberklasse musst du nicht setzen. Das Schema
legt Liquibase beim ersten Start an (siehe [Datenbank](database.de.md)).

```bash
docker compose -f docker/dev/compose.yml --profile mysql up -d
```

Der Dienst `mariadb` läuft immer, weil das Panel beim Start auf ihn wartet; ist eine andere Datenbank
gewählt, bleibt er einfach ungenutzt. Jede Datenbank hält ihre Daten in einem eigenen Volume.

## FiveM-Testserver

> **Nur x86_64.** FXServer läuft nicht auf Apple Silicon, auch nicht emuliert — siehe
> [Bekannte Grenzen](#bekannte-grenzen).

Das Profil `fivem` startet [spritsail/fivem](https://hub.docker.com/r/spritsail/fivem) (FXServer mit dem
mitgelieferten txAdmin) und eine MariaDB für die Spiel-Datenbank. txAdmin wird aktiviert, indem die
Standard-`server.cfg` des Images abgeschaltet wird (`NO_DEFAULT_CONFIG=1`). Lizenzschlüssel und
Spiel-Datenbank sind in der Einrichtung von txAdmin über `TXHOST_DEFAULT_*`-Variablen **vorausgefüllt**
(txAdmin 8+); das Recipe schreibt sie in die erzeugte `server.cfg`.

Ein Framework richtest du einmal von Hand in txAdmin ein:

1. Setz in `docker/dev/.env` den `CFX_LICENSE_KEY`. Änderst du `FIVEM_DB_PASSWORD` später, ändere es auch
   beim Server unter **Einstellungen → Server**.
2. Starte den Server und seine Datenbank:

   ```bash
   docker compose -f docker/dev/compose.yml --profile fivem up -d fivem
   ```

3. Lies die Einmal-PIN am Ende des Logs ab. Jeder Neustart des Containers erzeugt eine neue:

   ```bash
   docker compose -f docker/dev/compose.yml logs --tail 30 fivem
   ```

4. Öffne <http://localhost:40120>, gib die PIN ein und leg das Master-Konto an (Cfx.re-Konto verknüpfen
   oder ein Backup-Passwort setzen).
5. Einrichtungsassistent:
   - **Server name:** beliebig, z. B. `te-dev`.
   - **Deployment type:** *Popular Recipes* → **ESX Legacy**.
   - **Data location:** den vorgeschlagenen Ordner unter `/txData` beibehalten. Er liegt im Volume
     `fivem-txdata` und übersteht Neustarts.
6. Recipe Deployer:
   - **Step 1 (review recipe):** weiter.
   - **Step 2 (input parameters):** Lizenzschlüssel und Datenbank-Host `fivem-db`, Port `3306`, Nutzer,
     Passwort und Datenbankname `fivem` sind vorausgefüllt. Behalte den Datenbanknamen: Der
     Datenbank-Nutzer hat nur auf genau dieser Datenbank Rechte.
   - **Step 3 (run recipe):** warten, bis alle Aufgaben erledigt sind (die Downloads dauern ein paar
     Minuten).
   - **Step 4 (configure server.cfg):** prüfen, dann **Save & Run Server**.
7. Dem Server beitreten: Im FiveM-Client F8 drücken und `connect localhost:30120` ausführen.
8. Leg für die txAdmin-Seite des Panels ein eigenes txAdmin-Konto an (Admin Manager), mit den
   [Berechtigungen, die das Panel braucht](servers.de.md#txadmin-account), und füge den Server im Panel unter **Einstellungen → Server**
   hinzu: txAdmin-URL `http://fivem:40120`, FXServer-URL `http://fivem:30120`, Host der Spiel-Datenbank
   `fivem-db`, Port 3306, mit `FIVEM_DB_NAME`, `FIVEM_DB_USERNAME` und `FIVEM_DB_PASSWORD` aus `.env`
   ([Server](servers.de.md)).

Das Panel erreicht die Spiel-Datenbank als `fivem-db` und txAdmin als `http://fivem:40120`.

9. Installier die Resources dieses Repositorys: Kopier `te_bridge` (und für das Staff-Menü im Spiel
   `te_staff`, das `ox_lib` braucht) in den Ordner `resources/` des Servers, zum Beispiel mit
   `docker cp te_bridge te-admin-panel-dev-fivem-1:/txData/<server folder>/resources/`, und ergänze in
   der `server.cfg`:

   ```
   set te_bridge_url "http://panel:8080"
   set te_bridge_key "<the bridge key you enter in the panel>"
   set te_bridge_allowed_ips "*"
   ensure te_bridge
   add_ace resource.te_staff command.add_ace allow
   add_ace resource.te_staff command.remove_ace allow
   add_ace resource.te_staff command.add_principal allow
   add_ace resource.te_staff command.remove_principal allow
   ensure te_staff
   ```

   Trag im Panel die Bridge-Adresse `http://fivem:30120/te_bridge` und denselben Schlüssel ein und drück
   dann **Verbindung testen**: Die Bridge antwortet mit ihrer Version und dem Framework, das sie gefunden
   hat ([Bridge](bridge.de.md)). `*` ist im Docker-Netz in Ordnung; auf einem echten Server trägst du die
   IP des Panels ein. Mit den vier `add_ace`-Zeilen darf `te_staff` die Gruppen und ACEs aus dem Panel
   vergeben; ohne sie steht in der Konsole `Access denied for command add_principal`, und niemand bekommt
   seine Rechte.

**Andere Frameworks.** QBCore und Qbox haben eigene Profile, die ohne txAdmin auskommen, siehe
[QBCore- und Qbox-Testserver](#qbcore-und-qbox-testserver).

**Neu anfangen.** `docker compose -f docker/dev/compose.yml --profile fivem down -v` löscht die
txAdmin-Daten und die Spiel-Datenbank, aber auch die Panel-Daten und dessen MariaDB. Willst du die
Panel-Datenbank behalten, entferne nur die FiveM-Container und -Volumes:

```bash
docker compose -f docker/dev/compose.yml --profile fivem rm -s -f fivem fivem-db
docker volume rm te-admin-panel-dev_fivem-txdata te-admin-panel-dev_fivem-config te-admin-panel-dev_fivem-db-data
```

**Einen Build festschreiben.** Der Image-Tag ist die Build-Nummer von FXServer. Setz `FIVEM_IMAGE_TAG` in
`.env`, um einen festzuschreiben, z. B. wenn `latest` eine Resource kaputt macht.

## QBCore- und Qbox-Testserver

> **Nur x86_64**, wie das Profil `fivem`.

Die Profile `qbcore` und `qbox` richten einen vollständigen Testserver ohne einen Schritt von Hand ein: das
Framework, seine Spiel-Datenbank, `te_bridge` und `te_staff`. Sie nutzen dasselbe FXServer-Image ohne txAdmin.

| | `qbcore` | `qbox` |
|---|---|---|
| Recipe | `qbcore.yaml` aus [qbcore-fivem/txAdminRecipe](https://github.com/qbcore-fivem/txAdminRecipe) | `qbox-lean.yaml` aus [Qbox-project/txAdminRecipe](https://github.com/Qbox-project/txAdminRecipe) |
| Inventar | qb-inventory | ox_inventory |
| Für das Panel ergänzt | `ox_lib` (braucht `te_staff`) | — |
| Spiel-Datenbank | `qbcore` auf `qbcore-db` | `qbox` auf `qbox-db` |
| Spielport | 30121 | 30122 |

So funktioniert es: Der einmalige Dienst `<profil>-setup` (Image `python:3.13-slim`) startet
`docker/dev/frameworks/recipe.py`. Es liest das offizielle Recipe an einem festen Commit und führt seine
Aufgaben so aus wie txAdmin. Jede Version, die das Recipe offenlässt (`ref: main`, `releases/latest`),
steht fest in `docker/dev/frameworks/<profil>.pins`: ein Commit je Repository, ein Tag je Release. Ein
Download, den die Pin-Datei nicht festlegt, bricht das Setup ab; nichts kommt von einem wandernden Branch.
Die SQL-Dateien des Recipes gehen an die Spiel-Datenbank, die sie bei ihrem ersten Start einspielt. Danach
kopiert das Setup `te_bridge` und `te_staff` aus deinem Checkout, ohne das, was ein Release weglässt
(`te_bridge/config/config.lua`, die Dateien in `te_bridge/custom/`), und schreibt `te.cfg` mit den
Bridge-Einstellungen.

1. Setz in `docker/dev/.env` den `CFX_LICENSE_KEY`, das `FIVEM_DB_PASSWORD` und einen Bridge-Schlüssel
   (`QBCORE_BRIDGE_KEY` bzw. `QBOX_BRIDGE_KEY`, z. B. `openssl rand -base64 32`).
2. Starte den Server. Der erste Start lädt das Recipe herunter (etwa zwei Minuten), bevor Datenbank und
   FXServer starten:

   ```bash
   docker compose -f docker/dev/compose.yml --profile qbcore up -d qbcore
   docker compose -f docker/dev/compose.yml logs -f qbcore
   ```

3. Füg den Server im Panel unter **Einstellungen → Server** hinzu:

   | Feld | `qbcore` | `qbox` |
   |---|---|---|
   | Host / Port der Spiel-Datenbank | `qbcore-db` / 3306 | `qbox-db` / 3306 |
   | Datenbank | `qbcore` | `qbox` |
   | Nutzer / Passwort | `FIVEM_DB_USERNAME` / `FIVEM_DB_PASSWORD` | ebenso |
   | Bridge-Adresse | `http://qbcore:30120/te_bridge` | `http://qbox:30120/te_bridge` |
   | Bridge-Schlüssel | `QBCORE_BRIDGE_KEY` | `QBOX_BRIDGE_KEY` |
   | FXServer-Adresse | `http://qbcore:30120` | `http://qbox:30120` |

   **Verbindung testen** zeigt das Framework, das die Bridge gefunden hat. Meldungen kommen nur von der Bridge
   des Hauptservers; Charaktere, Fahrzeuge und Lager des anderen Testservers wählst du auf diesen Seiten unter
   **Spieldaten von** ([Server](servers.de.md#spieldaten-eines-anderen-servers)).
4. Beitreten: Im FiveM-Client F8 drücken und `connect localhost:30121` ausführen (Qbox: `30122`). Die Recipes
   schreiben ihren Spiel-Build vor; der Client lädt ihn eventuell erst herunter.

Das Setup läuft bei jedem `up` erneut und kopiert dann nur `te_bridge` und `te_staff` neu. Nach Änderungen
daran startest du es und den Server neu:

```bash
docker compose -f docker/dev/compose.yml --profile qbcore up -d --force-recreate qbcore-setup qbcore
```

Es gibt kein txAdmin und keine Konsoleneingabe: Den Server startest du neu, indem du den Container neu
startest. `server.cfg` und `te.cfg` liegen im Volume `<projekt>_qbcore-config` (Qbox: `qbox-config`); ändere
sie dort, `te.cfg` wird bei jedem Lauf überschrieben.

**Versionen aktualisieren.** `recipe.py pin` gibt eine Pin-Datei für den neuesten Commit des Recipes und die
neueste Version von allem aus, was es herunterlädt (braucht Python 3 und Git auf dem Host). Prüf die
Änderungen, dann ersetz die Datei:

```bash
python docker/dev/frameworks/recipe.py pin docker/dev/frameworks/qbcore.pins > /tmp/qbcore.pins
```

Geänderte Pins spielen das Recipe beim nächsten `up` neu ins vorhandene Volume. Die Spiel-Datenbank spielt
SQL nur beim Anlegen ein: Entfern ihr Volume (`docker volume rm <projekt>_qbcore-db-data`), um die neuen
Tabellen zu bekommen.

## Single Sign-on mit Keycloak

Das Profil `sso` startet ein Keycloak mit dem Realm `te-panel` aus `docker/dev/keycloak/`, damit du
[weitere Login-Anbieter](login-providers.de.md) ausprobieren kannst. Es enthält nur Entwicklungswerte:
Client `te-panel` mit Secret `te-panel-dev-secret`, Nutzer `alice` (Passwort `alice`, Gruppen
`panel-team` und `panel-support`) und Nutzer `bob` (Passwort `bob`, keine Gruppe). Redirect-URIs sind für
die Panel-Ports 8080 und 8090 erlaubt.

```bash
docker compose -f docker/dev/compose.yml --profile sso up -d keycloak panel
```

Dann, als Owner angemeldet, *Einstellungen → Anmeldung → Anbieter anlegen*:

| Feld | Wert |
|---|---|
| Name auf dem Knopf | `Keycloak` (ergibt die Kennung `keycloak`) |
| Art | OpenID Connect |
| Client-ID / Client-Secret | `te-panel` / `te-panel-dev-secret` |
| Issuer-URL | `http://localhost:8180/realms/te-panel` |
| Discovery-Adresse | `http://keycloak:8080/realms/te-panel/.well-known/openid-configuration` |
| Feld mit den Gruppen | `groups` |

Der Browser erreicht Keycloak unter `localhost:8180`, der Panel-Container als `keycloak:8080`; Keycloak
lässt den Issuer auf der Browser-Adresse (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC`), deshalb unterscheidet sich
nur die Discovery-Adresse. Die Admin-Konsole von Keycloak liegt unter `http://localhost:8180/admin`
(Nutzer `admin`, Passwort `KEYCLOAK_ADMIN_PASSWORD`).

## Texte und Sprachen

Die Oberfläche spricht Englisch und Deutsch. Jeder Text, den jemand im Browser liest, ist eine Nachricht, nie ein
fester Text in einem Template, einem Skript oder einem Controller:

| Datei | Enthält |
|---|---|
| `src/main/resources/messages.properties` | Englisch, und der Rückfall für jeden Schlüssel |
| `src/main/resources/messages_de.properties` | Deutsch, genau dieselben Schlüssel |
| `src/main/resources/messages_en.properties` | bleibt leer; sie verhindert nur, dass eine englische Anfrage in eine andere Datei fällt |
| `src/main/resources/i18n/<bereich>.properties` + `<bereich>_de.properties` | Texte eines Seitenbereichs (`user.*`, `faction.*` …); ein Skript-Modul hat seine eigenen in `script-modules/<modul>/src/main/resources/i18n/` |

Alle drei sind UTF-8. So kommt ein neuer Text dazu:

1. Einen Schlüssel wählen: klein geschrieben, Punkte für Ebenen, Bindestriche innerhalb einer Ebene, vorne die Seite
   oder der Bereich (`settings.secret.clear-confirm`, `common.save`). Ihn in `messages.properties` **und**
   `messages_de.properties` eintragen, im selben Abschnitt beider Dateien.
2. **Templates:** `th:text="#{settings.title}"`, mit Argumenten `#{login.with-provider(${p.name})}`, in Attributen
   `th:aria-label="#{common.close-dialog}"`, als Seitentitel `head-admin(#{settings.title})`. Ein Wert, dessen Name
   eine Nachricht ist, bringt seinen Schlüssel mit: `#{${status.labelKey}}`.
3. **Kotlin:** Ein Service, der ein Problem meldet, gibt `UiMessage("key", args…)` zurück statt eines Satzes; der
   Controller macht daraus mit `PanelMessages.get(…)` Text in der Sprache der Anfrage. Enums, die auf einer Seite
   erscheinen, implementieren `Translatable` und haben einen `labelKey`. Logzeilen bleiben englisch und sind keine
   Nachrichten.
4. **JavaScript:** Schlüssel beginnen mit `js.` und werden mit `TEI18n.t('js.common.cancel')` gelesen;
   `TEI18n.t('js.palette.count', 3)` ersetzt `{0}`. Nur `js.*`-Schlüssel kommen im Browser an.
5. Einstellungen, Module und Menüpunkte haben keine Beschriftung im Code: Ihre Namen sind die Nachrichten
   `setting.<key>` (mit optionalem `setting.<key>.help`), `module.<key>` und `nav.<pfad mit Punkten>`.
   Ein Hinweistext nennt nie eine Datei des Repositorys (`docs/….md`); stattdessen bekommt die Einstellung
   `docs = "seite#abschnitt"`, das verlinkt diese Seite der Doku-Website in der Sprache des Lesers.
6. **Mehrzahl** über ein Choice-Format, nie „Server(s)“: `{0,choice,1#1 Server|1<{0} Server}` (das Argument muss
   eine Zahl sein). Skripte kennen kein Choice-Format; den Text so formulieren, dass er keines braucht („Lizenzen gefunden: {0}“).
7. **Datum** in einem Muster je Sprache: `format.date`, `format.date-time`, `format.date-time-seconds`, `format.day`,
   `format.day-time` (`#times.format(x, #messages.msg('format.date'))`), nie ein festes Muster. Skripte geben
   JSON-Wanduhrzeiten mit `TEI18n.date(wert)` / `TEI18n.date(wert, true)` in denselben Mustern aus.
8. **Gespeicherte Texte**, die später jemand liest (Protokollwerte, Transfer-Protokolle, Import-Notizen), stehen als
   Token `⟦schlüssel|arg⟧` aus `StoredText.of("schlüssel", args…)` in der DB, nie als fertiger Satz; Seiten zeigen
   sie mit `@panelMessages.stored(text)`, Skripte mit `TEI18n.stored(text)` (dort nur `js.*`-Schlüssel). Jeder Leser
   sieht sie in seiner Sprache.

Texte mit Argumenten laufen durch `java.text.MessageFormat`, wo ein einzelner Apostroph den Rest des Textes
verschluckt; englische Texte nehmen deshalb den typografischen Apostroph (’). IDs als Text übergeben, sonst
erscheinen sie mit Tausendertrennzeichen. `MessageBundleTest` scheitert, wenn sich die Schlüssel der beiden
Dateien unterscheiden, wenn ein Schlüssel aus einem Template, Skript oder Kotlin-Literal fehlt, wenn ein Eintrag
eines Registers keinen Text hat oder wenn ein Text mit Argumenten einen einzelnen Apostroph enthält.

Eine Seite in der anderen Sprache sehen: im Profil unter **Design und Sprache** wählen. Seiten ohne angemeldeten
Nutzer (Login, `/setup`, Fehler) folgen der Systemsprache `general.language`; `Accept-Language` des Browsers zählt
nicht ([Sprache](configuration.de.md#sprache)). Prüfen mit:

```bash
curl -s http://localhost:8080/login | grep '<html'
```

Seitentests geben ihrem Admin deshalb eine Sprache (`WebUser(language = "de")`) oder setzen
`PANEL_SETTING_GENERAL_LANGUAGE` als Test-Property, statt einen Header zu schicken.

Eine neue Sprache ist eine Konstante in `PanelLanguage` plus eine Datei `messages_<tag>.properties` mit jedem
Schlüssel.

## Zeiten { #times }

Jedes `LocalDateTime` im Panel ist UTC: neue Werte kommen aus `utcNow()`, nie aus `LocalDateTime.now()`. Ausgegeben
wird in der [Systemzeitzone](configuration.de.md#time-zone):

- Templates: `#times.format(wert, muster)` (nicht `#temporals`), `#times.input(wert)` für `datetime-local`-Felder;
- Skripte: `TEI18n.dateTime(wert, optionen)` für Zeitpunkte, `TEI18n.date(wert[, mitZeit])` für JSON-Wanduhrzeiten;
- Tage („heute“, ein Tag im Diagramm): `SystemTime.today()`, `SystemTime.dateOf(wert)`, Grenzen mit `SystemTime.startOfDayUtc(datum)`;
- Discord-Texte: `DiscordTimestamps.full(wert)` (`<t:…>`);
- `@Scheduled(cron = …)` ohne `zone`: Cron-Jobs laufen in der Systemzeitzone.

`NoFixedTimeZoneTest` scheitert an einer festen Zone, `LocalDateTime.now()` ohne Argument oder `#temporals`.

## Bekannte Grenzen

- **Ohne Discord-Bot** startet das Panel, und `/setup` funktioniert; Seiten, die den Bot brauchen,
  zeigen stattdessen „Discord-Bot nicht eingerichtet“ mit einem Link auf „Einstellungen → Discord“. Bis der Bot verbunden ist, können sich nur
  Owner und Admins anmelden, weil sich die Team-Rolle nicht prüfen lässt. Der erste Login braucht Discord;
  den OAuth2-Login selbst richtest du im Browser mit einem Einmal-Code ein. Weitere Anbieter (Profil
  `sso`) funktionieren erst, wenn Discord funktioniert.
- **Discord-Rollen und -Kanäle** wählst du im Panel (Einstellungen → Discord); aus `.env` lassen sie sich
  nicht vorausfüllen. Bis die Team-Rolle gewählt ist, können sich nur Owner und Admins anmelden; jeder
  andere Eintrag ohne Auswahl schaltet einfach seine Funktion ab.
- **Pflicht-Einstellungen ohne Standardwert** sind die „required“-Abschnitte von `.env.example`: die
  Panel-Datenbank und der geheime Schlüssel. Ohne sie startet das Panel nicht.
- **Die Profile `fivem`, `qbcore` und `qbox` brauchen einen x86_64-Host.** FXServer gibt es nur für `linux/amd64`. Auf Apple
  Silicon (Docker Desktop mit Rosetta) stürzt es beim Start mit einem Segmentation Fault in seiner
  Mono-Laufzeit ab (`Stack overflow in unmanaged`), mit aktuellen wie älteren Builds. Nimm für den
  FiveM-Testserver einen Linux- oder Windows-Rechner mit x86_64-CPU; das Panel und die Datenbanken laufen
  auf Apple Silicon problemlos.
- **API zwischen Panel und Spielserver:** Funktionen, die zur Laufzeit mit dem Spielserver sprechen,
  brauchen die FiveM-Resources des Panels auf dem Server. Das Recipe installiert sie nicht.
- **Grafana-Hilfsskript zum Verknüpfen:** Das Hilfsskript ist ein Werkzeug für den Host, das mit `sudo`
  läuft; im Container steht es nicht zur Verfügung.
