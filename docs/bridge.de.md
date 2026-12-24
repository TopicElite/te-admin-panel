# te_bridge

`te_bridge` ist die FiveM-Resource, die einen Spielserver mit dem TE Admin Panel verbindet. Sie ist die
einzige Resource, die per HTTP mit dem Panel spricht, und bietet eine Framework-neutrale API für ESX,
QBCore und Qbox. Das Staff-Menü im Spiel, `te_staff`, baut darauf auf; jedes andere Skript kann sie
genauso nutzen.

te_staff ist optional und hat eine eigene Seite: [te_staff](te-staff.de.md). Ohne es arbeiten die Bridge, das Panel
und alle seine Seiten; nur die Routen für Funktionen von te_staff selbst antworten `503`.

```
Panel  ⇄  te_bridge (HTTP, signiert)  ⇄  Exports  ⇄  te_staff und andere Skripte
                     │
                     └── es_extended | qb-core | qbx_core, oxmysql, ox_inventory | qb-inventory | qs-inventory
```

Die Exports für andere Skripte, die Signatur der Anfragen und die Routen der Bridge stehen unter
[Bridge-Schnittstelle](bridge-api.de.md).

## Installation

### te_bridge beschaffen

| Panel-Version | Woher te_bridge kommt |
|---|---|
| ein Release | das Asset **`te_bridge-<version>.zip`** auf der [Release-Seite](https://github.com/TopicElite/te-admin-panel/releases), neben dem JAR, mit seiner `.sha256`. Nimm das der Version, die dein Panel hat: Panel und Bridge eines Releases gehören zusammen |
| vor dem ersten Release oder ein Build aus einem Checkout | der Ordner **`te_bridge/`** des Repositorys, aus demselben Checkout wie das Panel |

Das Archiv enthält den Ordner `te_bridge/` selbst: entpacke es in den Ordner `resources/` jedes
Spielservers (ein Unterordner wie `resources/[te]/` geht auch). Lass den Ordnernamen `te_bridge`, andere
Resources rufen sie unter diesem Namen. Die Resources der Module Jobs und Welt kommen genauso, als
`te_jobs-<version>.zip` und `te_world-<version>.zip` ([Jobs und Welt](jobs-world.de.md)); du brauchst sie
nur, wenn du diese Module nutzt. Das Staff-Menü kommt als `te_staff-<version>.zip` ([te_staff](te-staff.de.md)).

Weitere Spiel-Resources, die te_bridge nutzen, liegen in einem eigenen Repository [te-scripts](scripts.de.md), jede mit eigenem Release:

- Fahrzeug-Skripte (`te_carwax`, `te_transport`, `te_carsteal`, `te_garage`, `te_mechanic`, [Fahrzeug-Skripte](vehicle-scripts.de.md))
- HUD und Funk (`te_hud`, `te_radio`, [HUD und Funk](hud-radio.de.md))
- Häuser (`te_housing`, [Häuser](housing.de.md))
- Freizeit (`te_arena` mit der Karte `te_paintball_arena`, `te_humanelabs`, `te_wildlife`, [Freizeit](leisure.de.md))
- Handy und Tablet (`te_phone`, `te_apps`, `te_tablet`, [Handy](phone.de.md))
- Wirtschaft (`te_economy`, `te_coinshop`, `te_creatorcode`, `te_banking`, `te_sellshop`, `te_crafting`, [Wirtschaft](economy.de.md))

Zum Aktualisieren den Ordner ersetzen und die eigenen Dateien behalten: `config/config.lua` und was du
in `custom/` abgelegt hast ([Einstellungen](#einstellungen)). Beides ist nicht im Archiv. *Seit Panel 1.2.0* macht
das Panel das auf einem Testserver für dich und übernimmt ein getestetes Update auf einen Live-Server
([te-Resources aktualisieren](installation.de.md#updating-resources)); dabei behält es auch, was eine Resource in
[`te_update_keep`](bridge-api.de.md#update-keep) nennt.

### Verbinden

1. `te_bridge` braucht `oxmysql`. In die `server.cfg` nur Geheimnisse und Verbindungsdaten (immer `set`, nie `setr`: eine
   `setr`-ConVar geht an jeden Client, und die Bridge warnt in der Konsole, wenn sie eine davon dort findet):

   ```
   set te_bridge_url "http://127.0.0.1:8080"         # wo der Spielserver das Panel erreicht (Tabelle unten)
   set te_bridge_key "<bridge key of this server>"   # aus „Schlüssel erzeugen“ auf der Server-Seite im Panel
   set te_bridge_allowed_ips "127.0.0.1"             # von wo das Panel die Bridge aufruft (durch Komma getrennt)
   ensure oxmysql
   ensure te_bridge
   ensure ox_inventory                               # falls genutzt: nach te_bridge, sonst fehlen den Spielern die Items des Panels
   ```

   **Reihenfolge:** `ensure te_bridge` kommt direkt nach `oxmysql` und **vor** das Inventar und die Skripte,
   die es nutzen, nicht ans Ende der Datei angehängt (ein später gestartetes Framework findet es trotzdem). Mit ox_inventory ist das Pflicht: Die Spieler
   bekommen die Items des Panels nur, wenn te_bridge zuerst startet, und die Server-Konsole warnt nicht, wenn
   es anders ist ([Items](items.de.md#wie-die-items-ins-inventar-kommen)). Startet die `server.cfg` ox_inventory
   schon (oder einen Ordner, der es enthält, etwa `ensure [ox]`), schieb diese Zeile unter `ensure te_bridge`.

   Die `server.cfg` und jede andere `.cfg` als **UTF-8 ohne BOM** speichern. `Set-Content` und `Out-File` der
   Windows PowerShell schreiben ein BOM vor die erste Zeile; FXServer liest es als Teil des ersten Worts,
   antwortet `No such command set` (mit einem unsichtbaren Zeichen vor `set`) und überspringt die Zeile. Im
   Editor „UTF-8“ wählen (nicht „UTF-8 mit BOM“), in PowerShell 7 `Set-Content -Encoding utf8NoBOM`.

   Der Schlüssel: öffne den Server im Panel (**Einstellungen → Server**) und drück **Schlüssel erzeugen**.
   Das Panel erzeugt 32 Zufallsbytes (64 Hex-Zeichen), speichert sie verschlüsselt wie jedes Geheimnis
   und zeigt die Zeile `set te_bridge_key "…"` einmal an, zum Kopieren in die `server.cfg`. Ein eigener
   Schlüssel (`openssl rand -hex 32`), ins Feld eingetragen, geht genauso.
2. Trag im Panel unter **Einstellungen → Server** die Bridge-Adresse ein, meist
   `http://<game server>:30120/te_bridge` (und den Schlüssel, falls du ihn nicht dort erzeugt hast), und
   drück dann **Verbindung testen**. Der Test prüft beide Richtungen: **Bridge** (das Panel ruft die
   Bridge; die Antwort nennt die Version der Bridge, das Framework, das Inventar und ob te_staff läuft)
   und **Bridge zum Panel** (die Bridge ruft das Panel mit ihrer `te_bridge_url` zurück). Danach zeigt die
   Seite unter **Im Spiel erkannt**, welches Skript jeder
   [Integrations-Bereich](bridge-api.de.md#integrationen) nutzt.

Welche Adressen du einträgst, hängt davon ab, wo Panel und Spielserver laufen: [der nächste
Abschnitt](#welche-adresse-wohin) nennt sie je Aufbau, und [die Checkliste](#checkliste-beide-richtungen)
geht beide Richtungen Schritt für Schritt durch.

ConVars enthalten nur Geheimnisse und Verbindungsdaten; alle anderen Einstellungen stehen in `config/config.lua`
([Einstellungen](#einstellungen)). Die ConVars liest te_bridge beim Start. Nach einer Änderung den Server neu starten, oder dieselbe
`set`-Zeile in der Server-Konsole eingeben und danach `restart te_bridge`.

| Convar | Standard | Bedeutung |
|---|---|---|
| `te_bridge_url` | `http://127.0.0.1:8080` | Adresse des Panels |
| `te_bridge_key` | leer | Schlüssel dieses Servers; ohne ihn wird jede Anfrage abgelehnt |
| `te_bridge_allowed_ips` | `127.0.0.1` | Adressen, die die Bridge aufrufen dürfen; `*` erlaubt alle (die Signatur wird trotzdem geprüft) |
| `te_bridge_cheaterstats_token` | leer | CheaterStats-Abfrage für te_staff, wenn das Panel eine Verbindungsprüfung nicht beantworten kann |
| `te_bridge_log_webhook` | leer | Discord-Webhook für Log-Einträge ohne eigenen Webhook ([Discord-Log](#discord-log-und-team-aktionen)) |
| `te_bridge_log_webhook_<kategorie>` | leer | Discord-Webhook einer Kategorie, z. B. `te_bridge_log_webhook_menu`; bei jedem Eintrag gelesen, kein Neustart nötig |

### Welche Adresse wohin { #welche-adresse-wohin }

Vier Werte, zwei auf jeder Seite. `te_bridge_url` und die **Bridge-Adresse** sagen, wohin eine Anfrage
geht; `te_bridge_allowed_ips` und die **weiteren erlaubten Absender** sagen, woher eine Anfrage kommen darf
(warum sich das unterscheidet, steht im [nächsten Abschnitt](#panel-in-docker-hinter-nat-oder-proxy)).

| Aufbau | `te_bridge_url` (Spielserver) | Bridge-Adresse (Panel) | `te_bridge_allowed_ips` (Spielserver) | Weitere erlaubte Absender (Panel) |
|---|---|---|---|---|
| **Ein Rechner, keine Container** (Panel als JAR) | `http://127.0.0.1:8080` (der Port des Panels) | `http://127.0.0.1:30120/te_bridge` | `127.0.0.1` (Standard) | keine |
| **Panel in Docker, Spielserver direkt auf demselben Rechner** | `http://127.0.0.1:<PANEL_PORT>`: der Port, den Compose auf `PANEL_BIND` veröffentlicht, Standard `127.0.0.1:8080` | `http://host.docker.internal:30120/te_bridge`; unter Linux braucht das `extra_hosts: ["host.docker.internal:host-gateway"]` beim Dienst `panel` ([Installation](installation.de.md)) | die Adresse, unter der te_bridge das Panel sieht, meist seine Adresse im Compose-Netz (`172.x.0.y`); **Verbindung testen** nennt sie | das Gateway des Compose-Netzes (`172.x.0.1`): **Diesen Absender erlauben** |
| **Panel und Spielserver je in einem Container auf einem Rechner** | Docker Desktop: `http://host.docker.internal:<PANEL_PORT>`. Linux: ein auf `127.0.0.1` veröffentlichter Port ist aus einem anderen Container nicht erreichbar; beide Container in ein Docker-Netz hängen und `http://panel:8080` nehmen | in einem Netz: `http://<Container des Spielservers>:30120/te_bridge` | die Adresse des Panels in diesem Netz; **Verbindung testen** nennt sie | in einem Netz meist keine; sonst die Adresse, die **Anfragen der Bridge** zeigt |
| **Getrennte Rechner, Panel hinter einem Reverse-Proxy** (der Normalfall) | `https://panel.example.com`: die öffentliche Adresse des Panels (`PANEL_BASE_URL`) **so, wie der Spielserver sie erreicht** — mit Split-DNS oder beiden in Containern die Adresse, die vom Spielserver aus funktioniert | `http://<öffentliche Adresse des Spielservers>:30120/te_bridge` | die Adresse, mit der der Rechner des Panels ins Internet geht | keine, wenn der Proxy in `PANEL_TRUSTED_PROXIES` steht und der Spielserver von der Adresse seiner Bridge-Adresse sendet; sonst **Diesen Absender erlauben** |
| **Reverse-Proxy als Container oder hinter NAT** (Proxy-Container, Docker Desktop, rootless Docker) | wie in der Zeile darüber | wie in der Zeile darüber | wie in der Zeile darüber | die Adresse, die **Anfragen der Bridge** zeigt — oft das **Gateway** des Docker-Netzes des Proxys, zugleich die Adresse jedes anderen Clients: Sie zu erlauben unterscheidet keine Absender mehr, dann schützt nur noch die Signatur die Bridge |
| **Spielserver hinter Portweiterleitung oder NAT** (anderer Container, Router, ein Rechner, der FXServer auf einem anderen Port veröffentlicht) | wie in der Zeile deines Aufbaus oben | `http://<Adresse, unter der das Panel den Spielserver erreicht>:<veröffentlichter Port>/te_bridge`: der Port, der auf `30120` von FXServer weitergeleitet wird, nicht `30120` selbst | die Adresse, unter der te_bridge das Panel sieht, hinter NAT meist der weiterleitende Rechner oder das Gateway; **Verbindung testen** nennt sie | die Adresse, die **Anfragen der Bridge** zeigt: **Diesen Absender erlauben** |
| **Getrennte Rechner in einem Netz oder VPN**, ohne Proxy | `http://<Adresse des Panel-Rechners>:<PANEL_PORT>` (mit Docker darf `PANEL_BIND` nicht `127.0.0.1` sein) | `http://<Adresse des Spielservers in diesem Netz>:30120/te_bridge` | die Adresse des Panel-Rechners in diesem Netz | meist keine; mit NAT dazwischen die Adresse, die **Anfragen der Bridge** zeigt |

`30120` ist der Standard-Port von FXServer; nimm deinen, falls du ihn geändert hast, und den
veröffentlichten, wenn eine Portweiterleitung dazwischen liegt (die Bridge-Adresse gilt immer aus Sicht des Panels). `te_bridge_allowed_ips`
nimmt nur einzelne Adressen, keine Netze. Die Adresse eines Containers kann sich ändern, wenn er neu
angelegt wird; lehnt die Bridge das Panel dann ab, nennt **Verbindung testen** die neue.

### Checkliste: beide Richtungen { #checkliste-beide-richtungen }

In dieser Reihenfolge abhaken; jeder Schritt sagt, woran du siehst, dass er geklappt hat.

1. **Resource da.** `te_bridge` (mit `oxmysql`) in `resources/` und `ensure te_bridge` in der `server.cfg`,
   vor `ensure ox_inventory` ([Reihenfolge](#verbinden)).
   *Prüfen:* die Konsole zeigt beim Start `[te_bridge]`-Zeilen, und nach Schritt 3 keine Warnung
   `no key set`.
2. **Panel kennt die Bridge.** **Einstellungen → Server** → der Server: **Bridge: Adresse** aus der
   Tabelle, speichern.
3. **Schlüssel auf beiden Seiten.** **Schlüssel erzeugen** auf der Server-Seite, die angezeigte Zeile
   `set te_bridge_key "…"` in die `server.cfg`.
4. **Spielserver kennt das Panel.** `set te_bridge_url` und `set te_bridge_allowed_ips` aus der Tabelle in
   die `server.cfg`. Bei der erlaubten Adresse unsicher? `127.0.0.1` stehen lassen: Schritt 6 nennt die
   richtige. te_bridge (oder den Server) neu starten.
5. **Verbindung testen** auf der Server-Seite.
6. **Richtung Panel → Bridge, Zeile Bridge.**
   - *Grün* (`te_bridge …, Framework: …`): erledigt.
   - `te_bridge sieht das Panel als <Adresse>`: diese Adresse in `te_bridge_allowed_ips` ergänzen,
     te_bridge neu starten, erneut testen. Die Konsole des Spielservers sagt dasselbe
     (`request from <Adresse> refused`).
   - `Signatur abgelehnt`: der Schlüssel ist auf beiden Seiten verschieden, oder die Uhren liegen über
     zwei Minuten auseinander.
   - Zeitüberschreitung oder `Connection refused`: Bridge-Adresse, Port oder Firewall des Spielservers.
7. **Richtung Bridge → Panel, Zeile Bridge zum Panel** (wird erst getestet, wenn Schritt 6 grün ist).
   - *Grün* (`Die Bridge erreicht das Panel, Anfrage angenommen (Absender …)`): erledigt.
   - `Das Panel lehnt den Absender <Adresse> ab`: unter **Anfragen der Bridge** auf derselben Seite
     **Diesen Absender erlauben** drücken (oder die Adresse bzw. ihr Netz unter **Bridge: weitere erlaubte
     Absender** eintragen), erneut testen.
   - `Die Bridge erreicht das Panel unter … nicht`: `te_bridge_url` passt nicht zum Aufbau (Tabelle oben),
     oder der Port des Panels ist vom Spielserver aus nicht erreichbar.
   - Auf jedem Server außer dem Hauptserver (Testserver oder zweiter Live-Server) ist `Meldungen nimmt es bisher nur
     vom Hauptserver an` in Ordnung.
8. **Läuft.** Die Server-Seite zeigt unter **Anfragen der Bridge** `Letzte angenommene Anfrage`, das
   Dashboard zeigt keine Karte zu einer abgelehnten Bridge, und die Konsole des Spielservers zeigt keine
   Zeilen `refuses the address` oder `request from … refused`.

### Panel in Docker, hinter NAT oder Proxy

Beide Seiten prüfen zusätzlich zur Signatur die Adresse, von der die andere Seite sendet:

| Richtung | Prüft | Erlaubt |
|---|---|---|
| Panel → Bridge | te_bridge | die Adressen in `te_bridge_allowed_ips` |
| Bridge → Panel | Panel | den Host der **Bridge-Adresse** des Servers (eine IP wie eingetragen, ein Hostname aufgelöst) und die **weiteren erlaubten Absender** des Servers |

Auf einem Rechner ohne Container sind beides `127.0.0.1`, und es ist nichts zu tun. Sonst sieht jede Seite
die andere unter einer Adresse, die oft nicht die eingetragene ist:

- **Panel in Docker, Spielserver auf dem Host.** Die Bridge-Adresse ist
  `http://host.docker.internal:30120/te_bridge`, aber die Anfragen der Bridge kommen im Container vom
  Gateway des Compose-Netzes an (zum Beispiel `172.21.0.1`), nicht von der Adresse, für die
  `host.docker.internal` steht. Das Panel lehnt sie mit `403` ab.
- **NAT oder VPN zwischen den Rechnern.** Das Panel sieht die Adresse des Routers oder Tunnels.
- **Reverse-Proxy vor dem Panel.** Das Panel sieht den Proxy, solange er nicht in `PANEL_TRUSTED_PROXIES`
  steht ([Installation](installation.de.md)); danach die Adresse, die der Proxy meldet. Das zuerst
  beheben, es betrifft auch die Rate-Limits und die Logs. Sieht der Proxy selbst nur eine NAT-Adresse
  oder ein Gateway (Proxy-Container mit Docker Desktop oder rootless Docker), meldet er diese für die
  Bridge und für jeden Browser gleichermaßen: Die Absender-Prüfung unterscheidet dann nichts mehr, Fremde
  hält die Signatur fern.

Raten musst du die Adresse nicht. Jede abgelehnte Anfrage mit gültiger Signatur zeigt die Server-Seite
unter **Anfragen der Bridge** mit Zeit, Absender-Adresse und Grund; das Dashboard zeigt Ownern und
Administratoren eine Karte, und **Verbindung testen** meldet sie unter **Bridge zum Panel**. Ist der
Absender der Grund, trägt der Knopf **Diesen Absender erlauben** genau diese Adresse bei den **weiteren
erlaubten Absendern** des Servers ein. Dort kannst du auch selbst Adressen oder Netze eintragen (durch
Komma getrennt, mindestens `/16` bei IPv4 und `/48` bei IPv6), etwa das ganze Compose-Netz
`172.21.0.0/16`. te_bridge behält die abgelehnten Meldungen und schickt sie, sobald die Adresse erlaubt ist.

In der Gegenrichtung beantwortet te_bridge eine Anfrage von einer Adresse, die nicht in
`te_bridge_allowed_ips` steht, mit `403` und dieser Adresse, und **Verbindung testen** zeigt sie unter
**Bridge** (`te_bridge sieht das Panel als …`). Auch die Konsole des Spielservers nennt sie einmal
(`request from … refused`). Mit dem Panel in Docker ist das meist die Adresse des Panels im Compose-Netz
oder die des Docker-Hosts in dem Netz, in dem der Spielserver lauscht. Trag sie in `te_bridge_allowed_ips` ein.

Was bleibt: jede Anfrage braucht eine gültige Signatur mit dem Schlüssel des Servers, egal von welcher
Adresse. Nur eine mit dem richtigen Schlüssel signierte Anfrage kann eine Adresse auf die Server-Seite
bringen, und erlauben kann sie nur ein Owner oder Administrator. Anfragen von einer nicht erlaubten
Adresse werden nie bearbeitet, auch nicht für einen anderen Server.

### te_bridge neu starten { #te-bridge-neu-starten }

FXServer stoppt mit te_bridge jede Resource, die te_bridge in ihren `dependencies` nennt (te_staff, te_jobs,
te_world und die übrigen te_-Resources), aber `restart te_bridge` startet sie nie wieder: Es ist ein `stop` und
ein `start` nur von te_bridge. te_bridge merkt sich deshalb, welche mit ihm gestoppt wurden, und startet genau
diese wieder, sobald es läuft; die Konsole meldet `started again after the restart of te_bridge: …`. Eine
Resource, die du vorher selbst gestoppt hast, bleibt gestoppt, und beim Serverstart startet so nichts (die Liste
lebt nur so lange wie der Serverprozess). Startet eine nicht, nennt die Konsole sie; dann mit `ensure` starten.
Dasselbe gilt für eine andere Resource, die te_-Resources brauchen: `restart te_garage` stoppt te_mechanic mit, te_bridge
startet es 2 Sekunden später wieder (`started again after the restart of te_garage: te_mechanic`).
Sollen sie gestoppt bleiben: `restartDependents = false` in `config/config.lua`.

Sind Spieler im Spiel, wartet te_bridge vorher, bis es auf dem Client jedes Spielers wieder läuft: Ein Client, der
te_staff & Co. vor te_bridge startet, kann sie nicht laden (`Failed to load script @te_bridge/imports/lib.lua`,
`No such export … in resource te_bridge`). Es wartet mindestens 2 Sekunden und höchstens `restartDependentsWait`
Sekunden (Standard 15, `0` = nicht warten); ohne Spieler startet es sofort. Die Konsole nennt, auf wie viele
Spieler es wartet, und nach Ablauf der Zeit die Spieler-IDs ohne Meldung; gestartet wird trotzdem.

Läuft te_mechanic, te_bridge nur neu starten, wenn kein Spieler verbunden ist: te_mechanic startet mit neu, und Clients,
die seine gestreamten Props geladen haben, können abstürzen (siehe [Fahrzeug-Skripte](vehicle-scripts.md)).

Nach einer neuen Version mit geändertem `fxmanifest.lua` vor `restart te_bridge` einmal `refresh`; ein bloßer
Neustart liest das alte Manifest.

### Updates { #updates }

te_bridge sagt in der Server-Konsole, wenn es für eine laufende te_-Resource (te_bridge, te_staff, te_jobs,
te_world und die Resources aus te-scripts) ein neueres Release auf GitHub gibt:

```text
[te_bridge] update available: te_staff 1.0.1 -> 1.1.0  https://github.com/TopicElite/te-admin-panel/releases/tag/v1.1.0
```

Sie fragt 2 Minuten nach ihrem Start und danach alle 12 Stunden (plus bis zu 30 Minuten, damit nicht alle Server
gleichzeitig fragen). Jedes Release enthält eine Datei `versions.json` mit der neuesten Version jeder Resource seines
Repositorys; te_bridge lädt diese Datei aus dem neuesten Release von `TopicElite/te-admin-panel` und von
`TopicElite/te-scripts` — zwei einfache Downloads, ohne Token und ohne Angaben über deinen Server (liefert der
Download nichts Brauchbares, liest sie die Adresse einmal über die GitHub-API). Jede Version wird einmal je Laufzeit
des Servers genannt; braucht sie eine neuere te_bridge als deine, hängt die Zeile `(needs te_bridge >= x.y.z)` an.
Ohne Netz oder vor dem ersten Release mit dieser Datei bleibt sie still und behält den letzten Stand. Verglichen wird
nach Semantic Versioning: Ein Entwicklungsstand oder Release-Kandidat ist älter als das Release seiner Nummer, also
bekommen `1.2.0-SNAPSHOT` und `1.2.0-rc.1` das Release `1.2.0` angeboten, `1.3.0-SNAPSHOT` nicht. Eine Resource mit
nicht lesbarer Version wird nie verglichen. Vorabversionen werden nie angeboten.

`te_bridge updates` in der Server-Konsole zeigt den letzten Stand und prüft erneut (höchstens einmal je Minute). Das
Panel zeigt dieselbe Liste für den Server (Health-Antwort), und te_staff sagt es Admins einmal beim Betreten
([te_staff-Einstellungen](te-staff.de.md#settings)). `updateCheck = false` in `config/config.lua`
([Einstellungen](#einstellungen)) schaltet alles ab, dann gibt es gar keine Anfrage. Wie jede Einstellung wird sie beim Start gelesen und wirkt
nach einem Neustart von te_bridge. Früher war das die ConVar
`te_bridge_update_check`; setzt die server.cfg sie noch, warnt die Konsole beim Start, dass sie ignoriert wird —
Zeile entfernen.

### Meldungen in der Konsole

| Meldung | Bedeutung |
|---|---|
| `… needs te_bridge >= …, this is … — update te_bridge` | Eine Resource nennt in ihrem Manifest (`te_bridge_min`) eine neuere te_bridge als die laufende. Sie läuft weiter, ihr können aber Exports fehlen; te_bridge aktualisieren ([Versionen der Schnittstelle](bridge-api.de.md#versions)) |
| `update available: …` | Ein neueres Release einer laufenden te_-Resource, siehe [Updates](#updates) |
| `this server is not the main server in the panel …` | Information, einmal je Start. Das Panel nimmt Meldungen (Spieler, Banns, Logs) nur vom Hauptserver an; jeder andere Server schickt sie zwar, das Panel lehnt sie aber ab und te_bridge verwirft sie (sie stauen sich nicht). Anfragen des Panels an diesen Server funktionieren, und seine Spieldaten lassen sich über die [Server-Auswahl](servers.de.md#spieldaten-eines-anderen-servers) ansehen |
| `the panel at … refuses the address this server sends from (403) …` | Das Panel lehnt den Absender ab, siehe oben. Meldungen warten und gehen raus, sobald die Adresse erlaubt ist |
| `the panel at … refuses the signature (401) …` | `te_bridge_key` weicht vom Schlüssel im Panel ab, oder die Uhren liegen über zwei Minuten auseinander. Meldungen warten |
| `… failed (status 0): panel unreachable …` | `te_bridge_url` ist falsch oder das Panel ist aus. Meldungen warten |
| `request from … refused: not in te_bridge_allowed_ips` | Das Panel (oder jemand anderes) hat die Bridge von einer Adresse aufgerufen, die nicht in `te_bridge_allowed_ips` steht. Ist es das Panel, die Adresse aus der Zeile ergänzen; **Verbindung testen** nennt sie auch |

### Mit ox_inventory: der Stub

Items aus dem Panel kommen bei ox_inventory nur über einen kleinen Lader in `ox_inventory/data/items.lua` an,
den Stub aus `te_bridge/stubs/ox_inventory/data/items.lua`. Setze ihn einmal ein, **bevor** du Items
veröffentlichst (über die Datenbank oder über Dateien): Benenne deine `data/items.lua` in
`data/te_own_items.lua` um (der Stub lädt sie unverändert), kopiere den Stub an ihre Stelle und starte
te_bridge vor ox_inventory. Schritt für Schritt:
[items.de.md → Der Stub für ox_inventory](items.de.md#der-stub-fur-ox_inventory). qb-inventory und ESX ohne
ox_inventory brauchen keinen Stub.

### Einstellungen

Alles, was kein Geheimnis ist, steht in Dateien in der Resource:

| Datei | |
|---|---|
| `config/config.default.lua` | jede Einstellung mit Standard und den möglichen Werten; jedes Update ersetzt sie, nicht ändern |
| `config/config.lua` | nur, was du änderst, im selben Aufbau; nicht im Release, ein Update überschreibt sie also nie. Fehlt sie, gelten die Standards |
| `custom/*.lua` | deine eigenen [Anbieter](bridge-api.de.md#eigener-anbieter) (freiwillig; das Release bringt hier nur `README.lua` mit, ein Update lässt deine Dateien stehen) |

```lua
-- te_bridge/config/config.lua
return {
    debug = true,                       -- jede Anfrage von und zum Panel protokollieren
    integrations = {
        framework = "esx",              -- statt es zu erkennen
        fuel = "LegacyFuel",
        keys = "export:my_keys:GiveKeys",
    },
}
```

Beide Dateien sind reine Daten (keine Funktionen, keine ConVars), auch die Clients lesen sie. Einen
Schlüssel, den `config.default.lua` nicht kennt, einen Wert vom falschen Typ oder eine kaputte Datei
meldet die Konsole beim Start; eine kaputte `config.lua` wird ganz ignoriert. Gelesen wird beim Start
der Resource: nach einer Änderung te_bridge neu starten; die Resources, die es brauchen, starten von selbst
wieder ([Neustart](#te-bridge-neu-starten)).

**Umgezogen:** Beide Dateien lagen früher direkt in `te_bridge/`. Nach dem Update auf diesen Aufbau
verschiebst du deine `te_bridge/config.lua` nach `te_bridge/config/config.lua` (Inhalt unverändert) und
löschst die alte `te_bridge/config.default.lua`. Bis dahin liest nur noch der Server die alte Datei, die
Clients nehmen die Standards, und die Konsole meldet das bei jedem Start; liegen beide Dateien da, wird
die alte ignoriert.

Jeder Spielserver bekommt einen eigenen Schlüssel. Zum Wechseln setzt du einen neuen im Panel und auf
dem Server.

### UI-Theme { #ui-theme }

Die Oberflächen von te_bridge und der darauf aufbauenden Resources im Spiel teilen ein Aussehen: Akzentfarbe, Schrift,
Ecken, Bewegung, Leuchten, Fläche, Logo, Größe, Währung und Zahlenformat. Jedes Feld kommt aus der ersten dieser
Quellen, die einen gültigen Wert setzt:

1. das Panel, **Einstellungen → Spiel-Oberfläche** ([Spiel-Oberfläche](configuration.de.md#game-ui)); eine Änderung
   dort kommt ohne Neustart im Spiel an,
2. `ui` in `config/config.lua` (weggelassene Felder behalten ihren Standard),
3. der Standard in `config/config.default.lua`, die auch die erlaubten Werte nennt.

```lua
-- te_bridge/config/config.lua
return {
    ui = { accent = "#56b530", corners = "rounded", logo = "logo.png", currency = "EUR" },
}
```

Ein ungültiger Wert (eine Farbe, die nicht `#rrggbb` ist, eine Größe außerhalb von `0.75`–`1.5`, eine unbekannte
Schrift …) wird mit einer Warnung in der Konsole übergangen, dann gilt die nächste Quelle. Für ein eigenes Logo legst
du die Datei in `te_bridge/ui/logo/` und setzt ihren bloßen Dateinamen (`png`, `jpg`, `jpeg`, `webp` oder `svg`;
danach te_bridge neu starten, bei einer neuen Datei vorher `refresh`), oder du setzt eine `https://`-Adresse.
Resources lesen das Ergebnis mit `TE.uiTheme()` ([Hilfen zum UI-Theme](bridge-api.de.md#ui-theme)).

### Interaktion { #interaction }

Jede te_-Resource meldet ihre Interaktionspunkte, NPCs und Fahrzeuge über te_bridge an (Bereich `target`). Die
Einstellung `interaction` legt fest, wie Spieler sie benutzen (*seit 1.2.0*):

| Wert | |
|---|---|
| `auto` (Standard) | ein Target-Skript (ox_target, qb-target), wenn eines läuft, sonst ein Tasten-Hinweis |
| `target` | genauso: Ohne Target-Skript benutzen die Spieler den Tasten-Hinweis |
| `prompt` | immer ein Tasten-Hinweis (`[E] …`, angezeigt über den Bereich `textui`), auch wenn ein Target-Skript läuft. Treffen sich mehrere Optionen (zwei Resources an einem NPC), öffnet E ein kleines Menü (Bereich `menu`) und der Hinweis nennt die Option der Resource, die den NPC aufgestellt hat, und wie viele noch kommen (`[E] Bank (+1)`), oder nur `[E] Interagieren (+n)`, wenn das unbekannt ist. Ohne Menü-Skript nimmt E die erste Option, und der Hinweis nennt diese |

Das Feld im Panel **Einstellungen → Spiel-Oberfläche → Interaktion** ([Spiel-Oberfläche](configuration.de.md#game-ui))
geht `interaction` in `config/config.lua` vor; eine Änderung dort wirkt sofort, ohne Neustart: Entitäten wechseln
gleich zwischen Target-Skript und Hinweis, die Punkte innerhalb einer halben Sekunde. Reichweite (`distance`) und
`canInteract` jeder Option bleiben in jeder Art gleich. `locale = "de"` stellt die wenigen Texte, die te_bridge selbst
im Spiel zeigt, auf Deutsch um: den Hinweis und den [Admin-Hub](#te-staff) (Standard `en`).

```lua
-- te_bridge/config/config.lua
return {
    interaction = "prompt",
    locale = "de",
}
```

### Befehlsnamen { #befehlsnamen }

Jede te_-Resource registriert ihre Chat- und Konsolenbefehle über te_bridge. Ein Befehl hört auf seinen
englischen Namen (immer) und auf den Namen der eingestellten Sprache, z. B. `/report` und `/melden`.
Umbenennen kannst du Befehle in der Config der Resource, in der Tabelle `Commands` (in Configs mit
kleingeschriebenen Schlüsseln wie te_staff oder te_jobs: `commands`), Schlüssel ist der englische
Name:

```lua
-- te_staff/config/config.lua
return {
    commands = {
        report = 'ticket',                                      -- dieser Name statt des Sprachnamens
        te_quickmenu = { de = 'schnellmenue', en = 'qm' },      -- je Sprache; eine Sprache ohne Eintrag behält ihren Namen
        te_toggle_playerids = false,                            -- der Befehl ist aus
        -- _english = false,                                    -- auch die englischen Namen abschalten
    },
}
```

- Dein Name ersetzt den Namen der Sprache; der englische Name gilt weiter. Ein Wert gleich dem englischen Namen
  ändert nichts.
- `_english = false` schaltet die englischen Namen dieser Resource ab. Ein Befehl behält ihn, wenn er sonst keinen
  Namen hätte oder eine Tastenbelegung daran hängt.
- Rechte bleiben am englischen Namen: eine ACE-Zeile `command.<englischer Name>` gilt für jede Schreibweise.
  Tastenbelegungen speichert FiveM je Befehlsname, sie bleiben deshalb ebenfalls am englischen Namen.
- Befehle, die es nur für eine Taste gibt (`+tenitro`, Menü-Navigation …), behalten ihren festen Namen.
- Die Namen werden beim Start der Resource gelesen: nach einer Änderung die Resource neu starten.
- Welche Befehle eine Resource hat: ihr README und der Kommentar über `Commands` in ihrer `config.default.lua`.
- Ältere Einstellungen, die einen Befehl benannten (`AdminCommand`, `Command`, `StreamerCommand`, `command`,
  `statsCommand`, `Admin`, `Plot.command`, `Props.command`), gibt es nicht mehr; te_bridge meldet sie als
  unbekannte Einstellung. Die älteren Schlüssel in `Commands` von te_housing (`create`, `delete`, `build`,
  `tools`) und te_hud (`settings`) und in `commands` von te_radio (`device`, `layout`, `focus`, `block`, `unblock`,
  `blocks`) werden weiter gelesen.

### Discord-Log und Team-Aktionen { #discord-log-und-team-aktionen }

**Team-Aktionen speichert das Panel.** Jede Aktion eines Teammitglieds im Spiel — Admin-Menü und Quick Menu,
Admin-Befehle, Dev-Tools, Job- und Welt-Editor — geht über die Ereignis-Warteschlange ans Panel, ebenso Bundles: ein
Spieler öffnet oder leert eins, oder das Web-Panel schickt eine Erstattung. Sie bleiben so viele Tage, wie die Einstellung *Team-Aktionen aus dem Spiel: Tage aufbewahren* sagt (Reiter **Betrieb**, Standard 180,
Modul *IC-Menü & FiveM-Rechte*). Dafür braucht es weder ein Log-Skript noch einen Webhook.

**Discord-Webhooks** bringt te_bridge als Log-Anbieter `discord` mit. Die Webhooks gehören mit `set` in die
`server.cfg` (es sind Geheimnisse, nie `setr`):

```cfg
set te_bridge_log_webhook "https://discord.com/api/webhooks/<id>/<token>"            # Team-Aktionen, Warnungen, Fehler
set te_bridge_log_webhook_menu "https://discord.com/api/webhooks/<id>/<token>"       # Admin-Menü
set te_bridge_log_webhook_command "https://discord.com/api/webhooks/<id>/<token>"    # Admin-Befehle
```

| Kategorie | Was |
|---|---|
| `menu` | Aktionen im Admin-Menü und Quick Menu |
| `command` | Admin-Befehle anderer Resources (ox_lib, txAdmin …) |
| `devtools` | Dev-Tools (Laser) |
| `jobs`, `world` | Änderungen im Job- und Welt-Editor im Spiel |
| `bundle` | Bundles im Spiel geöffnet oder geleert, Erstattungen aus dem Web-Panel |
| der Resource-Name | Einträge anderer Resources, z. B. `te_bridge_log_webhook_te_carsteal` (eine Resource kann eine eigene Kategorie setzen) |

Ein Eintrag geht an den Webhook seiner Kategorie, und dieser bekommt jeden Eintrag seiner Kategorie. Sonst geht er
an `te_bridge_log_webhook`: Team-Aktionen immer, andere Einträge erst ab `discordLog.minLevel`
(Standard `warn`). So bleiben die info-Meldungen, die die Resources beim Start schreiben, aus dem Kanal; mit
`discordLog = { minLevel = "info" }` in `config/config.lua` kommen sie doch. Ohne Webhook wird nichts gesendet. Etwa 10 Sekunden
nach dem Start sagt eine Konsolenzeile, welche Kategorie wohin geht und ab welcher Stufe, ohne die Adressen.

Genutzt werden nur Discord-Webhook-Adressen. Die Nachrichten werden gebündelt (bis zu 10 Einträge je Nachricht)
und unter Discords Grenze gedrosselt. Titel ist die Aktion in der Sprache von `discordLog.language` („Revived“,
„Wiederbelebt“; eine unbekannte Aktion behält ihren Namen), darunter wer sie an wem ausgeführt hat. Niemand wird
gepingt; IP-Adressen, Tokens, Hardware-IDs und rohe Discord-IDs bleiben draußen.

| Einstellung (`config/config.lua`) | Standard | Bedeutung |
|---|---|---|
| `discordLog.level` | `"info"` | niedrigste Stufe, die überhaupt an einen Webhook geht: `debug`, `info`, `warn`, `error` |
| `discordLog.minLevel` | `"warn"` | niedrigste Stufe der Einträge ohne Team-Aktion an `te_bridge_log_webhook` (Team-Aktionen gehen immer). Früher die ConVar `te_bridge_log_webhook_min_level`; setzt die server.cfg sie noch, warnt die Konsole beim Start, dass sie ignoriert wird — Zeile entfernen |
| `discordLog.language` | `"en"` | Sprache der Nachrichten: `en`, `de` |
| `discordLog.alongside` | `true` | die Webhooks bekommen die Einträge auch, wenn in `integrations.log` ein anderes Log-Skript steht |

Mit `integrations = { log = "discord" }` ist Discord selbst das Log-Skript; `auto` wählt es nie. Steht dort ein
anderes Log-Skript, bekommen die Webhooks jeden Eintrag zusätzlich, außer du setzt `discordLog = { alongside = false }`:
dann senden sie nur bei `log = "discord"`.

### Staff-Menü `te_staff` { #te-staff }

Installation, ACE-Zeilen und Einstellungen: [te_staff](te-staff.de.md#installation).

te_staff ist optional: jede te_-Resource läuft ohne. Die Admin-Oberflächen der Resources (Preiskatalog von te_economy,
Vorlagen von te_hud) behalten ihren eigenen Befehl und ihre ACE und stehen zusätzlich an einer Stelle: mit te_staff als
Punkte seiner unteren Leiste (der Preiskatalog erscheint sogar in dessen Fenster), ohne im eigenen Hub von te_bridge, Befehl `/teadmin` (für jeden Spieler, zeigt nur, was seine ACE
erlaubt; `teadmin` in der Server-Konsole listet alle Werkzeuge mit ihrer ACE). Die Einstellung `integrations.admin`
wählt den Einstieg (`auto` = te_staff, solange es läuft, `none` = immer der Hub). Der Hub spricht die Sprache aus
`locale` in der Config von te_bridge, nicht die des Spiels beim Spieler. Für Entwickler:
[Admin-Werkzeuge](bridge-api.de.md#admin-tools).

## Framework-Erkennung

Das Framework ist der Integrations-Bereich `framework`: Mit `auto` sucht die Bridge nach `qbx_core`,
dann nach `qb-core`, dann nach `es_extended` (Qbox startet auch qb-core, deshalb wird es zuerst
geprüft). `framework = "esx"` (`qbcore`, `qbox`) in `config.lua` überspringt die Erkennung. Ein
Framework, das nach der Bridge startet, wird gefunden, sobald es läuft.

| | ESX | QBCore / Qbox |
|---|---|---|
| Charakter-ID | `users.identifier` (`char<slot>:<hash>` mit Multicharacter) | `citizenid` |
| Slot | Zahl aus dem Identifier | `PlayerData.cid` |
| Konten | `cash` = `money`, `bank`, `black` = `black_money` | `cash`, `bank`; kein `black` |
| Eigene Fahrzeuge | `owned_vehicles` (`owner`, `plate`, `vehicle`, `stored`, `type`) | `player_vehicles` (`citizenid`, `license`, `plate`, `mods`, `state`, `vehicle`, `hash`, `garage`) |

Optionale Fahrzeugspalten (`garage_id`/`garage`/`parking`, `model_name`, `nickname`, …) und die
Tabellen `impound_records` und `vehicle_parking` werden genutzt, wenn die Datenbank sie hat; die Bridge
liest die Spalten einmal aus `information_schema`.

## Tabellen, Postfach und Items

Die Bridge besitzt einige Tabellen in der Spiel-Datenbank und legt sie bei jedem Start aus
`te_bridge/sql/*.sql` an (`CREATE TABLE IF NOT EXISTS`); der Datenbank-Benutzer braucht dafür das Recht
`CREATE`.

| Tabelle | Geschrieben von | Zweck |
|---|---|---|
| `te_bridge_actions` | Panel (Zeile), Bridge (Antwort) | Postfach: Das Panel legt eine Zeile mit `status = 'pending'` an, die Bridge holt sie alle 5 Sekunden ab und antwortet mit `done` oder `error` und einem kurzen `result`. Funktioniert für jeden Server, dessen Spiel-Datenbank das Panel erreicht, auch wenn das Panel seine Bridge nie aufruft |
| `te_bridge_state` | beide | Zustand als Schlüssel/Wert (`items.registry`, `items.applied_revision`, `items.loaded_revision`, `items.packed_revision` (was die Spieler beim Start von te_bridge bekommen haben), `items.stub` (`ok`, `outdated`, `missing`, `n/a` ohne ox_inventory; mit jeder Rückmeldung), `items.reported_at`, `items.error`; `resources.state`, `resources.paths` (Ordner relativ zum Resources-Ordner, aus `GetResourcePath`), `resources.scanned_at` (Epoch-Sekunden); `items.published_revision` und `resources.watch` vom Panel) |
| `te_config_snapshot`, `te_config_active`, `te_config_file` | Panel (Snapshot, Revision), Bridge (übernommene Revision, Dateistand) | [Config-Kanal](bridge-api.de.md#config-channel): Einstellungsblöcke, die eine Resource ohne Neustart übernimmt; Postfach-Auftrag `config.changed` |
| `te_items` | Panel | aus dem Panel veröffentlichte Items; `code` hält die Felder mit Code, wo der Server das erlaubt |
| `te_item_report` | Bridge | was das laufende Inventar kennt und wo jedes Item definiert ist; `code_error` nennt, warum der Code eines Items nicht geladen hat |

Aufträge: `items.reload` (übergibt `te_items` erneut an das Inventar und meldet danach), `items.report`
(nur melden) und `resources.scan` (meldet den Zustand der Resources der Item-Erweiterungen). Wie die Items
zu ox_inventory, qb-core und ESX kommen und der Stub für `ox_inventory/data/items.lua` stehen in
[items.de.md](items.de.md).

Die Resource-Zustände (`GetResourceState` jedes Namens aus `resources.watch`, bis das Panel eine Liste
geschrieben hat die eingebaute) schreibt die Bridge beim Start, sobald eine davon startet oder stoppt, und
auf `resources.scan`. Daraus schlägt das Panel seine [Item-Erweiterungen](items.de.md#erweiterungen) vor.

Spalten, die zu einer bestehenden Tabelle dazukommen, legt die Bridge beim Start mit `ALTER TABLE … ADD
COLUMN` an, wenn `information_schema` sie nicht kennt (MySQL hat kein `ADD COLUMN IF NOT EXISTS`). Für
neue Installationen stehen sie auch in der `CREATE`-Anweisung; `CREATE TABLE IF NOT EXISTS` allein ändert
eine vorhandene Tabelle nie.
