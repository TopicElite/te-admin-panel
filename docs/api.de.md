# API

Das Panel bietet unter `/api/v1` eine kleine REST-API für Skripte und KI-Werkzeuge: Deploy-Anfragen,
Changelog-Zeilen, Items, Shops, Ankauf und Crafting sowie txAdmin auf Testservern. Sie kann genau das, was
ihr Besitzer im Browser könnte, nie mehr. Wie Teammitglieder ihre Tokens anlegen und verwalten, steht im
Handbuch unter [API-Tokens](handbook/api-tokens.de.md).

Tokens sind ein [Modul](modules.de.md) (`api-tokens`), und jede Route gehört zum Modul ihrer Funktion: Die
Route eines abgeschalteten Moduls antwortet mit `404`.

## Anmeldung { #authentication }

Jede Anfrage trägt einen persönlichen Token als Bearer-Token:

```bash
curl -s -H "Authorization: Bearer $PANEL_TOKEN" "https://panel.example.com/api/v1/me"
```

- Tokens beginnen mit `tep_`. Das Panel speichert nur ihren SHA-256-Hash und zeigt den Token ein einziges
  Mal, beim Anlegen.
- Die API hat eine eigene Security-Kette: keine Sitzung, kein CSRF, keine Cookies. Alles andere unter
  `/api/v1` wird abgewiesen.
- **Jeder Token ist an IP-Adressen gebunden.** Eine Anfrage von einer anderen Adresse bekommt
  `403 IP_NOT_ALLOWED` mit der Adresse, von der sie kam. Der Besitzer ändert Adressen und Scopes eines
  Tokens jederzeit; der Token bleibt derselbe.
- Jeder Scope entspricht dem Recht, das man für dieselbe Aktion im Browser braucht. Der Besitzer muss es
  **bei jeder Anfrage** noch haben: Ein Token kann nie mehr als sein Besitzer, und verliert der Besitzer ein
  Recht, wirkt der Scope sofort nicht mehr. Eine Sperre des Besitzers oder der Verlust der Team-Rolle
  widerruft den Token endgültig.

## Scopes { #scopes }

| Scope | Recht im Browser |
|---|---|
| `deploy:create`, `deploy:read`, `deploy:edit`, `deploy:browse` | `canCreateDeployRequest` |
| `changelog:entries` | `canManageDeployRequests` |
| `panel-changelog:write` | Administrator |
| `items:read`, `items:write` | `canManageItems` |
| `shops:read`, `shops:write` | `canManageShops` |
| `crafting:read`, `crafting:write` | `canManageCrafting` |
| `inventory:generate-dev`, `inventory:publish` | eines der drei Inventar-Rechte |
| `txadmin-test:read` | irgendein txAdmin-Recht für Testserver |
| `txadmin-test:resources` | `canManageTxAdminResourcesTest` |
| `txadmin-test:console` | `canUseTxAdminConsoleTest` |
| `txadmin-test:control` | `canControlTxAdminTest` |

Scopes eines abgeschalteten Moduls lassen sich nicht wählen. Bewusst **ohne** Scope: Deploy-Anfragen
freigeben oder übertragen, zurückrollen, einen Changelog nach Discord senden und alles auf einem
Live-Server. Das bleibt bei Menschen im Browser.

## Anfragen und Fehler { #requests-and-errors }

- Rümpfe sind JSON (`Content-Type: application/json`). **Unbekannte Felder werden abgewiesen** mit
  `400 UNKNOWN_FIELD`.
- Jeder Fehler hat die Form `{"code": "...", "message": "...", "apiRevision": N}`. Typische Codes:
  `MISSING_SCOPE`, `NO_PERMISSION`, `IP_NOT_ALLOWED`, `INVALID_FIELD`, `VALIDATION_FAILED`,
  `UNKNOWN_SERVER`, `NOT_CONFIGURED`.
- `message` ist immer **englisch**, egal welche Sprache der Besitzer oder das Panel benutzt. `VALIDATION_FAILED`
  nennt denselben Grund wie die Seite. Auf `code` prüfen, nie auf den Text: Texte können sich ändern.
- `429` kommt mit `Retry-After`.
- `PATCH` ändert nur die Felder im Rumpf; `null` leert ein Feld. Ein mitgeschicktes Listenfeld (`items`,
  `ingredients`) ersetzt alle Zeilen.

## API-Stand { #revision }

Jede Antwort trägt den Header `X-TE-API-Revision`, jeder Fehler das Feld `apiRevision`. `GET /me` nennt den
aktuellen Stand und seine letzte Änderung. `GET /changes?since=N` listet jede Änderung nach Stand `N`
(`revision`, `date`, `panelVersion`, `title`, `details`). Ein Client, der für Stand `N` geschrieben ist,
liest diese Liste, wenn das Panel eine höhere Zahl meldet.

## Endpunkte { #endpoints }

Alle Pfade unten sind relativ zu `/api/v1`.

### Token { #token }

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /me` | jeder | Besitzer, wirksame Scopes, Ablauf, API-Stand |
| `GET /changes?since=N` | jeder | Änderungen der API nach Stand `N` |

### Deploy-Anfragen { #deploy-requests }

| Aufruf | Scope | Zweck |
|---|---|---|
| `POST /deploy-requests` | `deploy:create` | Anfrage anlegen → `201` mit `id` |
| `GET /deploy-requests?status=` | `deploy:read` | eigene Anfragen (neueste 50) |
| `GET /deploy-requests/{id}` | `deploy:read` | eine eigene Anfrage |
| `PATCH /deploy-requests/{id}` | `deploy:edit` | eigene **offene** Anfrage ändern |
| `DELETE /deploy-requests/{id}` | `deploy:edit` | eigene offene Anfrage zurückziehen |
| `GET /deploy-servers` | `deploy:create` oder `deploy:browse` | mögliche Quell- (Test-) und Zielserver mit `key` und Vorauswahl |
| `GET /dev-files?path=&server=` | `deploy:browse` | Ordnerinhalt auf einem Testserver |

Felder für `POST`: `filePaths` (Pflicht, bis 30, relativ zu `resources/` auf dem Quellserver, dort geprüft),
`sourceServer` und `targetServer` (`key`, Standard aus dem Panel), `changelogMessage` (Pflicht, ein Punkt je
Zeile: Text mit `\n` oder Liste, höchstens 10 Punkte mit je 200 Zeichen), `category` (`SCRIPT`, `MAPS`,
`VEHICLE`, `CLOTHING`), `changeType` (`NEW`, `CHANGED`, `FIX`, `REMOVED`), `transferMode` (`COPY` oder
`DELETE_AND_REUPLOAD`), `devNote`, `changelogInternal`. Grenzen: 10 neue Anfragen je Stunde, 20 offene je
Token.

### Changelog { #changelog }

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET`, `POST /changelog-entries` | `changelog:entries` | offene Zeilen des nächsten Changelogs; eine anlegen (`text`, `category`, `changeType`, `internal`) |
| `PATCH`, `DELETE /changelog-entries/{id}` | `changelog:entries` | Zeile ändern oder verwerfen |
| `GET`, `POST /panel-changelog` | `panel-changelog:write` | Einträge des Panel-Changelogs (`title`, `category`, `version`, `body`; nur lesbar `translations` je Sprachkürzel, z. B. `{"de": {"title", "body"}}`) |
| `PATCH`, `DELETE /panel-changelog/{id}` | `panel-changelog:write` | einen ändern oder löschen (`title`/`body` sind die Grundfassung, Übersetzungen bleiben) |

### Items, Shops, Ankauf und Crafting { #inventory }

Dieselben Daten und Prüfungen wie auf den Seiten des Panels, mit demselben Ablauf: Speichern ergibt einen
Entwurf, `generate-dev` schreibt die Dateien auf den Arbeitsserver und setzt **alle** Entwürfe auf Test,
`publish` setzt einen Bereich auf Review und legt eine Deploy-Anfrage an. Ohne Pfade legt `publish` keine Anfrage
an: Items, deren Ziel sie aus der Spiel-Datenbank bekommt, antworten `409 DATABASE_ROUTE` (veröffentlichen unter *Items in
der Spiel-Datenbank*), ein Bereich ohne Dateipfad auf dem Server `422 NOT_CONFIGURED` ([Dateipfade](items.de.md#dateipfade)).

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /items?q=&state=`, `GET /items/{name}` | `items:read` | Liste, ein Item mit allen Feldern |
| `POST /items`, `PATCH`/`DELETE /items/{name}` | `items:write` | anlegen, ändern (`name` im Rumpf benennt um), löschen |
| `GET /shops`, `GET /shops/{shopKey}` | `shops:read` | Shops mit ihren Zeilen |
| `POST /shops`, `PATCH`/`DELETE /shops/{shopKey}` | `shops:write` | anlegen, ändern, löschen |
| `GET /sellshops`, `GET /sellshops/{sellKey}` | `shops:read` | Ankauf-Shops |
| `POST /sellshops`, `PATCH`/`DELETE /sellshops/{sellKey}` | `shops:write` | anlegen, ändern, löschen |
| `/crafting/categories`, `/crafting/recipes`, `/crafting/workbenches` (`GET`, `POST`, `GET`/`PATCH`/`DELETE …/{Schlüssel oder ID}`) | `crafting:read` / `crafting:write` | Kategorien, Rezepte, Werkbänke |
| `GET /inventory/status` | ein Lese-Scope oder ein Inventar-Scope | je Bereich: was Entwurf, Test, Review ist |
| `POST /inventory/generate-dev` | `inventory:generate-dev` | auf dem Arbeitsserver generieren (höchstens 6 Läufe je Stunde) |
| `POST /inventory/publish` | `inventory:publish` | `{"area", "changelogMessage", …}`, Bereich `ITEMS`, `SHOPS`, `SELLSHOPS` oder `CRAFTING` |

Lies zuerst einen vorhandenen Eintrag: Die Antwort nennt jedes schreibbare Feld genau in der Form, die
`POST` und `PATCH` annehmen. Raw-Lua-Felder brauchen das Recht, Raw-Lua zu bearbeiten; ohne es fehlen sie in
den Antworten (`rawLuaHidden: true`), und Schreiben ergibt `403 NO_PERMISSION`.

### txAdmin auf Testservern { #txadmin }

`{server}` ist der `key` aus `GET /txadmin/servers`. Live-Server und unbekannte Server antworten mit
`404 UNKNOWN_SERVER`, ein Testserver ohne txAdmin-Zugang mit `422 NOT_CONFIGURED`. Jede Route braucht
zusätzlich dasselbe txAdmin-Recht wie im Browser.

| Aufruf | Scope | Zweck |
|---|---|---|
| `GET /txadmin/servers` | `txadmin-test:read` | Testserver mit `key`, `name`, txAdmin eingerichtet oder nicht |
| `GET /txadmin/{server}/status` | `txadmin-test:read` | läuft, Zustand, nächster Restart |
| `GET /txadmin/{server}/resources` | `txadmin-test:read` | Resources mit Zustand |
| `GET /txadmin/{server}/console?chars=` | `txadmin-test:read` | Ende der Konsole |
| `GET /txadmin/{server}/logs/server`, `/logs/system?scope=` | `txadmin-test:read` | Server-Log, txAdmin-System- oder Aktions-Log |
| `POST /txadmin/{server}/resources` | `txadmin-test:resources` | `{"action": "RESTART", "resource": "…"}`; auch `START`, `STOP`, `ENSURE`, `REFRESH` |
| `POST /txadmin/{server}/console` | `txadmin-test:console` | `{"command": "…"}`, bis 2000 Zeichen |
| `POST /txadmin/{server}/server` | `txadmin-test:control` | `{"action": "start"\|"stop"\|"restart", "confirmName": "<Servername>"}`; Stoppen und Neustarten brauchen den Namen |

## Grenzen und Protokoll { #limits }

- 60 Aufrufe je Minute und Token, 20 txAdmin-Befehle je Minute, 20 Ordner-Abrufe je Minute.
- Jeder Aufruf wird mit Zeit, Ergebnis und IP-Adresse protokolliert; der Besitzer sieht das Protokoll jedes
  Tokens.

## Anleitung für KI-Werkzeuge { #ai-guide }

Unter **Profil → API-Tokens** kann jedes Teammitglied eine Markdown-Anleitung für KI-Werkzeuge
herunterladen. Sie wird für diese Person erzeugt: Sie nennt die Scopes, die sie wählen darf, die Regeln für
die Arbeit mit einem Token und den API-Stand, für den sie geschrieben ist. Einen Token enthält sie nicht.
