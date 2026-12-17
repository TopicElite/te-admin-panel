# Bridge-Schnittstelle

Was ein Skript oder eine zweite Implementierung braucht, um mit `te_bridge` zu sprechen: die Exports für
andere Resources, wie Anfragen zwischen Panel und Bridge signiert werden und wie die Bridge dem Panel
antwortet. Installation und Einstellungen der Bridge auf einem Spielserver stehen unter
[te_bridge](bridge.de.md).

## Versionen { #versions }

Die `version` im Manifest von te_bridge ist die Version dieser Schnittstelle, nach SemVer: **MAJOR**, wenn ein
Export, eine Hilfe aus `imports/lib.lua`, ein Ereignis, ein Bereich oder ein Feld wegfällt oder seine Bedeutung
ändert (`imports/lib.lua` wird zur Laufzeit aus te_bridge geladen und gehört deshalb zur Schnittstelle); **MINOR**
für einen neuen Export, eine neue Hilfe, einen Bereich, Anbieter oder ein Feld; **PATCH** für eine Fehlerbehebung.
Alles auf dieser Seite gibt es **seit 1.0.0**, sofern die Zeile nicht *seit x.y.z* sagt.

Eine Resource nennt in ihrem eigenen Manifest neben der Abhängigkeit die älteste te_bridge, mit der sie läuft
(FiveM kennt in `dependency` keine Versionsbedingung):

```lua
dependency 'te_bridge'
te_bridge_min '1.1.0'
```

te_bridge prüft diesen Eintrag bei jedem Start einer Resource (auch bei denen, die schon vor ihr liefen) und
schreibt, wenn er neuer ist als sie selbst, **eine** Zeile, z. B. `[te_bridge] te_garage 1.3.0 needs te_bridge >=
1.1.0, this is 1.0.1 — update te_bridge`. Die Resource läuft weiter. Dasselbe steht in `te_bridge integrations` und
in der Health-Antwort (`resources[].bridgeMin`, `resources[].compatible`), aus der das Panel es unter **Erkannt im
Spiel** zeigt. Zwischen zwei Releases trägt das Repository die nächste Version mit `-SNAPSHOT` (`1.2.0-SNAPSHOT`, ein
Entwicklungsstand); ein Release trägt seine eigene Version, auch `0.x`-Releases. Für diese Prüfung zählt eine
Vorabversion von te_bridge wie ihre Release-Nummer: `1.2.0-SNAPSHOT` und `1.2.0-rc.1` erfüllen `te_bridge_min '1.2.0'`
(sie haben dessen Exports schon, und die Resources desselben Stands nennen es), `1.1.5-SNAPSHOT` nicht. Ist eine der
beiden Versionen nicht lesbar, gibt es kein Urteil (`compatible` leer, keine Zeile). Läuft te_bridge in einem älteren Stand als ihr Ordner (Ordner ersetzt,
te_bridge nicht neu gestartet), schreibt `imports/lib.lua` dieselbe Zeile in die Konsole der Resource.

| Export / Hilfe | Seite | Seit | Ergebnis |
|---|---|---|---|
| `version()` | beide | 1.1.0 | die Version der laufenden te_bridge, z. B. `"1.1.0"` |
| `getUpdates()` | Server | 1.1.0 | neuere Releases der laufenden te_-Resources ([Update-Hinweis](bridge.de.md#updates)): `{ { name, running, latest, url, bridgeMin } }`, leer, solange keine bekannt sind |
| `TE.bridgeVersion()`, `TE.bridgeAtLeast(min)` | beide | 1.1.0 | die Version der laufenden te_bridge (`nil`, solange sie nicht läuft); `true`, wenn sie `min` wie oben erfüllt (`1.1.0-SNAPSHOT` erfüllt `1.1.0`; immer, wenn ihre eigene Version nicht lesbar ist) |
| `TE.parseVersion(text)`, `TE.compareVersions(a, b)`, `TE.isDevelopmentVersion(text)`, `TE.bridgeMeets(version, min)` | beide | 1.1.0 | `MAJOR.MINOR.PATCH` (führendes `v`, Vorabversion wie `-rc.1` und Build-Metadaten `+…` erlaubt) → `{ 1, 2, 3, pre }`; `-1`, `0` oder `1` nach Semantic Versioning 2.0 (`1.2.0-SNAPSHOT < 1.2.0-rc.1 < 1.2.0 < 1.2.1-SNAPSHOT`, Build-Metadaten zählen nicht), `nil`, wenn eine nicht lesbar ist; `true` für `-SNAPSHOT` und nicht lesbare Versionen (nicht für `0.x`-Releases); `true`/`false` für eine te_bridge-Version gegen ein `te_bridge_min`, ihre Vorabversion als Release-Nummer gezählt, `nil`, wenn eine nicht lesbar ist |

Der Eintrag ist Pflicht: Die CI beider Repositories und ihre Release-Workflows scheitern bei einer Resource, die
te_bridge nutzt (Abhängigkeit `te_bridge`, Datei aus `@te_bridge/` oder Aufruf über `exports.te_bridge`), aber kein
`te_bridge_min 'X.Y.Z'` hat (`scripts/ci/check-bridge-min.sh`).

Ein Skript, das etwas Neueres als sein `te_bridge_min` nur nutzt, wo es da ist, fragt vorher:

```lua
if TE.bridgeAtLeast("1.1.0") then
    local updates = exports.te_bridge:getUpdates()
end
```

## Exports

Alle Funktionen geben `nil`/`false` zurück, wenn kein Framework läuft oder der Spieler keinen Charakter
geladen hat. Aufgerufen werden sie wie jeder Export: `exports.te_bridge:getCharacterId(source)`.

### Spieler

| Export | Rückgabe |
|---|---|
| `getFramework()` | `"esx"`, `"qbcore"`, `"qbox"` oder `nil` |
| `getCharacter(src)` | `{ id, slot, firstName, lastName, name }` |
| `getCharacterId(src)` / `getCharacterName(src)` | ID / vollständiger Name |
| `getSourceByCharacterId(id)` | Server-ID des geladenen Charakters |
| `getCharacterSources()` | Server-IDs aller Spieler mit geladenem Charakter |
| `getJob(src)` | `{ name, label, grade, gradeLabel }` |
| `setJob(src, name, grade)` | `ok, err` |
| `jobExists(name, grade)` | Boolean |
| `getJobs()` | `{ { name, label, whitelisted?, type?, grades = { { grade, name, label, salary, boss? } } } }`, Ränge sortiert |
| `getJobMembers(name)` | `{ [rang] = anzahl }` aller Charaktere mit dem Job, auch offline (`nil` = unbekannt). Online-Charaktere zählen mit ihrem Live-Job und fallen aus der Datenbank-Zählung (ESX und QBCore speichern den Job verzögert); Qbox zählt `player_groups`, das es sofort schreibt |
| `getJobEmployees(name)` | `{ { id, name, grade } }` aller Charaktere mit dem Job, auch offline (`id` = Charakter-Kennung, höchstens 500; `nil` = unbekannt) |
| `setDuty(src, on)` | setzt den Dienst-Schalter des aktuellen Jobs (ESX Legacy `job.onDuty`, QBCore/Qbox `SetJobDuty`); `true`, wenn gesetzt |
| `saveJob(def, map)` | `true` oder `{ error = grund }`. Für einen Jobcreator (te_jobs): `def = { name, label, whitelisted, type, grades = { { grade, name, label, salary, boss } } }`, Ränge ab 0; `map = { [alter Rang] = neuer Rang }` setzt die Mitglieder im selben Schritt um (Datenbank und online). ESX: Tabellen `jobs`/`job_grades` + `ESX.RefreshJobs()`; QBCore: `AddJob`/`UpdateJob` (bis qb-core neu startet); Qbox: `CreateJobs` (bis qbx_core neu startet) |
| `deleteJob(name)` | `true` oder `{ error = grund }`; vorher prüft der Aufrufer, dass niemand den Job hat |
| `getMoney(src)` | `{ cash, bank, black }` (fehlendes Konto = `nil`) |
| `addMoney(src, account, amount)`, `removeMoney`, `setMoney` | `ok, err`; Konto `cash`, `bank`, `black` (ESX-Namen werden akzeptiert) |

Events (Serverseite): `te_bridge:characterLoaded(src, character)`, `te_bridge:characterUnloaded(src)` und
`te_bridge:jobChanged(src, job)` (`job` wie aus `getJob`), auf jedem Framework gleich.

### Befehle je Sprache

`shared_script '@te_bridge/imports/lib.lua'` lädt die Tabelle `TE` in deine Resource (alle Hilfen in der
englischen Fassung). Befehle registriert jede te_-Resource mit `TE.command(name, def, handler)`: unter dem
englischen `name` (gilt immer) und dem Namen der eingestellten Sprache aus `command.<name>` in
`locales/<lang>.json` (oder `def.key` / `def.localized`) — `/furnish` heißt auf einem deutschen Server auch
`/einrichten`. `def.restricted` lässt nur die Konsole und Spieler mit der ACE `command.<englischer Name>` zu,
eine ACE-Zeile deckt also jede Schreibweise. `def.keymap` legt die Taste auf den englischen Namen (FiveM merkt
sich die Belegung je Befehlsname, sie bleibt so bei einem Sprachwechsel erhalten); `TE.keybind` ist für reine
Tasten-Befehle ohne Übersetzung, `TE.commandName(name)` liefert den getippten Namen. Der Sprachname entsteht
beim Registrieren: nach einem Sprachwechsel die Resource neu starten.

Der Betreiber benennt Befehle in der Config der Resource um (`Commands = { furnish = 'moebel' }`, je Sprache
`{ furnish = { de = 'moebel' } }`, `false` = aus, `_english = false` = ohne englische Namen,
[Befehlsnamen](bridge.de.md#befehlsnamen)); ACE und Tastenbelegung bleiben am englischen Namen. Eine Resource
übergibt `TE.command` deshalb immer den festen englischen Namen, nie einen Config-Wert. Gelesen wird
`Config.Commands`, sonst `Config.commands`; eine Resource mit anderer Einstellungs-Tabelle (te_staff) reicht sie
mit `TE.setCommands(tbl)` vor dem ersten `TE.command` durch. `def.lang` nennt die Sprache für Namen je Sprache
(Standard: die von `TE.setLocale`, sonst `Config.Locale`/`Config.locale`), `def.legacy` den Wert eines älteren
Config-Schlüssels, der den Befehl benannte. `TE.commandName` kennt auch Befehle der anderen Seite.

### Fahrzeuge

| Export | |
|---|---|
| `isPlateTaken(plate, cb)` | `cb(true|false)`; `cb(nil, "failed")` oder `cb(nil, "busy")` darf nicht als frei gelesen werden |
| `getOwnedVehicles(characterId, cb)` | `cb({ { plate, model, type, status = "stored"|"out"|"impound", garage, impoundReason, position } })` |
| `addOwnedVehicle(src, data, cb)` | `data = { plate, props, model, type, garage, nickname }`, wird in der Garage abgestellt; `cb(ok)` |
| `storeVehicle(plate, cb)` | markiert es als eingeparkt und entfernt es aus der Welt; `cb(ok)` |
| `deleteOwnedVehicle(characterId, plate, cb)` | löscht die Zeile und entfernt das Fahrzeug aus der Welt; `cb(ok)` |
| `removeWorldVehicle(plate)` | entfernt gespawnte Fahrzeuge mit diesem Kennzeichen (braucht OneSync) |
| `getGarageNames(cb)` | Garagennamen, die in der Fahrzeugtabelle schon vorkommen, für eine Auswahl ohne Garagen-Skript: `cb({ column, names })`; `column` ist `nil`, wenn die Tabelle keine Garagen-Spalte hat |
| `getVehicleSchema()` | Namen der Fahrzeugtabelle für ein Skript, das sie selbst abfragt: `{ framework, table, owner, plate, props, stored, storedValue = 1, outValue = 0, impoundValue = 2, model?, hash?, garage?, type? }` (ESX `owned_vehicles`/`owner`/`vehicle`/`stored`, QBCore und Qbox `player_vehicles`/`citizenid`/`mods`/`state` plus `vehicle`/`hash` fürs Modell); `nil`, solange kein Framework erkannt ist. Namen quotiert einsetzen, Werte als Parameter. Fertige Schicht dafür: `server_script '@te_bridge/imports/vehicledb.lua'` mit `VehicleDb.sql()` und den Platzhaltern `{vehicles}`, `{props}`, `{stored}` (Beschreibung in der englischen Fassung). Für eigene Tabellen: `server_script '@te_bridge/imports/schema.lua'` (`TESchema`: jeder Schritt einzeln mit Fehlermeldung, vorhandene Spalte mit anderem Typ nur Warnung, nie umgetypt; Beschreibung in der englischen Fassung) |
| `getVehicleOwnerValues(src)` | Besitzer-Spalten eines neuen Fahrzeugs für den geladenen Charakter (ESX `{ owner }`, QBCore/Qbox `{ citizenid, license }`), `nil` ohne Charakter |

### Inventar

Der Integrations-Bereich `inventory`: zuerst qs-inventory (beantwortet auch die Export-Namen von ox_inventory
und qb-inventory), dann ox_inventory, dann qb-inventory, dann die Item-Funktionen des Frameworks.

| Export | |
|---|---|
| `getInventorySystem()` | `"qs-inventory"`, `"ox_inventory"`, `"qb-inventory"`, der Name des Frameworks oder `nil` |
| `addItem(src, item, amount, metadata)` | `ok, err` |
| `removeItem(src, item, amount, metadata, slot)` | Boolean |
| `getItemCount(src, item)` | Zahl |
| `canCarryItem(src, item, amount, metadata)` | Boolean |
| `getItemLabel(item)` | Label oder `nil` (ox_inventory, qs-inventory) |
| `clearInventory(src)` | Boolean |
| `getItems()` | `{ [name] = { label, weight, stack, image } }`, der Item-Katalog, oder `nil`; `image` ist eine Adresse, die die NUI laden kann (`nui://ox_inventory/web/images/…`, `nui://qb-inventory/html/images/…`, `nui://qs-inventory/web/dist/images/…`), oder `nil` |
| `getInventory(src)` | `{ { slot, name, label, count, weight, metadata } }`, was der Spieler trägt, oder `nil` (ESX ohne ox_inventory: ohne `slot`) |
| `getInventoryFeatures()` | `{ stashes, hooks }`: was das Inventar über Items hinaus kann |
| `registerStash({ name, label, slots, maxWeight, personal, groups })` | Boolean; `personal` = ein Fach je Charakter, `groups = { [job] = Mindestrang }` sperrt es auf Jobs (`nil` = alle). `false` ohne Lager |
| `clearStash(name)` | Boolean; leert jedes Fach des Lagers |
| `openStash(name)` (Client) | Boolean; öffnet ein registriertes Lager für den eigenen Spieler. ox_inventory prüft den Job selbst, bei qb-inventory und qs-inventory prüft ihn die Bridge auf dem Server |
| `registerInventoryHook(event, fn)` | Hook-ID oder `nil` ohne Hooks (ox_inventory: `createItem`, `swapItems`, `openInventory` …); fällt weg, wenn deine Resource stoppt |
| `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)` | Fächer eines Spielers oder Lagers, Metadaten eines Fachs schreiben, die Item-Definition des Inventars; nur mit Hooks |

Eine Funktion, die das genutzte Inventar nicht hat, liefert den Standard (`false`, `0`, `nil`). Ein
anderes Inventar-Skript (qs-inventory, core_inventory …) kommt als Anbieter des Bereichs dazu, siehe
[Integrationen](#integrationen).

### Panel

Meldungen und Anfragen an das Panel, genutzt von te_staff: `notifyPlayerJoin`, `notifyPlayerDrop`,
`notifyCharLogin`, `notifyCharLogout`, `checkPlayerConnect`, `fetchMaintenance`, `logAction`,
`reportCreate`, … (vollständige Liste in `te_bridge/server/panel/`, eine Datei je Bereich). Meldungen ohne Antwort laufen
über eine dauerhafte Warteschlange und werden der Reihe nach zugestellt, sobald das Panel wieder
erreichbar ist. Ein `204` vom Panel heißt, dass das Modul hinter der Route abgeschaltet ist; der Aufrufer
bekommt eine neutrale Antwort.

### Web-Dienste

Nur te_bridge schickt HTTP-Anfragen. Eine Resource, die einen Web-Dienst braucht, fragt über
`externalRequest(ziel, { method, path, body, contentType }, cb)`; `cb(status, body, err)` bekommt die Antwort,
`status` 0 mit `err`, wenn die Bridge die Anfrage abgelehnt hat oder keine Antwort kam. Erreichbar sind nur die
Ziele der Einstellung `external`: Die Resource nennt eines und einen Pfad unter dessen `url` (ohne `/` am Anfang,
ohne `..`), mit einer der `methods` (Standard `GET`; ein Body nur ohne GET, höchstens 64 KB).

```lua
exports.te_bridge:externalRequest("tebex", { path = "payments/" .. code }, function(status, body, err)
    -- Status 200: body ist die Antwort von Tebex
end)
```

Ein Header-Wert `convar:<name>` wird aus dieser Server-ConVar gelesen (`convar:a|b`: die erste gesetzte), der
Schlüssel eines Dienstes steht also in der `server.cfg` (`set`, nie `setr`) und erreicht die aufrufende Resource
nie. Eingebaut: `tebex` (te_coinshop, `sv_tebexSecret`), `youtube` (te_phone, Songtitel), `fivemanage` (te_phone,
`te_phone_media_key` oder `FIVEMANAGE_MEDIA_API_KEY`). In `config/config.lua` lassen sich diese Ziele ändern,
aber keine neuen anlegen.

## Zuhören statt abfragen

Jeder Export-Aufruf geht über die Resource-Grenze, Argumente und Ergebnisse werden dabei serialisiert. In
einer Schleife, die je Frame oder alle paar hundert Millisekunden läuft, summiert sich das zu sichtbaren
Rucklern. Darum gilt für te_bridge und die te_-Resources eine Regel:

- Zustand (Charakter, Job, Hunger/Durst, Geld, Dienst, Fahrzeug, Inventar …) kommt über Events — die des
  Frameworks, State-Bags oder te_bridges eigene (`te_bridge:playerLoaded`, `te_bridge:jobChanged`,
  `te_bridge:needsChanged` …) — in einen Zwischenspeicher. Getter lesen nur diesen.
- Abfragen auf Zeit nur als seltener Abgleich gegen ein verpasstes Event (Sekunden bis Minuten, nie je
  Frame), mit einem Kommentar, welches Event er absichert.
- Eine `Wait(0)`-Schleife läuft nur, solange wirklich je Frame gezeichnet oder geprüft werden muss (Marker
  oder Hinweis in Reichweite), und ruft darin keinen Export direkt auf; den Wert aus einem Event oder von
  außerhalb der Schleife nehmen.
- Das Core-Objekt eines Frameworks (`GetCoreObject`, `getSharedObject`) wird bei jedem Aufruf ganz
  serialisiert. In te_bridge holt es nur `shared/framework_object.lua`, einmal; deine Resource fragt te_bridge.


Wohin welcher Zustand gehört:

| Zustand | Weg |
|---|---|
| Zustand des Frameworks (Job, Geld, Hunger/Durst …) | Framework-Events in einen Zwischenspeicher in te_bridge, gelesen über dessen Exports und Events |
| eigener Zustand je Spieler (Dienst, Rechte, Sperren …) | State-Bags (`Player(src).state` auf dem Server, `LocalPlayer.state` und `AddStateBagChangeHandler` auf dem Client): repliziert, nach dem Neuverbinden sofort richtig, ohne Export lesbar |
| server-weite Einstellungen und Schalter | `GlobalState` |
| Orte (Lager, NPCs, Blips, Marker, Target-Punkte) | ein Raster oder Zonen wie `lib.points`: nur die Zelle des Spielers prüfen, `Wait(0)` nur in Reichweite, sonst ein Warten, das mit dem Abstand wächst |
| häufige schnelle Änderungen (Geld, Status) | bündeln (etwa 250 ms), an die NUI nur Änderungen |
| Werte ohne Event | ein Zwischenspeicher mit Höchstalter |

Auf dem Server: keine Datenbankabfrage im Takt, Schreibzugriffe gebündelt. Ein Abgleich gegen verpasste
Events läuft selten (Minuten) und nach dem Neuverbinden, einem Charakterwechsel oder einem Resource-Neustart.

`src/test/js/framework-object.test.js` prüft die letzten beiden Punkte der Liste oben für jede `te_*`-Resource.

## Integrationen

te_bridge gibt jede Aufgabe, die auf dem Server ein anderes Skript erledigt — Framework, Inventar,
Meldungen, Tanken, Schlüssel, Wiederbeleben … — an einen **Bereich**. te_staff und deine eigenen
Skripte rufen nur den Export des Bereichs, nie das Skript dahinter. Welches Skript ein Bereich nutzt,
ist eine Einstellung in `integrations` der `config.lua` ([Einstellungen](bridge.de.md#einstellungen)):

| Wert | Bedeutung |
|---|---|
| `auto` (Standard) | das erste bekannte Skript des Bereichs, das läuft (Reihenfolge unten), sonst der Rückfall des Bereichs; einige Anbieter greifen nur, wenn du sie nennst (siehe `banking`) |
| ein bekannter Name | genau dieses Skript; läuft es nicht, der Rückfall und eine Konsolenmeldung |
| `none` | kein Skript: nur der Rückfall des Bereichs, wo es einen gibt |
| `export:<resource>:<funktion>` | diesen Export mit den Argumenten des Bereichs aufrufen |
| `event:<name>` | dieses lokale Event mit den Argumenten des Bereichs auslösen (auf der Seite des Bereichs) |

`export:`/`event:` stehen für die eine Funktion eines Bereichs; `framework`, `inventory`, `voice`,
`multijob` und `hud` brauchen mehrere Funktionen und nehmen stattdessen einen [Anbieter](#eigener-anbieter). Scheitert das gewählte
Skript, läuft der Rückfall (wo es einen gibt), und die Konsole meldet das einmal. Ein Skript, das nach
te_bridge startet, zählt, sobald es läuft.

### Bereiche

| Bereich | Seite, Export | Argumente für deinen Export oder dein Event | Bekannte Skripte (Reihenfolge für `auto`) | Rückfall |
|---|---|---|---|---|
| `framework` | Server, die Spieler- und Job-Exports oben | — (nur Anbieter) | `qbox`, `qbcore`, `esx` | keiner |
| `inventory` | Server, die Inventar-Exports oben | — (nur Anbieter) | `ox_inventory` (Items, Lager, Hooks), `qb-inventory` (Items, Lager), `qs-inventory` (Items, Lager; seine Hooks `buyItem`/`swapItems` können nichts abbrechen, darum keine Hooks) | `framework` (Item-Funktionen von ESX/QBCore; keine Lager, keine Hooks) |
| `garage` | Server, `removeWorldVehicle(plate)` und Einparken aus dem Panel; `listGarages()` liefert die Garagen, in die ein Fahrzeug eines Spielers darf, `{ { name, label, type } }` (`type` = `car`, `boat` oder `air`), leer ohne ein Skript, das sie auflistet | `plate` (groß, ohne Leerzeichen am Rand), liefert `true`, wenn ein Fahrzeug entfernt wurde | `te_garage` (räumt auch die eigene Nachverfolgung; listet seine öffentlichen Garagen) | `world` (alle Fahrzeuge mit dem Kennzeichen, braucht OneSync; keine Liste) |
| `revive` | Server, `revivePlayer(playerId, { reason, bySrc })`; `getDownState(playerId)` liefert `nil`, solange der Spieler steht, sonst `downed`, `unconscious`, `cardiac_arrest` oder `dead`; `medicalHoldsVoice(playerId)` ist `true`, solange das Medizin-Skript den Spieler stumm hält | `playerId, options` | `esx_ambulancejob`, `qb-ambulancejob` | `native` (belebt an Ort und Stelle wieder; Zustand am Boden aus den Lebenspunkten des Peds, `dead` bei 0) |
| `log` | Server, `log(event, level, actor, data, options)`; `warn` und `error` stehen immer zusätzlich in der Server-Konsole (`[<resource>] error: <data.message>`, ohne Nachricht Ereignis und Schlüssel), mit oder ohne Log-Skript; `debug` und `info` gehen nur an das Log-Skript. `options.category` wählt den Discord-Webhook (der allgemeine Webhook nimmt Einträge ohne Team-Aktion erst ab der Einstellung `discordLog.minLevel`, Standard `warn`); `options.team = { category, target, actor, targetInfo }` kennzeichnet eine Team-Aktion, die zusätzlich im Panel gespeichert wird ([Discord-Log und Team-Aktionen](bridge.de.md#discord-log-und-team-aktionen)) | dieselben | `discord` (eingebaut, nur wenn gesetzt; Webhooks auch neben einem anderen Skript, außer `discordLog.alongside = false`) | keiner (`warn`/`error` landen trotzdem in der Konsole) |
| `logout` | Server, `logoutPlayer(playerId)`, zurück zur Charakterwahl; `false` ohne Skript | `playerId` | `ZSX_Multicharacter` | keiner |
| `immigration` | Server, siehe [Einreise](#einreise); ein Anbieter nur für das, was die Bridge erfragen muss | `officerId, targetId, note` (Einreisen), liefert `true` oder `false, Code` | — | `events` (die drei Exports, ohne Einreisen) |
| `multijob` | Server, `getMultijobs(identifier)`, `addMultijob(identifier, job, grade)`, `removeMultijob(identifier, job)`, `setMultijobGrade(identifier, job, grade)` geben die Antwort des Skripts zurück (`false` = abgelehnt) oder `nil` und einen Grund, wenn kein Skript läuft oder es scheitert; `getMultijobLimit()` ist `nil`, wenn unbekannt. te_staff gibt die Job-Änderungen des Panels hierüber weiter | — (nur Anbieter) | `qbx_core` (Qbox: `AddPlayerToJob`/`RemovePlayerFromJob`, ein schon gehaltener Job wird abgelehnt, Limit = Convar `qbx:max_jobs_per_player`) | keiner |
| `society` | Server, Firmenkonten der Jobs: `addSocietyMoney(job, betrag)`, `removeSocietyMoney(job, betrag)` (`false`, wenn das Konto nicht reicht), `getSocietyMoney(job)` (`nil` = unbekannt) | `job, betrag` (Einzahlen) | `Renewed-Banking`, `qb-management`, `esx_addonaccount` (`society_<job>`) | keiner (nichts gebucht, `false`) |
| `banking` | Server, das Bankkonto eines Charakters und der Geldfluss. Konto: `getBankingFeatures()` → `{ provider, accounts, accountNumber, transfer, transactions, pin, invoices = { provider, create, list, pay } }` (was die gewählten Skripte können; Apps zeigen nur diese Teile), `getBankAccounts(src)` → `{ { id, number, type = personal, label, balance } }` (das Bankgeld des Frameworks), `getBankAccountNumber(src)`, `findBankAccount(nummer)` → Server-ID des Besitzers (online), `bankTransfer(src, ziel, betrag, grund)` → `true` oder `false, warum` (`ziel` = Server-ID oder Kontonummer; der Empfänger muss online sein; `warum` = `amount`, `self`, `offline`, `funds`, `failed`, `no_character`, `no_framework`), `getBankTransactions(src, limit)` → `{ { id, direction = in\|out, amount, reason, counterpart, time } }` (Epoch-Sekunden, `nil` = das Skript führt keinen Verlauf), `checkBankPin(src, pin)` → `ok`, `wrong`, `default`, `locked` oder `nil` (keine PIN), `setBankPin(src, pin)`. Geldfluss: das lokale Server-Event `te_bridge:transaction(entry)`, `entry = { source, character, job, account = cash\|bank\|black, direction = in\|out, amount, reason, resource, staff, at }`; ein Bank-Skript meldet mit `reportTransaction({ source, account, direction, amount, reason, resource, staff })`. Genau eine Quelle zählt: die Geldereignisse des Frameworks für die Bank-Skripte und für `qb-core`/`esx`, nur `reportTransaction` für `events` | — (nur Anbieter, siehe unten) | `Renewed-Banking` (Kontonummer = Citizen-ID, Verlauf, schreibt Überweisungen in seinen Verlauf), `qb-banking` (Kontonummer = Citizen-ID, schreibt Überweisungen in seine Kontoauszüge; kein Export liest sie), `esx_banking` (schreibt Überweisungen in seinen Verlauf), `okokBanking` (nur Verlauf), `qb-core` (QBCore/Qbox, `QBCore:Server:OnMoneyChange`), `esx` (ESX Legacy, `esx:addAccountMoney`/`esx:removeAccountMoney`) — keiner bietet eine PIN als Export. `auto` findet nur `qb-core` (wenn die Resource `qb-core` läuft; Qbox stellt diesen Namen bereit); `esx`, `qb-core` mit `qbx_core` allein und die Bank-Skripte zählen jede Geldänderung des Frameworks und greifen nur, wenn die Einstellung sie nennt | `bridge` (Bankgeld des Frameworks; nur Geldänderungen über te_bridges eigene `addMoney`/`removeMoney`/`setMoney` zählen) |
| `billing` | Server, Rechnungen: `createInvoice({ target, sender, society, label, amount })` → Rechnungsnummer oder `false` (`target`/`sender` = Server-IDs, `sender` leer = der Server, `society` = Job, dessen Firmenkonto das Geld bekommt), `getInvoices(src)` → `{ { id, label, amount, sender, society, status, created } }` oder `nil`, `payInvoice(src, id)`; `getBankingFeatures().invoices` sagt, was davon geht | die bereinigte Tabelle (Senden) | `esx_billing` (nur Senden: Auflisten und Bezahlen sind dort Rückrufe des eigenen Clients; eine Rechnung ohne Absender und Firma wird abgelehnt, weil niemand sie bezahlen könnte) | keiner (nichts gesendet) |
| `weather` | Server, `getWeather(x, y)` (oder ein Vektor) → `{ weather, temperature, name, forecast, places, wind, heat, minute }` am Ort des Spielers; `weather` ist ein GTA-Wettertyp in Großbuchstaben, der Rest `nil` bzw. leer, wenn das Skript ihn nicht kennt; `nil` ohne Wetter-Skript. Die Wetter-App von te_phone nutzt ihn | `x, y`, gibt diese Tabelle zurück (nur `weather` nötig) | `te_weather`, `qb-weathersync` (`getWeatherState`; cd_easytime, vSync und Renewed-Weathersync dokumentieren keinen lesenden Export: `export:`) | keiner |
| `whitelist` | Server, `whitelistChanged(discordId, whitelisted, reason, updatedBy)`: das Panel hat seine Sicherheits-Whitelist geändert, für Skripte mit eigener Kopie | dieselben (`whitelisted` als Boolean) | — | keiner (niemand wird benachrichtigt) |
| `persistence` | Server und Client, `deleteVehicle(vehicle)` (meldet dem Skript, dann löschen), `releaseVehicle(vehicle)` (nur melden) | `vehicle` | `AdvancedParking` | keiner |
| `notify` | Client, siehe [Meldungen an den Spieler](#meldungen-an-den-spieler) | die Meldungstabelle | `ox_lib`, `esx`, `qbcore` | keiner |
| `announce` | Client, `announce(data)`; Server `announce(ziel, data)`, `-1` = alle. Eine große Ansage eines HUD-Skripts | `{ title, text, duration }` (Millisekunden, Standard 20000) | — | `notify` (als Meldung) |
| `voice` | Server `setVoiceMuted(src, muted)`, `isVoiceMuted(src)` (`nil` = unbekannt); Client `setVoiceListenTarget(serverId)` (von der Position dieses Spielers hören, `false` = wieder die eigene), `getVoiceListenTarget()`. Nutzt te_staff beim Zuschauen (Spectate) | — (nur Anbieter) | `yaca-voice` | keiner (nichts passiert) |
| `fuel` | Client, `setFuel(vehicle, level)` | `vehicle, level` (0–100) | `ox_fuel`, `LegacyFuel`, `cdn-fuel`, `ps-fuel`, `lc_fuel`, `okokGasStation`, `Renewed-Fuel` | `native` (`SetVehicleFuelLevel`) |
| `repair` | Client, `repairVehicle(vehicle)`, behält den Tankstand | `vehicle` | — | `native` (`SetVehicleFixed` und die Zustandswerte) |
| `keys` | Client, `giveKeys(vehicle)` für den eigenen Spieler; Server, `secureVehicle(netId, owner?)` stellt ein Fahrzeug unter den Schlüsselschutz (owner = Charakter-Kennung oder `job:<name>`, ohne = niemand hat einen Schlüssel), `removeKeys(netId, characterId)` nimmt einen Schlüssel weg; beide `false`, wenn das Schlüssel-Skript es nicht kann | `vehicle, plate, model` | `te_garage` (auch die Server-Funktionen), `qb-vehiclekeys`, `wasabi_carlock`, `qs-vehiclekeys`, `MrNewbVehicleKeys`, `Renewed-Vehiclekeys`, `cd_garage` | keiner |
| `clothing` | Client, `openClothing()` öffnet das volle Menü des Skripts (bei `esx_skin` und `qb-clothing` den ganzen Charakter-Editor); `openOutfitMenu()` nur Kleidung, für Umkleiden (`esx_skin`: eingeschränktes speicherndes Menü mit den Kleidungsteilen, `qb-clothing`: gespeicherte Outfits, `crm-appearance`: sein Laden-Menü; ein `export:`/`event:`-Anbieter öffnet sein normales Menü); beide `false` ohne Skript | keine | `crm-appearance`, `qb-clothing`, `esx_skin` | keiner |
| `needs` | Client, `fillNeeds()` füllt Hunger und Durst; `getNeed(name)` (0–100, `nil` = unbekannt, aus einem Zwischenspeicher) und `setNeed(name, prozent)` für `hunger` und `thirst`; lokales Client-Event `te_bridge:needsChanged(changes)`, eine Tabelle je Meldung des Frameworks mit allen Needs, die sich um mindestens 0,5 Punkte geändert haben (0 und 100 immer), z. B. `{ hunger = 87.5 }` — darauf hören statt `getNeed` in einer Schleife zu rufen (te_staff hält beide im Dienst fest, te_hud zeigt sie). Wer darauf mit `setNeed` antwortet, braucht Abstand und Drossel: das Framework meldet das Setzen als Änderung zurück | keine (`export:`/`event:` ersetzen nur das Füllen) | `esx_status`, `qb-smallresources` | keiner |
| `invincible` | Client, `setInvincible(enabled)`, für Medizin-Skripte mit eigenen Verletzungen | `enabled` | — | keiner |
| `target` | Client, `addTargetPoint(key, coords, options)`, `removeTargetPoint(key)`, `removeTargetPoints(prefix)`. `options = { { name, icon, label, distance, canInteract, onSelect } }`. Die Bridge stellt ein unsichtbares Objekt an den Punkt und gibt es dem Target-Skript; Schlüssel gehören deiner Resource, ihre Punkte fallen weg, wenn sie stoppt | — (nur Anbieter: `addEntity(entity, options)`, `removeEntity(entity)`) | `ox_target`, `qb-target` | `prompt` (Hinweistext mit E innerhalb von `distance`) |
| `menu` | Client, `showMenu({ id, title, options = { { title, description, icon, disabled, onSelect } } })`, `false` ohne Skript | das bereinigte Menü | `ox_lib`, `qb-menu` | keiner |
| `hud` | Client, kleine Daueranzeigen: `registerHudModule(id, { label, kind = "chip" \| "text", icon, text, color })`, `setHudModule(id, values)` (`false` = das HUD kennt die Kennung nicht, neu anmelden), `removeHudModule(id)`. Anzeigen gehören der eigenen Resource und verschwinden, wenn sie stoppt | — (nur Anbieter) | — | `text` (Textzeilen am unteren Bildschirmrand; Ausblenden schaltet Zeilen und Minimap ab, die Minimap kommt nur zurück, wenn te_bridge sie ausgeblendet hat — ein HUD-Skript, das sie selbst ausblendet, behält die Kontrolle) |

```lua
integrations = {
    fuel = "LegacyFuel",
    repair = "export:my_mechanic:RepairVehicle",
    keys = "event:my_keys:give",
}
```

`getIntegration(bereich)` (Server und Client) nennt den Anbieter, den ein Bereich gerade nutzt.

### Was genutzt wird

Der Konsolenbefehl `te_bridge integrations` (Server-Konsole) druckt je Bereich eine Zeile: die
Einstellung, was antwortet (Anbieter, Resource und Version) und ob der Rückfall antwortet und warum.
Dieselbe Liste geht mit jedem Verbindungstest an das Panel und steht unter **Einstellungen → Server →
Im Spiel erkannt**. Beim Start nennt die Konsole jede Einstellung, die nicht greift (ein festes Skript,
das nicht läuft, ein unbekannter Wert, ein Anbieter für einen unbekannten Bereich).
Die Liste nennt auch die Kann-Funktionen des Anbieters (`functions`); daraus erkennt das Panel zum Beispiel,
ob das Inventar Lager hat.

### Laufende Resources

Die Bridge meldet außerdem, welche Resources laufen, mit der `version` aus ihrem Manifest
(`te_bridge/server/status/running.lua`): einmal beim Start gelesen, danach über `onResourceStart` und
`onResourceStop` nachgeführt. Die Liste steht in der Health-Antwort (`resources: [{ name, version, bridgeMin, compatible }]`, die letzten beiden
nur bei einer Resource mit dem Manifest-Eintrag `te_bridge_min`, [Versionen](#versions)) und
geht nach einer Änderung über die Ereignis-Warteschlange an das Panel (`POST /api/fivem/server/resources`,
gebündelt 15 Sekunden nach dem letzten Start oder Stopp, außerdem einmal nach dem Start der Bridge). Nach
dieser Liste wählt das Panel die Profile der [Schema-Zuordnung](game-database.de.md#welche-profile-gelten).

### Meldungen an den Spieler

`notify` zeigt einem Spieler eine kurze Meldung, auf dem Server als `notify(src, data)`, auf dem Client
als `notify(data)`. `data = { title, text, kind, duration }`; `kind` ist `success`, `error`, `warning`
oder `info`, `duration` in Millisekunden. Der Server schickt die Meldung an den Client des Spielers,
der sie mit dem Anbieter des Bereichs `notify` zeigt. te_staff schickt alle seine Meldungen so.

| Wert | Angezeigt von |
|---|---|
| `auto` (Standard) | ox_lib, wenn es läuft, sonst die Meldung des Frameworks |
| `ox_lib` | `ox_lib:notify`, an der Stelle der Einstellung `notifyPosition` (Standard `center-right`, weg von der Ecke oben rechts, in der Framework-HUDs Logo, Geld und Job zeigen; `top-right`, `top`, `top-left`, `center-left`, `bottom-right`, `bottom`, `bottom-left`; `""` = Standard von ox_lib) |
| `esx` | `esx:showNotification` |
| `qbcore` | `QBCore:Notify` (auch Qbox) |
| `none` | nichts |
| `event:<name>` | dein eigenes Client-Event, z. B. `event:my_hud:notify`; es bekommt die Tabelle `{ title, text, kind, duration, id, sound }` |

### Einreise

Die Einreise (ein neuer Charakter wartet, bis ein Beamter ihn hereinlässt) geht mit jedem Einreise-Skript.
Das Skript meldet te_bridge, was passiert, über drei Exports; je eine Zeile dort, wo es das Warten beginnt,
einen Spieler einreisen lässt und den Dienst eines Beamten schaltet:

| Export | Argumente | Rückgabe | Wann |
|---|---|---|---|
| `immigrationStarted(playerId)` | Server-ID des wartenden Spielers | `true`, `false`, wenn der Spieler nicht online ist | der Spieler wartet jetzt auf die Einreise (kommt auf die Warteliste des Panels) |
| `immigrationCompleted(playerId, options)` | Server-ID des eingereisten Spielers; `options = { officer = officerId, note = "…" }`, statt `officer` geht auch `officerDiscordId` | `true`, wenn gemeldet; `false`, wenn der Spieler nicht online ist oder keine Discord-ID des Beamten bekannt ist | ein Beamter hat den Spieler eingereist — auch, wenn das Panel es ausgelöst hat |
| `immigrationOfficerDuty(playerId, onDuty)` | Server-ID des Beamten, `true` (im Dienst) oder `false` (raus) | `true`, `false`, wenn der Spieler nicht online ist | ein Beamter geht in den Einreise-Dienst oder aus ihm heraus |

Alle drei sind Server-Exports; ruf sie auf der Serverseite deines Skripts auf. Ein Verbindungsabbruch braucht keinen Aufruf.

Charakter, Lizenz und Discord-ID des Beamten ermittelt te_bridge selbst und meldet sie über die
Warteschlange ans Panel. Der Dienst geht als vollständige Liste der Beamten im Dienst raus, bei jeder
Änderung und alle paar Minuten zur Sicherheit; wer die Verbindung trennt, fällt aus beiden Listen. Ohne diese
Exports liest das Panel aus der Spiel-Datenbank, wer wartet ([Schema-Zuordnung](game-database.md#einreise)), ohne
Live-Wartezeiten und ohne Dienstzeiten.

Der Knopf **Einreisen** im Panel braucht einen [Anbieter](#eigener-anbieter), der beim Skript nachfragt,
denn nur das Skript weiß, wie man jemanden einreisen lässt. Sein `admit(officerId, targetId, note)` liefert
`true`, oder `false` und einen Fehlercode: `officer_offline`, `target_offline`, `not_loaded`,
`already_admitted`, `busy`, `failed` (jeder andere Text erscheint, wie er ist). Das Skript meldet die Einreise
wie immer mit `immigrationCompleted`; kommt sie wenige Sekunden nach dem Knopf, zählt sie als Einreise aus dem
Panel. Zwei Kann-Funktionen machen die Listen genau: `waitingPlayers()` (die eigene Warteliste des Skripts,
Einträge `{ id, identifier, characterName, discord, sessionSeconds }`) und `isOnDuty(playerId)` (heilt einen
verpassten Dienstwechsel).

```lua
-- te_bridge/custom/my_immigration.lua
Integrations.provide("immigration", {
    id = "my_immigration",
    resources = { "my_immigration" },
    priority = 1,
    admit = function(officerId, targetId, note)
        local ok, reason = exports.my_immigration:Approve(officerId, targetId, note)
        if ok then return true end
        return false, reason == "offline" and "target_offline" or reason
    end,
    isOnDuty = function(playerId) return exports.my_immigration:IsOfficer(playerId) end,
})
```

```lua
-- in my_immigration, Serverseite
exports.te_bridge:immigrationStarted(playerId)
exports.te_bridge:immigrationCompleted(playerId, { officer = officerId, note = note })
exports.te_bridge:immigrationOfficerDuty(officerId, true)
```

Ohne Anbieter erledigt `immigration = "export:my_immigration:Approve"` in `config.lua` dasselbe für den Knopf,
solange der Export `(officerId, targetId, note)` nimmt und bei Erfolg `true` liefert.

### Eigener Anbieter

Ein Anbieter ist eine Lua-Datei in `te_bridge/custom/` (lädt auf Server und Client, nach den
eingebauten Bereichen). Er meldet sich mit `Integrations.provide` an und muss die Pflichtfunktionen
seines Bereichs haben; sonst nennt die Konsole die fehlende, und der Anbieter wird nicht genutzt.

```lua
-- te_bridge/custom/my_garage.lua
Integrations.provide("garage", {
    id = "my_garage",                  -- der Wert für config.lua
    resources = { "my_garage" },       -- läuft, wenn eine davon gestartet ist
    priority = 1,                      -- vor den eingebauten bei auto (Standard 100)
    -- autoResources = {},             -- optional: was auto sucht (Standard: resources; {} = nur per Name)
    removeWorldVehicle = function(plate)
        return exports.my_garage:Despawn(plate)
    end,
})
```

| Bereich | Pflichtfunktionen | Freiwillig |
|---|---|---|
| `framework` | `getCharacter`, `getSourceByCharacterId`, `getLoadedSources`, `getJob`, `setJob`, `jobExists`, `getJobs`, `accounts`, `getMoney`, `addMoney`, `removeMoney`, `setMoney`, `vehicles`, `vehicleOwnerValues` (siehe die Adapter in `server/framework/`) | `inventory`, `registerItems`, `registeredItems`, `jobMembers`, `saveJob`, `deleteJob` |
| `inventory` | `addItem`, `removeItem`, `getItemCount` | `canCarryItem`, `getItemLabel`, `clearInventory`, `getItems`, `getInventory`; Lager `registerStash(stash)`, `openStash(name)` (Client), `clearStash(name)`, `openStashFor(src, stash, owner)` (Inventare, die auf dem Server öffnen); Hooks `registerHook(event, fn)`, `removeHook(id)`, `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)` |
| `notify` | `show(data)` | |
| `fuel` | `set(vehicle, level)` | |
| `repair` | `repair(vehicle)` | |
| `keys` | `give(vehicle, plate, model)` (Client) | `secure(netId, owner)`, `removeKeys(netId, characterId)` (Server) |
| `persistence` | `release(vehicle)` | |
| `garage` | `removeWorldVehicle(plate)` | `listGarages()` |
| `revive` | `revive(playerId, options)` | `downState(playerId)`, `holdsVoice(playerId)` |
| `announce` | `show(data)` | |
| `voice` | `setMuted(src, muted)`, `isMuted(src)` | `setListenTarget(serverId)`, `getListenTarget()` |
| `log` | `write(event, level, actor, data, options)`; `options` trägt zusätzlich `team`, `category` und `people` (Akteur und Ziel mit Name, Server-ID, Discord-ID, Charakter) | |
| `logout` | `logout(playerId)` | |
| `immigration` | | `admit(officerId, targetId, note)`, `waitingPlayers()`, `isOnDuty(playerId)` |
| `clothing` | `open()` | `outfit()` (nur Kleidung) |
| `needs` | `fill()` | `get(name)`, `set(name, prozent)` |
| `invincible` | `set(enabled)` | |
| `target` | `addEntity(entity, options)`, `removeEntity(entity)` | |
| `menu` | `show(menu)` | |
| `hud` | `register(id, def)`, `set(id, values)` (`false` bei unbekannter Kennung), `remove(id)` | |
| `multijob` | `getJobs(identifier)`, `addJob(identifier, job, grade)`, `removeJob(identifier, job)`, `setGrade(identifier, job, grade)` | `maxJobs()` |
| `weather` | `current(x, y)` | |
| `society` | `add(job, amount)` | `remove(job, amount)`, `get(job)` |
| `banking` | | `accounts(src)`, `accountNumber(src)`, `findAccount(nummer)` → Server-ID, `transfer(src, ziel, betrag, grund)` (eine eigene ganze Überweisung, sonst bewegt te_bridge das Geld), `record(from, to, betrag, grund)` (Verlauf einer Überweisung durch te_bridge), `transactions(src, limit)`, `checkPin(src, pin)`, `setPin(src, pin)`; Feld `observes` = welche Geldereignisse zählen (`qb-core`, `esx`, `events`, `bridge`; Standard die id) |
| `billing` | `create(invoice)` | `list(src)`, `pay(src, id)` |
| `whitelist` | `changed(discordId, whitelisted, reason, updatedBy)` | |

Ein Anbieter mit der `id` eines eingebauten ersetzt diesen. Client-Bereiche laufen auf dem Client; der
Server lädt die Datei trotzdem und kennt den Anbieter so für den Konsolenbefehl und das Panel.

## Signierte Anfragen

Beide Richtungen signieren jede Anfrage mit dem Bridge-Schlüssel (HMAC-SHA256); der Schlüssel selbst
wird nie übertragen.

| Header | Wert |
|---|---|
| `X-TE-Timestamp` | Unix-Zeit in Sekunden |
| `X-TE-Nonce` | 8–64 Zeichen `[A-Za-z0-9-]`, für jede Anfrage neu |
| `X-TE-Signature` | Hex in Kleinbuchstaben `HMAC-SHA256(key, text)` |

```
text = "TE1" \n METHOD \n path-with-query \n timestamp \n nonce \n hex(SHA-256(body))
```

`path-with-query` ist der rohe Pfad nach der Basisadresse, genau so, wie er gesendet wird:
`/api/fivem/player/join` nach `te_bridge_url`, `/v1/player/kick?source=1` nach der Bridge-Adresse
(FiveM reicht ihn ohne `/te_bridge` an die Resource weiter). Eine Anfrage, deren Zeitstempel mehr als
120 Sekunden abweicht oder deren Nonce schon einmal vorkam, wird mit `401` abgelehnt — halte die Uhren
von Panel und Spielserver synchron (NTP).

Eine Ablehnung beantwortet das Panel mit `{"error": "…", "code": "…"}`: `UNAUTHORIZED` und `CLOCK_SKEW`
(`401`, Signatur oder Uhr), `REPLAY` (`401`), `FORBIDDEN` (`403`, die Absender-Adresse ist weder der Host der
Bridge noch ein erlaubter Absender, [te_bridge](bridge.de.md#panel-in-docker-hinter-nat-oder-proxy)),
`NOT_MAIN_SERVER` (`403`, gültige Anfrage eines Servers, der nicht Hauptserver ist), `TOO_MANY_REQUESTS`
(`429`). Die Ereignis-Warteschlange von te_bridge behält eine Meldung bei `401` und `FORBIDDEN`
(Einrichtungsfragen) und verwirft sie bei `NOT_MAIN_SERVER`.

te_bridge selbst beantwortet eine Anfrage von einer Adresse außerhalb von `te_bridge_allowed_ips` mit `403`
und `{"error": "Forbidden", "address": "<gesehene Adresse, ohne Port>"}`, noch bevor sie die Signatur
ansieht; eine Anfrage mit falscher oder fehlender Signatur bekommt `401` und `{"error": "Unauthorized"}`.

Testvektoren (Schlüssel `test-bridge-key`, Zeitstempel `1764633600`, Nonce `0123456789abcdef`):

| Methode, Pfad, Body | Signatur |
|---|---|
| `GET`, `/v1/player/kick?source=1&reason=Test+kick`, leer | `e8a25f24207e277c2e4633404a7540d761bb2b6983f0ae99069dadab6eb26fcb` |
| `POST`, `/api/fivem/player/join`, `{"playerName":"Max"}` | `f768c0a2c14ec69df9c500e70ed7cc712f74a74a842f415657dc56341c2ed0b4` |

Der SHA-256 des leeren Bodys ist `e3b0c442…b855`, der von `{"playerName":"Max"}`
`abb43c9ba026caf0aca2e6b10f26aa9947404147b86414aef302cc44fd33d65e`.

## Routen der Bridge

Das Panel ruft `GET <bridge URL>/v1/...` mit Query-Parametern auf. `/v1/server/health`,
`/v1/server/panel-check` (die Bridge ruft `GET /api/fivem/server/health` des Panels und antwortet
`{ status, code, url }`: den erhaltenen Status, `0` ohne Antwort binnen 5 Sekunden, für **Verbindung
testen**), `/v1/vehicle/store`, `/v1/vehicle/plate`, `/v1/immigration/*`, `/v1/multijob/*` (`add`, `remove`,
`grade`, `active`, `limit`) und `/v1/jobs/online` (`{ characters = [ { id, job, grade } ] }`: Online-Charaktere mit
ihrem Live-Job, für die Mitgliederzahlen im Panel) beantwortet die Bridge selbst; alle anderen reicht sie an
te_staff weiter, und sie antworten mit `503`, solange te_staff nicht läuft. Eine fachliche Ablehnung
(Job-Plätze voll, Inventar voll) kommt als `409`, damit das Panel sie von einem nicht erreichbaren
Server unterscheiden kann.

## Aufbau der Resource

| Ordner | Inhalt |
|---|---|
| `config/` | `config.default.lua` und die `config.lua` des Betreibers ([Einstellungen](bridge.de.md#einstellungen)) |
| `shared/` | Lader der Einstellungen (Export `loadConfig(resource, folder[, whole])`: `config.default.lua` + `config.lua` des Betreibers; Listen, leere Tabellen und die in `whole` genannten Maps ersetzt die Betreiber-Datei ganz, sonst Schlüssel für Schlüssel) und die Warnung vor replizierten Geheimnissen |
| `integrations/` | `registry.lua` (das eine Register) und je Bereich eine Datei in `areas/` |
| `custom/` | eigene Anbieter des Betreibers |
| `server/core/` | ConVars, Protokoll, HTTP mit Signatur, SHA-256/HMAC, Datenbank, eigene Tabellen, Postfach, Ereignis-Warteschlange |
| `server/framework/` | Erkennung und die Adapter für ESX, QBCore und Qbox, Format der Charakter-Kennung |
| `server/api/` | die framework-neutralen Exports: Spieler, Fahrzeuge, Inventar |
| `server/panel/` | Abfragen und Meldungen ans Panel, je Bereich eine Datei mit ihren Exports |
| `server/routes/` | die Routen, die das Panel aufruft: von der Bridge beantwortet (`bridge.lua`) oder an te_staff weitergereicht (`staff.lua`) |
| `server/items/` | Items aus der Datenbank für ox_inventory, qb-core und ESX |
| `server/status/` | laufende Resources mit ihrem `te_bridge_min`, der Stand der Integrationen (Health-Antwort, Konsolenbefehl), der Update-Hinweis |
| `sql/`, `stubs/`, `generated/` | eigene Tabellen, der Stub für `ox_inventory/data/items.lua`, die erzeugte Item-Datei |

`fxmanifest.lua` nennt die Server-Skripte einzeln, eine Datei vor denen, die sie nutzen; die Bereiche und
`custom/` lädt es per Muster, nach dem Register. `client/` enthält den eigenen Charakter (`player.lua`) und die
eine Schleife hinter `TE.cache` (`cache.lua`).

## Performance-Regeln für Skripte

Jede `te_`-Resource zielt im Leerlauf auf weniger als 0,05 ms pro Frame. Der Resource-Monitor bucht einen
Export bei der Resource, die ihn ausführt (oft te_bridge), und „inklusive“ beim Aufrufer — eine Fassade, die
andere oft rufen, kostet also wie eine eigene Schleife.

- **Zuhören statt abfragen.** Zustand mit Event oder Statebag kommt beim Ändern in einen Cache; Getter lesen
  nur den Cache. Framework-Zustand (Job, Geld, Hunger/Durst) aus den Events des Frameworks, eigener
  Spielerzustand aus Statebags (`Player(src).state` auf dem Server, `LocalPlayer.state` auf dem Client; ein
  replizierter Spieler-Statebag erreicht jeden Client), serverweite Schalter aus `GlobalState`.
- **Abfragen nur als Netz** gegen ein verpasstes Event: Sekunden bis Minuten, nie pro Frame, mit Kommentar,
  welches Event sie absichern; dazu nach Neuverbinden, Charakterwechsel oder Neustart einer Resource.
- **`Wait(0)` nur, solange jeden Frame etwas passieren muss** (Marker oder Hilfetext zeichnen, Taste
  abfragen, `…ThisFrame`-Native). Sonst nach Abstand warten: etwa die halbe Zeit, die der Spieler bis zur
  nächsten Schwelle braucht, nach oben begrenzt (te_bridge `Target_nextWait`). Viele Punkte nach Rasterzelle
  suchen (te_bridge `Target_gridAdd`/`Target_gridEach` oder `lib.points` von ox_lib).
- **Kein Export einer anderen Resource in einer `Wait(0)`-Schleife** (prüft
  `src/test/js/lua-hot-loops.test.js`) und kein Core-Objekt eines Frameworks je Aufruf:
  `GetCoreObject()`/`getSharedObject()` kopieren das ganze Objekt über die Resource-Grenze.
- **Schnelle Änderungen bündeln** (Geld, Status) auf etwa 250 ms und an die NUI nur Änderungen schicken; Werte
  ohne Event bekommen einen Cache mit Ablaufzeit.
- **Server:** keine Datenbankabfrage im Takt, wenn ein Event Bescheid geben kann; Schreibzugriffe bündeln.
- `TE.cache` (`imports/lib.lua`) hält sich schon daran: eine Schleife in te_bridge für alle Resources,
  Änderungen als lokales Event `te_bridge:cache`. Ebenso `TE.getJob()`, `TE.getCharacterId()` und `TE.isLoaded()`:
  ein Zwischenspeicher in der eigenen Resource, gefüllt aus den Events `te_bridge:playerLoaded(job, characterId)`,
  `te_bridge:playerUnloaded` und `te_bridge:jobChanged`, alle 60 s und nach einem Neustart von te_bridge
  abgeglichen; `TE.getJob()` gibt eine Kopie. Die Exports `getPlayerJob`, `getPlayerCharacterId` und
  `isPlayerLoaded` ruft eine te_-Resource nie selbst (prüft derselbe Test).

## Prüfungen

`luacheck` läuft in der CI über die Lua-Resources (`.luacheckrc` im Wurzelverzeichnis des
Repositorys), dazu die Lua-Tests in `src/test/lua/` mit dem Lua 5.3 desselben Images. Lokal:

```bash
docker run --rm -v "$PWD":/code -w /code pipelinecomponents/luacheck luacheck .
docker run --rm -v "$PWD":/code -w /code --entrypoint lua5.3 pipelinecomponents/luacheck src/test/lua/integrations_test.lua
```

`src/test/js/fxmanifest-files.test.js` prüft, dass jedes Skript, jede Datei und jeder Glob in der `fxmanifest.lua` jeder
`te_*`-Resource auf eine Datei im Repository trifft (FXServer warnt bei einem leeren Glob nur beim Start). Gebaute oder
getrennt gelieferte Dateien stehen in `EXTERNAL` oben im Test. Lokal: `node --test src/test/js/fxmanifest-files.test.js`.
`src/test/js/framework-object.test.js` schlägt fehl bei `GetCoreObject`/`getSharedObject` außerhalb von
`te_bridge/shared/framework_object.lua` und bei einem Export-Aufruf direkt in einer `Wait(0)`-Schleife
([Zuhören statt abfragen](#zuhoren-statt-abfragen)).
