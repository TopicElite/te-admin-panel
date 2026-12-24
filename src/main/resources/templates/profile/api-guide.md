# {{PANEL_NAME}} – API für KI-Werkzeuge

> Erzeugt vom {{PANEL_NAME}} am {{GENERATED_AT}} für {{USER}}. Neueste Fassung: {{PANEL_URL}}/profile/api-tokens/guide.md
> Diese Datei kann ins Projekt (z. B. neben die Anweisungsdatei, die dein KI-Werkzeug liest). Sie enthält **keinen** Token.
> **API-Stand dieser Anleitung: {{API_REVISION}}.** Meldet die API einen höheren Stand, siehe „API-Stand“ unten.

Mit einem persönlichen API-Token erledigst du (die KI) im {{PANEL_NAME}} Aufgaben im Namen deines Menschen:
Deploy-Anfragen anlegen und pflegen, Changelog-Zeilen schreiben, Items, Shops, Ankauf und Crafting pflegen und auf den
Testserver bringen und txAdmin auf dem **Testserver** bedienen.
Der Token kann nie mehr als sein Besitzer und nur das, was beim Erstellen angehakt wurde.

## Regeln – unbedingt einhalten

1. **Den Token nie ausgeben, nie in eine Datei, ein Repository, einen Commit, ein Log oder einen Chat schreiben.**
   Er steht nur in der Umgebungsvariable `PANEL_TOKEN`. In Befehlen immer `$PANEL_TOKEN` verwenden, nie den Wert.
2. **Vor der ersten Aufgabe `GET /me` aufrufen.** Die Antwort sagt, welche Berechtigungen gerade wirken. Fehlt eine,
   die Aufgabe nicht versuchen, sondern dem Menschen sagen, welche Berechtigung (Tabelle unten) fehlt.
   Ist `api.revision` dort höher als der Stand dieser Anleitung ({{API_REVISION}}), zuerst
   `GET /changes?since={{API_REVISION}}` lesen und danach arbeiten.
3. **Nichts auf dem Live-Server.** Freigeben, Transfer, Rollback, Changelog senden und txAdmin auf Live gibt es per
   Token nicht. „Auf den Live bringen“ heißt: eine Deploy-Anfrage anlegen. Den Transfer macht das Team im Panel.
4. **Vor Befehlen auf dem Testserver** (Konsole, Resources, Neustart) kurz sagen, was passiert. Server stoppen oder
   neu starten nur, wenn der Mensch das ausdrücklich will.
5. **Changelog-Texte** sind für Spieler: kurz, in der Sprache eurer Community, keine Dateinamen, keine Ursachen, kein „INTERN“.
   **Ein Punkt je Zeile**, höchstens 10 Punkte mit je 200 Zeichen. Lieber zwei kurze Punkte als ein langer Satz.
6. Bei `4xx` die Meldung (`message`) lesen und dem Menschen weitergeben, nicht blind wiederholen. `429`: den Wert aus
   `Retry-After` abwarten.

## Einrichtung

```bash
export PANEL_URL="{{PANEL_URL}}"
export PANEL_TOKEN="tep_…"   # vom Menschen gesetzt, nicht von dir
curl -s -H "Authorization: Bearer $PANEL_TOKEN" "$PANEL_URL/api/v1/me"
```

- Adresse: `{{API_BASE}}`. Jede Anfrage braucht `Authorization: Bearer $PANEL_TOKEN`.
- Rümpfe sind JSON (`Content-Type: application/json`). **Unbekannte Felder werden abgewiesen** (`400 UNKNOWN_FIELD`).
- Fehler haben immer `{"code": "...", "message": "...", "apiRevision": N}`. `message` ist englisch, egal welche Sprache das
  Panel hat; auf `code` prüfen, nicht auf den Text.

## API-Stand

Jede Antwort trägt den Header `X-TE-API-Revision`, jede Fehlerantwort das Feld `apiRevision`, `GET /me` das Feld
`api.revision` samt letzter Änderung. Ist der Wert höher als {{API_REVISION}}, hat sich die API seit dieser Anleitung
geändert: `GET /changes?since={{API_REVISION}}` liefert alle Neuerungen (`revision`, `date`, `panelVersion`, `title`,
`details`). Danach dem Menschen kurz sagen, was neu ist, und ihm anbieten, diese Datei neu herunterzuladen.

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /me` | jeder Token | Besitzer, wirksame Scopes, Ablauf, API-Stand |
| `GET /changes?since=N` | jeder Token | Neuerungen der API nach Stand `N` (ohne `since` alle) |
- Jeder Token gilt nur von den hinterlegten IP-Adressen. Hat sich die IP geändert, kommt `403 IP_NOT_ALLOWED` mit
  der neuen IP. Dann trägt der Mensch sie im Panel unter Profil → API-Tokens → **Bearbeiten** ein; der Token bleibt
  derselbe. Dasselbe gilt für fehlende Berechtigungen (`403 MISSING_SCOPE`): Der Mensch hakt sie dort an.

## Berechtigungen (Scopes)

„Für dich wählbar“ = der Besitzer hatte beim Erzeugen dieser Datei das nötige Recht. Was **wirklich** wirkt, sagt `GET /me`.

{{SCOPES}}

## Deploy-Anfragen

Pfade sind relativ zu `resources/` auf dem Quellserver, z. B. `[scripts]/my_jobs` oder `[scripts]/my_world/config.lua`.
Die Quelle ist immer ein Testserver. Ohne `sourceServer`/`targetServer` gilt die Vorauswahl des Panels; welche
Server es gibt, sagt `GET /deploy-servers`. Erst prüfen, dass die Datei auf der Quelle liegt und dort die freigegebene Fassung ist.

| Aufruf | Scope | Zweck |
|---|---|---|
| `POST /deploy-requests` | `deploy:create` | Anfrage anlegen → `201` mit `id` |
| `GET /deploy-requests?status=PENDING` | `deploy:read` | eigene Anfragen (neueste 50) |
| `GET /deploy-requests/{id}` | `deploy:read` | eine eigene Anfrage |
| `PATCH /deploy-requests/{id}` | `deploy:edit` | eigene **offene** Anfrage ändern, nur mitgeschickte Felder |
| `DELETE /deploy-requests/{id}` | `deploy:edit` | eigene offene Anfrage zurückziehen |
| `GET /deploy-servers` | `deploy:create` oder `deploy:browse` | mögliche Quellen (Testserver) und Ziele mit `key`, Vorauswahl |
| `GET /dev-files?path=[scripts]&server=<key>` | `deploy:browse` | Ordnerinhalt auf einem Testserver, ohne `server` die Vorauswahl |

Felder für `POST` (und optional für `PATCH`):

| Feld | Pflicht | Inhalt |
|---|---|---|
| `filePaths` | ja | Liste, höchstens 30, keine doppelten; das Panel prüft, dass es sie auf der Quelle gibt |
| `sourceServer` | nein | `key` eines Testservers aus `GET /deploy-servers`, Standard: Vorauswahl |
| `targetServer` | nein | `key` eines Zielservers, Standard: Vorauswahl |
| `changelogMessage` | ja | Spielersprache, **ein Punkt je Zeile**: Text mit `\n` oder Liste von Texten, höchstens 10 Punkte mit je 200 Zeichen |
| `category` | ja | `SCRIPT`, `MAPS`, `VEHICLE`, `CLOTHING` |
| `changeType` | ja | `NEW`, `CHANGED`, `FIX`, `REMOVED` |
| `transferMode` | nein | `COPY` (Standard) oder `DELETE_AND_REUPLOAD`. Löschen auf Live gibt es per API nicht |
| `devNote` | nein | Notiz fürs Team, nur für Zeitvorgaben wie „erst Sonntag ziehen“, sonst weglassen |
| `planeTickets` | nein | Plane-Kürzel, z. B. `["PROJ-121"]` |
| `changelogInternal` | nein | `true` = nur im internen Team-Log |

```bash
curl -s -X POST "$PANEL_URL/api/v1/deploy-requests" \
  -H "Authorization: Bearer $PANEL_TOKEN" -H "Content-Type: application/json" \
  -d '{"filePaths":["[scripts]/my_jobs"],"changelogMessage":["Jobs: Ränge lassen sich umsortieren","Jobs: Gehalt je Rang einstellbar"],"category":"SCRIPT","changeType":"CHANGED","planeTickets":["PROJ-121"]}'
```

Jeder Punkt wird im Changelog eine eigene Zeile mit dem Emoji des Typs. Die Antwort enthält `changelogMessage` (die
Punkte mit `\n` verbunden) und `changelogPoints` (Liste). Ist ein Punkt zu lang oder sind es zu viele, kommt
`400 INVALID_FIELD` mit `limits`, `pointLengths` und `hint`: den Text dann in kürzere Punkte teilen.

Wichtige Fehler: `422 PATHS_NOT_ON_DEV` (fehlt auf der Quelle, Liste in `missing`), `422 UNKNOWN_SERVER`, `422 INVALID_PATHS`, `422 PATHS_OUTSIDE_RESOURCES`
(Pfad führt über einen Symlink aus `resources/` hinaus), `409 NOT_PENDING` (schon freigegeben),
`409 TOO_MANY_OPEN` (20 offene API-Anfragen), `429` (10 neue Anfragen je Stunde).

## Changelog

Weitere Changelog-Zeilen ohne Dateien (früher „leere Anfrage direkt auf DEPLOYED“) gehen über `changelog-entries`.
Jede Zeile wird ein eigener Punkt im nächsten Changelog-Post. Gesendet wird er vom Team im Panel. `text` hat dieselben
Regeln wie `changelogMessage` (ein Punkt je Zeile, Text mit `\n` oder Liste, 10 × 200 Zeichen). Die Antwort enthält
zusätzlich `points`.

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /changelog-entries` | `changelog:entries` | offene Zeilen des nächsten Changelogs |
| `POST /changelog-entries` | `changelog:entries` | `{"text","category","changeType","internal"?,"tickets"?}` |
| `PATCH /changelog-entries/{id}` | `changelog:entries` | `text`, `category`, `changeType`, `internal` |
| `DELETE /changelog-entries/{id}` | `changelog:entries` | Zeile verwerfen |
| `GET /panel-changelog?limit=20` | `panel-changelog:write` | Einträge unter `/changelog` (Panel-Versionen); `translations` = weitere Sprachen je Kürzel (`{"de": {"title","body"}}`), nur lesbar |
| `POST /panel-changelog` | `panel-changelog:write` | `{"title","category","version","body"}`, `category` = `PANEL`, `IC_MENU` oder `GENERAL`; gleicher Titel + Version → `409 DUPLICATE` |
| `PATCH` / `DELETE /panel-changelog/{id}` | `panel-changelog:write` | ändern (nur `title`/`body` der Grundfassung, Übersetzungen bleiben) bzw. löschen |

## Inventar: Items, Shops, Ankauf, Crafting

Dieselben Daten wie unter `/fivem/items`, `/fivem/shops`, `/fivem/sellshops` und `/fivem/crafting`, mit denselben
Prüfungen.

Ablauf wie im Browser:
1. Speichern (`POST`/`PATCH`/`DELETE`) → Entwurf (`DRAFT`). Auf dem Testserver ändert sich noch nichts.
2. `POST /inventory/generate-dev` → schreibt **alle** Inventar-Dateien auf den **Testserver** und setzt **alle**
   Entwürfe auf `TESTING`, auch die anderer. Vorher `GET /inventory/status` lesen und dem Menschen sagen, was
   dabei mitgeht. Manche Resources lesen ihre Config erst beim Neustart.
3. Auf dem Testserver prüfen (lassen).
4. `POST /inventory/publish` je Bereich → `TESTING` wird `REVIEW`, dazu eine Deploy-Anfrage. Freigeben und auf den
   Live-Server übertragen macht das Team im Panel.

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /items?q=&state=` | `items:read` | alle Items kurz; `q` sucht in Name und Label, `state` = `DRAFT`/`TESTING`/`REVIEW`/`PUBLISHED` |
| `GET /items/{name}` | `items:read` | ein Item mit allen Feldern |
| `POST /items` | `items:write` | anlegen; Pflicht `name` (nur `a-z 0-9 _ -`), `label` |
| `PATCH /items/{name}` | `items:write` | nur die gesendeten Felder ändern; `name` im Rumpf benennt um |
| `DELETE /items/{name}` | `items:write` | löschen (die Löschung läuft als Platzhalter durch denselben Ablauf) |
| `GET /shops`, `GET /shops/{shopKey}` | `shops:read` | Shops (ox_inventory) mit Zeilen |
| `POST /shops`, `PATCH`/`DELETE /shops/{shopKey}` | `shops:write` | Pflicht `shopKey`, `label`; `items` = `[{"item","price","grade"?,"metadata"?}]` |
| `GET /sellshops`, `GET /sellshops/{sellKey}` | `shops:read` | Ankauf-Shops |
| `POST /sellshops`, `PATCH`/`DELETE /sellshops/{sellKey}` | `shops:write` | Pflicht `sellKey`, `label`; `items` = `[{"item","price"}]`, `currency` = `cash` oder `black` |
| `GET`/`POST /crafting/categories`, `GET`/`PATCH`/`DELETE /crafting/categories/{catKey}` | `crafting:read` / `crafting:write` | `{"catKey","label"}` |
| `GET /crafting/recipes?category=`, `POST`, `GET`/`PATCH`/`DELETE /crafting/recipes/{id}` | `crafting:read` / `crafting:write` | Pflicht `categoryKey`, `itemName`; `ingredients` = `[{"item","count"}]` |
| `GET`/`POST /crafting/workbenches`, `GET`/`PATCH`/`DELETE /crafting/workbenches/{id}` | `crafting:read` / `crafting:write` | Pflicht `label`; `jobs`, `categories` als Liste |
| `GET /inventory/status` | einer der Lese-Scopes, `inventory:generate-dev` oder `inventory:publish` | je Bereich: was auf `DRAFT`, `TESTING`, `REVIEW` steht |
| `POST /inventory/generate-dev` | `inventory:generate-dev` | „Auf Dev generieren“, Rumpf leer |
| `POST /inventory/publish` | `inventory:publish` | `{"area","changelogMessage","changelogInternal"?,"devNote"?,"planeTickets"?}`, `area` = `ITEMS`, `SHOPS`, `SELLSHOPS` oder `CRAFTING` |

- **Felder:** Lies zuerst einen vorhandenen Eintrag mit `GET`. Die Antwort nennt alle schreibbaren Felder in genau
  der Form, die `POST`/`PATCH` annimmt. Unbekannte Felder → `400 UNKNOWN_FIELD`.
- **Textfelder mit Spalten** (ein Eintrag je Zeile, als Text mit `\n` oder als Liste; Spalten mit `|`):
  `groupsText` = `job|mindest-grade`, `locationsText` = `x|y|z`, `targetsText` =
  `x|y|z|length|width|heading|minZ|maxZ|distance`, `modelText` = ein Modell je Zeile, `coordsText` (Ankauf, Werkbank)
  = `x|y|z`. Nur Zahlen, sonst `422 VALIDATION_FAILED`.
- **`PATCH`** ändert nur, was im Rumpf steht. Ein gesendetes `items` bzw. `ingredients` ersetzt **alle** Zeilen.
  Fehlt es, bleiben sie stehen. `null` leert ein Feld.
- **Raw-Lua** (`rawLua`, Zusatz-Lua `items[].extraLua`) nur mit dem Recht „Raw-Lua bearbeiten“, sonst
  `403 NO_PERMISSION`. Ohne das Recht fehlt `rawLua` in den Antworten (`rawLuaHidden: true`), lass das Feld dann weg.
- **Prüfungen** wie im Browser (Name, Klammern, Animations-Blöcke nur als Daten, Zahlen, Item-Verweise beim Rauchen)
  → `422 VALIDATION_FAILED` mit der Meldung. Unbekannte Items in Shop-, Ankauf- oder Rezept-Zeilen sperren nicht,
  stehen aber in `warnings`. Das dem Menschen sagen.
- **Ankauf und Wirtschaft:** Ist der Wirtschafts-Katalog angebunden (`economyLinked`), gehen Preise als Katalog-Revision
  mit. Optional `economyComment`. Meldet der Katalog Warnungen → `409 ECONOMY_WARNINGS`, nichts gespeichert. Nur wenn
  der Mensch sie bestätigt, mit `"economyConfirmed": true` erneut senden.
- `generate-dev`: `422 NOT_CONFIGURED` ohne Arbeitsserver, `422 GENERATE_ABORTED` (ungültige Daten, nichts geschrieben),
  `422 GENERATE_FAILED` (nichts geschrieben, jede Datei übersprungen — die Meldung nennt je Datei den Grund), höchstens
  6 Läufe je Stunde. `publish`: `409 NOTHING_TESTING` (erst generieren), `409 DATABASE_ROUTE` (das Ziel bekommt Items
  aus seiner Game-DB: keine Deploy-Anfrage, der Mensch veröffentlicht im Panel unter „Items in der Game-DB“),
  `422 NOT_CONFIGURED` (kein Dateipfad für den Bereich, Einstellungen → Server → Inventar); zählt zu den Grenzen der
  Deploy-Anfragen (10 je Stunde, 20 offene). Die Antwort nennt `deployRequestId`.

```bash
curl -s -X PATCH -H "Authorization: Bearer $PANEL_TOKEN" -H "Content-Type: application/json" \
  -d '{"weight":250,"description":"Frisch gebacken"}' "$PANEL_URL/api/v1/items/bread"
```

## txAdmin – nur Testserver

`{server}` ist der `key` aus `GET /txadmin/servers`. Live-Server und unbekannte Server antworten `404 UNKNOWN_SERVER`,
Testserver ohne eingerichteten txAdmin-Zugang `422 NOT_CONFIGURED`. Jede Route braucht zusätzlich dasselbe
txAdmin-Recht wie im Panel (sonst `403 NO_PERMISSION`).

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /txadmin/servers` | `txadmin-test:read` | Testserver mit `key`, `name` und ob txAdmin eingerichtet ist |
| `GET /txadmin/{server}/status` | `txadmin-test:read` | läuft der Server, Zustand, nächster Restart |
| `GET /txadmin/{server}/resources` | `txadmin-test:read` | Resource-Liste mit Status |
| `GET /txadmin/{server}/console?chars=20000` | `txadmin-test:read` | Ende der Konsole als Text |
| `GET /txadmin/{server}/logs/server?limit=200` | `txadmin-test:read` | Server-Log |
| `GET /txadmin/{server}/logs/system?scope=console` | `txadmin-test:read` | txAdmin-System-Log (`scope=action`: Aktions-Log) |
| `POST /txadmin/{server}/resources` | `txadmin-test:resources` | `{"action":"RESTART","resource":"my_jobs"}`; auch `START`, `STOP`, `ENSURE`, `REFRESH` (ohne `resource`) |
| `POST /txadmin/{server}/console` | `txadmin-test:console` | `{"command":"…"}`, bis 2000 Zeichen; ohne txAdmin-Recht „Console: Write“ des Panel-Kontos `422 TXADMIN_REJECTED` |
| `POST /txadmin/{server}/server` | `txadmin-test:control` | `{"action":"restart","confirmName":"<name>"}`; `action` = `start`, `stop` oder `restart`, die letzten beiden nur mit `confirmName` = Name des Servers |

Typischer Ablauf nach einer Änderung an einer Resource auf dem Testserver (`key` hier `test-server`):

```bash
curl -s -X POST "$PANEL_URL/api/v1/txadmin/test-server/resources" \
  -H "Authorization: Bearer $PANEL_TOKEN" -H "Content-Type: application/json" \
  -d '{"action":"ENSURE","resource":"my_jobs"}'
sleep 3
curl -s -H "Authorization: Bearer $PANEL_TOKEN" "$PANEL_URL/api/v1/txadmin/test-server/console?chars=4000"
```

## Grenzen

- 60 Aufrufe je Minute und Token, 20 txAdmin-Befehle je Minute, 20 Ordner-Abrufe je Minute.
- Jeder Aufruf steht mit Zeit, Ergebnis und IP im Protokoll des Tokens.
- Verliert der Besitzer ein Recht, wirkt der Token dafür sofort nicht mehr. Bei Sperre oder Verlust der Team-Rolle
  wird er endgültig widerrufen.
