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
| `replayAt(occurredAtMs, name, ...)` | Server | 1.2.0 | führt den Export `name` wie direkt aufgerufen aus, eine Meldung, die er fürs Panel einreiht, trägt `occurredAtMs`; nur für `imports/lib.lua` ([Aufrufe über einen Neustart](#restart)) |
| `TE.bridge`, `TE.bridgeReady()`, `TE.BRIDGE_CALLS` | beide | 1.2.0 | `exports.te_bridge` mit der [Neustart-Behandlung](#restart); `true`, solange te_bridge auf dieser Seite läuft; die Klasse jedes Exports |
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

### Dateien, die ein Update behält { #update-keep }

*Seit 1.2.0 des Panels.* Ein Update mit einem Klick im Panel überschreibt nie die Dateien des Betreibers: `config.lua`
und `config/config.lua`, jede `*.local.lua`, die eigenen Anbieter in te_bridge `custom/` und was das Panel erzeugt.
Weitere solche Dateien nennt eine Resource selbst, als Muster relativ zu ihrem Ordner (`*` innerhalb eines Ordnernamens,
`**` über Ordner hinweg):

```lua
te_update_keep { 'config/garages.lua', 'data/*.json' }
```

Das Panel liest den Eintrag aus dem Manifest des **neuen** Releases. Ein Muster, das absolut ist, `..` oder einen
Backslash enthält oder die ganze Resource abdeckt, wird übergangen; `scripts/ci/check-update-keep.sh` findet so ein
Muster in der CI beider Repositories.

## Exports

Alle Funktionen geben `nil`/`false` zurück, wenn kein Framework läuft oder der Spieler keinen Charakter
geladen hat. Aufgerufen werden sie wie jeder Export: `exports.te_bridge:getCharacterId(source)`.

### Spieler

| Export | Rückgabe |
|---|---|
| `getFramework()` | `"esx"`, `"qbcore"`, `"qbox"` oder `nil` |
| `getCharacter(src)` | `{ id, slot, firstName, lastName, name }` |
| `getCharacterId(src)` / `getCharacterName(src)` | ID / vollständiger Name |
| `getCharacterNames(ids)` | *seit 1.2.0*: `{ [charakterId] = name }` für eine Liste von Charakter-IDs, auch offline; eine Abfrage, höchstens 500 IDs. Eine ID ohne Charakter oder Namen fehlt, `nil` = die Datenbank antwortet nicht |
| `getSourceByCharacterId(id)` | Server-ID des geladenen Charakters |
| `getCharacterSources()` | Server-IDs aller Spieler mit geladenem Charakter |
| `getJob(src)` | `{ name, label, grade, gradeLabel }` |
| `getGang(src)` | *seit 1.2.0*: `{ name, label, grade, gradeLabel, boss }` der Gang unter QBCore/Qbox, `nil` ohne Gang (`none`) und immer unter ESX, das keine Gangs kennt |
| `setJob(src, name, grade)` | `ok, err` |
| `jobExists(name, grade)` | Boolean |
| `getJobs()` | `{ { name, label, whitelisted?, type?, grades = { { grade, name, label, salary, boss? } } } }`, Ränge sortiert |
| `getJobMembers(name)` | `{ [rang] = anzahl }` aller Charaktere mit dem Job, auch offline (`nil` = unbekannt). Online-Charaktere zählen mit ihrem Live-Job und fallen aus der Datenbank-Zählung (ESX und QBCore speichern den Job verzögert); Qbox zählt `player_groups`, das es sofort schreibt |
| `getJobEmployees(name)` | `{ { id, name, grade } }` aller Charaktere mit dem Job, auch offline (`id` = Charakter-Kennung, höchstens 500; `nil` = unbekannt) |
| `setDuty(src, on)` | setzt den Dienst-Schalter des aktuellen Jobs (ESX Legacy `job.onDuty`, QBCore/Qbox `SetJobDuty`); `true`, wenn gesetzt |
| `saveJob(def, map)` | `true` oder `{ error = grund }`. Für einen Jobcreator (te_jobs): `def = { name, label, whitelisted, type, grades = { { grade, name, label, salary, boss } } }`, Ränge ab 0; `map = { [alter Rang] = neuer Rang }` setzt die Mitglieder im selben Schritt um (Datenbank und online). ESX: Tabellen `jobs`/`job_grades` + `ESX.RefreshJobs()`; QBCore: `AddJob`/`UpdateJob` (bis qb-core neu startet); Qbox: `CreateJobs` (bis qbx_core neu startet) |
| `deleteJob(name)` | `true` oder `{ error = grund }`; vorher prüft der Aufrufer, dass niemand den Job hat |
| `getMoney(src)` | `{ cash, bank, black }` (fehlendes Konto = `nil`) |
| `addMoney(src, account, amount, reason?)`, `removeMoney`, `setMoney` | `ok, err`; Konto `cash`, `bank`, `black` (ESX-Namen werden akzeptiert). `reason` geht mit der Buchung an den Bereich `banking` und ans Framework, also ein lesbarer Text; ohne steht dort der Name der aufrufenden Resource. *Seit 1.2.0* nimmt `removeMoney` auf jedem Framework nur, was das Konto hat: sonst `false, "not enough money"` (kein Konto geht unter null), `false` auch, wenn das Framework nichts genommen hat; Prüfung und Abbuchung laufen ohne Pause, zwei Aufrufe auf einen Kontostand gehen also nicht beide durch |
| `removeOfflineMoney(characterId, account, amount, reason?)` | *seit 1.2.0*: nimmt Geld von einem Charakter, der **nicht online** ist (Daueraufträge, Einzug, Pfändung eines Bank-Skripts), direkt in der Tabelle des Frameworks (ESX `users.accounts`, QBCore/Qbox `players.money`) und nur bei Deckung, in einer Anweisung; `true` oder `{ error = online \| funds \| unknown_account \| unknown_character \| bad_amount \| unsupported }`. Ein Charakter online wird abgelehnt (`online`): dafür `removeMoney` |

Events (Serverseite): `te_bridge:characterLoaded(src, character)`, `te_bridge:characterUnloaded(src)` und
`te_bridge:jobChanged(src, job)` (`job` wie aus `getJob`), auf jedem Framework gleich.

### Jobs eines Charakters

`TE.heldJobs(job, identifier)` (Server, seit 1.2.0) gibt alle Jobs als `{ [name] = rang }`: den Framework-Job (`job` =
`{ name, grade }`) und die weiteren eines Multijob-Skripts (`getMultijobs`); ein doppelt gelisteter Job zählt mit dem
höheren Rang. `TE.multijobEntry(entry)` liest einen einzelnen Eintrag als `name, rang`, egal welche Schlüssel das Skript
nutzt (`job`, `name`, `jobname`; `grade`, `rank`).

### Befehle je Sprache

`shared_script '@te_bridge/imports/lib.lua'` lädt die Tabelle `TE` in deine Resource (alle Hilfen in der
englischen Fassung). Befehle registriert jede te_-Resource mit `TE.command(name, def, handler)`: unter dem
englischen `name` (gilt immer) und dem Namen der eingestellten Sprache aus `command.<name>` in
`locales/<lang>.json` (oder `def.key` / `def.localized`) — `/furnish` heißt auf einem deutschen Server auch
`/einrichten`. `def.restricted` lässt nur die Konsole und Spieler mit der ACE `command.<englischer Name>` zu,
eine ACE-Zeile deckt also jede Schreibweise. `def.keymap` legt die Taste auf den englischen Namen (FiveM merkt
sich die Belegung je Befehlsname, sie bleibt so bei einem Sprachwechsel erhalten); `TE.keybind` ist für reine
Tasten-Befehle ohne Übersetzung (jeder Name geht an te_bridge, Client-Export `reportKeyCommand(name)`;
`TE.keyCommands()`, Client, seit 1.2.0, liefert `{ [name klein] = true }` aller Resources, Export `getKeyCommands()`,
damit ein Chat sie nicht vorschlägt), `TE.chatSuggestions()` (Client, seit 1.2.0, Export `getChatSuggestions()`)
liefert die Befehlsvorschläge, die Skripte seit dem Beitritt geschickt haben (`{ { name = '/cmd', help, params } }`, je
Befehl einmal mit dem letzten Text, ohne entfernte, auch nach einem Neustart von te_bridge) — ein Chat liest sie beim
Start, weil die meisten Skripte sie nur einmal schicken —, `TE.commandName(name)` liefert den getippten Namen. Der Sprachname entsteht
beim Registrieren: nach einem Sprachwechsel die Resource neu starten.

Der Betreiber benennt Befehle in der Config der Resource um (`Commands = { furnish = 'moebel' }`, je Sprache
`{ furnish = { de = 'moebel' } }`, `false` = aus, `_english = false` = ohne englische Namen,
[Befehlsnamen](bridge.de.md#befehlsnamen)); ACE und Tastenbelegung bleiben am englischen Namen. Eine Resource
übergibt `TE.command` deshalb immer den festen englischen Namen, nie einen Config-Wert. Gelesen wird
`Config.Commands`, sonst `Config.commands`; eine Resource mit anderer Einstellungs-Tabelle (te_staff) reicht sie
mit `TE.setCommands(tbl)` vor dem ersten `TE.command` durch. `def.lang` nennt die Sprache für Namen je Sprache
(Standard: die von `TE.setLocale`, sonst `Config.Locale`/`Config.locale`), `def.legacy` den Wert eines älteren
Config-Schlüssels, der den Befehl benannte. `TE.commandName` kennt auch Befehle der anderen Seite.

### Befehle und ACEs { #command-aces }

FXServer gibt **jedem** Spieler (`builtin.everyone`) `command.<name>` für jeden
Befehl, der ohne Einschränkung registriert ist, solange die Resource läuft. Darum:

- Ein Befehl, den nur manche nutzen dürfen, ist `restricted = true` (jeder Wert außer `false`/`nil` zählt).
  `TE.command` registriert seinen englischen Namen eingeschränkt (FXServer selbst verlangt `command.<englischer Name>`);
  die übrigen Schreibweisen (Sprache, Name des Betreibers, Aliase) ohne Einschränkung, und für sie prüft `TE.command`
  `command.<englischer Name>`, bevor dein Handler läuft. Die eine ACE-Zeile deckt weiter jede Schreibweise. Ein
  abgelehnter Spieler bekommt eine kurze Meldung (te_bridge-Export `refuseCommand(src)`, in deren Sprache), und die
  Schreibweisen gehen mit ihrer ACE an te_bridge (`reportRestrictedCommand(names, ace)`, lesen mit
  `getRestrictedCommands()` → `{ [schreibweise] = ace }`), damit ein Chat sie nur Spielern mit dieser ACE vorschlägt
  (`TE.allowedCommands(src)`, Server, seit 1.2.0: die Befehle, die `src` ausführen darf).
- Nie `command.<x>` prüfen, wenn `<x>` ein Befehl ohne Einschränkung ist, eigener oder fremder: die hat jeder Spieler.
  Ein Recht, das auch außerhalb des Befehls zählt (ein te_staff-Recht, ein NUI-Callback), prüft die ACE eines
  eingeschränkten Befehls oder eine eigene ACE, die kein Befehlsname ist (z. B. `te_coinshop.admin`).
- `TE.aceAllowed(src, ace)` (Server, seit 1.2.0) sagt, ob ein Spieler eine ACE hat: immer als Wahrheitswert (manche
  Builds antworten `1`/`0`, und `0` geht in Lua als wahr durch), die Konsole (`0`) immer. Eine ACE, die
  `builtin.everyone` hat, lehnt sie ab und nennt sie einmal in der Konsole: dann registriert ein anderes Skript diesen
  Befehl ohne Einschränkung, oder die server.cfg gibt ihn allen. Eingeschränkte `TE.command`, `TE.admin.allowed` und
  die Admin-Werkzeuge nutzen sie, so ein Zusammenstoß sperrt den Befehl, statt ihn zu öffnen.
- FXServer vergleicht Befehlsnamen ohne Groß/Klein. Registrieren zwei denselben Namen, bestimmt die **erste**
  Registrierung die ACE und die **letzte** den Handler. Ein Name des Betreibers gleich dem englischen Namen eines anderen
  Befehls lässt darum entweder dessen ACE eingeschränkt und übernimmt den Handler (der dann die ACE seines eigenen
  Befehls prüft), oder er gibt, wenn die uneingeschränkte Schreibweise zuerst kam, die ACE allen, und `TE.aceAllowed`
  lehnt sie ab. Beides sperrt, aber einer der beiden Befehle geht unter diesem Namen nicht mehr: dem Namen des
  Betreibers einen eigenen Namen geben.
- Befehle nur mit `TE.command`/`TE.keybind` registrieren, nie direkt mit `RegisterCommand`.

Eingeschränkte Befehle brauchen te_bridge 1.2.0 oder neuer (`te_bridge_min '1.2.0'`).

### Beschreibung und Felder { #command-help }

Jeder getippte Befehl einer te_-Resource braucht eine Beschreibung und seine Felder, auf Englisch und Deutsch; der Chat
zeigt sie beim Tippen. Reine Tasten-Befehle (`TE.keybind`) brauchen keine. Seit 1.2.0 liest `TE.command` sie aus den
Texten deiner Resource:

```json
"command.radio": "funk",
"command.radio.help": "Einen Funkkanal einstellen oder verlassen.",
"command.radio.param1": "kanal: Nummer des Kanalplatzes, ab 1",
"command.radio.param2": "frequenz: z. B. 123.4; 0 oder nichts verlässt den Kanal"
```

- `<schlüssel>.help` ist ein kurzer Satz, `<schlüssel>.param1`, `<schlüssel>.param2` … haben die Form
  `name: was erwartet wird`, ohne Klammern (die setzt der Chat). `<schlüssel>` ist `command.<name>` oder `def.key`.
- Eine Resource mit eigenen Texten gibt ihre Funktion mit: `def.text = L` (`L(key)` liefert den Text; kommt der
  Schlüssel oder `nil` zurück, gibt es keinen). Höchstens zehn Felder werden gelesen. `def.help` und `def.params` (`{ { name = 'id', help = 'Server-ID' } }`) gehen vor;
  `params = {}` heißt keine.
- te_bridge schickt die Vorschläge an den laufenden Chat, den cfx-`chat` ebenso wie den von te_hud: beim Start des
  Clients, wenn ein Chat seine Seite als bereit meldet und wenn eine Resource mit Befehlen startet oder stoppt. Deine
  Resource sendet für ihre Befehle kein `chat:addSuggestion`.
- Einen eingeschränkten Befehl sehen nur Spieler mit seiner ACE. FXServer meldet keine geänderte ACE, darum vergleicht
  te_bridge alle 30 Sekunden; ein Skript, das ACEs gibt oder nimmt, ruft danach
  `exports.te_bridge:refreshCommandHelp()` auf, dann folgen die Listen in etwa zwei Sekunden. Das lokale Server-Event
  `te_bridge:commandRightsChanged(src)` sagt es einem Chat, der seine Liste selbst baut.
- Befehle anderer Skripte bleiben unberührt: angezeigt wird, was diese Skripte angemeldet haben.

`TE.command` übergibt das alles an `reportCommandHelp(name, names, help, params, ace)` (beide Seiten, seit 1.2.0); selbst
rufst du es nicht auf.

`client_script '@te_bridge/imports/ground.lua'` (seit 1.2.0, nach `lib.lua`) stellt lokale Peds und Objekte aus deiner
Config auf den Boden. Das z der Config darf der Boden oder die Standhöhe eines Spielers sein (Boden + 1), `CreatePed`
erwartet dagegen die Fußhöhe. `local foot = TE.ground.find(x, y, z)` misst einmal (zweiter Wert `true`, wenn ein Boden
gefunden wurde; ohne Boden ein Meter unter z, nie schwebend). Den Ped auf `foot` erzeugen, danach korrigiert
`TE.ground.stand(ped, { x, y, z, h, foot = foot, onMoved = fn })`, während der Spieler näher kommt, bis die Höhe aus der
Nähe gemessen ist; `onMoved(ped)` startet Szenario oder Animation neu, `offset` hebt um Meter an, `root` ist die Höhe des
Ursprungs eines Objekts über seinem tiefsten Punkt. Vor dem Löschen `TE.ground.release(ped)` aufrufen.

*Seit 1.2.0* sichert `imports/lib.lua` die Natives ab, die etwas platzieren (Peds, Fahrzeuge, Objekte, Blips, Kameras,
Laufaufträge): Eine ganze Zahl als Koordinate wird zur Kommazahl. Ohne das liest ein Native die Ganzzahl `-930` als „keine
Zahl“, und ein dort platzierter Ped oder ein Fahrzeug lässt alle Clients in der Nähe abstürzen. `x = 190` in einer Config,
aus JSON oder der Datenbank ist damit so gut wie `190.0`; `loadConfig` gibt Positionen (Tabellen mit `x`, `y` und `z`)
schon so zurück. Zeichen-Natives wie `DrawMarker` sind nicht dabei.

### Aufrufe über einen Neustart von te_bridge { #restart }

Seit 1.2.0 legt `imports/lib.lua` in deiner Resource eine Hülle um `exports.te_bridge` (auch als `TE.bridge`;
`TE.bridgeReady()` ist `true`, solange te_bridge auf dieser Seite läuft). Läuft te_bridge, geht jeder Aufruf direkt
durch (Fehler eingeschlossen). Läuft es nicht — `restart te_bridge` oder ein Client, der deine Resource vor te_bridge
startet —, behandelt die Hülle jeden Export nach seiner Klasse (Tabelle `TE.BRIDGE_CALLS`, ein Eintrag je Export):

| Klasse | Exports (Beispiele) | Solange te_bridge nicht läuft |
|---|---|---|
| queue | `log`, `logAction`, `notify`, `announce`, `dispatch`, Meldungen ans Panel (`notifyPlayerJoin`, `sendAntiCheatBan` …) | in Reihenfolge gemerkt und nachgereicht, sobald te_bridge wieder läuft; höchstens 200 Aufrufe, eine Nachricht 30 s, der Rest 5 min; eine Nachricht an einen Spieler, der weg ist, entfällt. Team-Aktionen (`log` mit `options.team`) und die Panel-Meldungen landen zusätzlich in der KVP deiner Resource (höchstens 500, 24 h) und überstehen so, dass FXServer deine Resource mit te_bridge stoppt. Sie kommen mit der Zeit des Aufrufs im Panel an |
| skip | `sendPlayerList`, `sendPlayerPositions`, `hideTextUI`, `cancelProgress`, `stopMinigame`, `closeInventory`, `closeStashForPlayer`, `setRadioTalking`, `refuseCommand`, `refreshCommandHelp` | entfällt: ein verspäteter Stand oder UI-Schritt nützt nichts |
| register | `claimPrompt`, `addTargetPoint`, `addTargetEntity`, `addTargetModels`, `addTargetVehicles`, `registerHudModule` (+ die letzten Werte aus `setHudModule`), `setHudHidden`, `registerStash`, `registerUsableItem`, `registerInventoryHook`, `reportRestrictedCommand`, `reportCommandHelp`, `reportKeyCommand` | gemerkt, solange deine Resource läuft, und nach jedem Start von te_bridge wiederholt; das passende `remove…` vergisst es. Ein Aufruf, während te_bridge fehlt, gibt `true` zurück |
| write | Geld, Items, Jobs, Fahrzeuge, Lager, Firmenkonten, Rechnungen, Multijob, Voice, Dialoge, Fortschrittsbalken … | wartet bis zu 5 s; danach bricht er ab, **ohne aufzurufen**: Rückgabe `false`, ein Callback bekommt seine Fehlerwerte (`addOwnedVehicle` → `false, "te_bridge unavailable"`), und der Spieler (auf dem Server das erste Argument, auf dem Client der eigene) liest „kurz nicht verfügbar, bitte gleich noch einmal“ auf Deutsch oder Englisch. Nie für später gemerkt, also keine verspätete oder halbe Buchung |
| read | Getter, `fetch…` des Panels, `loadConfig` | wartet bis zu 3 s, dann `nil` (ein Callback bekommt seine Fehlerwerte) |

Warten geht nur in einem Thread oder Event-Handler. Im Hauptteil eines Skripts (`loadConfig` oben in einer Datei)
scheitert ein Aufruf sofort, solange te_bridge fehlt; `TE.waitForBridge()` bleibt deshalb in Client-Startpfaden
richtig. Eine Folge von Schreibaufrufen (Geld abziehen, dann Item geben) sichert deine Resource selbst ab: jedes
Ergebnis vor dem nächsten Schritt prüfen. Den Export `replayAt(occurredAtMs, name, ...)` nutzt die Bibliothek, um einen
gemerkten Aufruf mit seiner ursprünglichen Zeit zu senden; selbst nicht aufrufen.

### UI-Theme { #ui-theme }

te_bridge führt ein Theme für die Oberflächen aller Resources im Spiel: Akzentfarbe, Schrift, Ecken, Bewegung, Leuchten,
Fläche, Logo, Größe, Währung und Zahlenformat. Es führt das Panel (**Einstellungen → Spiel-Oberfläche**, [Spiel-Oberfläche](configuration.de.md#game-ui)) und
das eigene `Config.ui` zusammen ([UI-Theme](bridge.de.md#ui-theme)), prüft jeden Wert und
veröffentlicht das Ergebnis als replizierte State-Bag `GlobalState.teUiTheme`. Die Werte des Panels holt es beim Start,
nach jeder Änderung im Panel (Route `/v1/ui/theme`) und als Netz alle 10 Minuten.

| Hilfe | Seite | Seit | Was sie tut |
|---|---|---|---|
| `TE.uiTheme()` | beide | 1.2.0 | eine Kopie des Themes: `{ accent, font, corners, motion, glow, surface, logo, scale, currency, numberLocale }`; die Standardwerte, solange te_bridge noch keins veröffentlicht hat. `logo` ist ladefertig (`https://…`, `nui://te_bridge/ui/logo/<datei>` oder `""`) |
| `TE.money(amount, language?)` | beide | 1.2.0 | ein ganzer Betrag als Text für eine Meldung, wie ihn die Fenster zeigen: Währung und Zahlen-Locale des Themes, sonst die Sprache (Standard: die aus `TE.setLocale`): `$6,200`, deutsch `6.200 $` |
| `TE.date(epoch, withTime?, language?)` | beide | 1.2.0 | ein Zeitpunkt (Unix-Sekunden) als Text für eine Meldung, Sprache wie bei `TE.money`: `2026-12-23 14:51`, deutsch `23.12.2026 14:51`; `withTime = false` lässt die Uhrzeit weg, `"only"` das Datum. Es gilt die Zeitzone der Seite, die aufruft: Fenstern die Sekunden schicken und dort formatieren |
| `TE.onUiTheme(fn(theme))` | beide | 1.2.0 | ruft `fn` bei jeder Änderung mit einer Kopie des neuen Themes (State-Bag-Handler auf `teUiTheme`, kein Abfragen); in `fn` gelten für `TE.uiTheme()` und `TE.sendUiTheme()` schon die neuen Werte; die Standardwerte, wenn der Zustand geleert wird |
| `TE.sendUiTheme()` | Client | 1.2.0 | schickt `{ action = "te:theme", theme = TE.uiTheme() }` an die NUI deiner Resource; `TEUI.listen()` des gemeinsamen UI-Skripts wendet es an |

| Feld | Werte | Standard |
|---|---|---|
| `accent` | `"#rrggbb"`, klein geschrieben | `"#9fb0c6"` |
| `font` | `"fira"`, `"dm-sans"` | `"fira"` |
| `corners` | `"sharp"`, `"rounded"` | `"sharp"` |
| `motion` | `"normal"`, `"reduced"` (kurzes Einblenden statt Bewegung), `"off"` | `"normal"` |
| `glow` | `"off"`, `"on"` | `"off"` |
| `surface` | `"opaque"`, `"translucent"` | `"opaque"` |
| `logo` | `""`, eine `https://`-Adresse oder ein Dateiname in `te_bridge/ui/logo/` | `""` |
| `scale` | Zahl von `0.75` bis `1.5` | `1` |
| `currency` | ISO-4217-Code, `"EUR"` | `"USD"` |
| `numberLocale` | `""` (die Sprache deiner Resource) oder ein Locale wie `"de-DE"` | `""` |

```lua
-- Client: die NUI beim Öffnen und solange sie offen ist einfärben
local function open()
    TE.sendUiTheme()
    SetNuiFocus(true, true)
    SendNUIMessage({ action = "open" })
end
TE.onUiTheme(function() TE.sendUiTheme() end)
```

Eine Resource, die diese Hilfen nutzt, setzt `te_bridge_min '1.2.0'` oder fragt vorher `TE.bridgeAtLeast("1.2.0")`.

### NUI-Seite { #nui }

*Seit 1.2.0, Client.* `SendNUIMessage` geht verloren, solange die Seite deiner Resource noch lädt, `SetNuiFocus` nicht:
Ein Fenster, das in den ersten Sekunden nach einem Start geöffnet wird, lässt den Spieler mit einem Mauszeiger über
nichts zurück. `TE.nui` hält Nachrichten und Fokus zurück, bis die Seite sich bereit gemeldet hat.

| Hilfe | Was sie tut |
|---|---|
| `TE.nui.open(message, opts)` | schickt das UI-Theme und `message` (`nil`: nur Fokus), nimmt danach den Fokus. Vor der Meldung der Seite wartet das Fenster, ein neueres `open` ersetzt es. Gibt `true` zurück, wenn es jetzt offen ist, `false`, solange es wartet |
| `TE.nui.send(message)` | eine Nachricht, die einen bleibenden Zustand beschreibt (neue Daten, eine Karte, die Sprache). Vor der Meldung der Seite bleibt je `action` (oder `type`) nur die neueste, in der Reihenfolge der Aufrufe |
| `TE.nui.close(message)` | verwirft ein wartendes Fenster, gibt den Fokus zurück und schickt `message` (optional), wenn die Seite bereit ist |
| `TE.nui.isReady()` | `true`, sobald die Seite sich gemeldet hat |

`opts`: `cursor` (Standard `true`), `keepInput` (geht an `SetNuiFocusKeepInput`, ohne Angabe unverändert), `timeout` in
ms (Standard `10000`), `onTimeout()`. Meldet sich die Seite nie, wird das Fenster verworfen und kein Fokus genommen; die
Konsole bekommt eine Zeile, der Spieler eine Meldung, und `onTimeout` läuft, damit du deinen eigenen Zustand
„ist offen“ zurücknehmen kannst.

```lua
-- Client
local function open()
    isOpen = true
    TE.nui.open({ action = "open", items = items }, { onTimeout = function() isOpen = false end })
end
RegisterNUICallback("close", function(_, cb)
    isOpen = false
    TE.nui.close({ action = "close" })
    cb({})
end)
```

Die Seite ruft `TEUI.ready()` des gemeinsamen UI-Skripts auf, sobald ihre Nachrichten-Listener stehen. Eine Seite ohne
dieses Skript meldet sich selbst unter `te:ready` und wiederholt das bis zur Antwort `{ "ok": true }`:

```js
function ready() {
  fetch(`https://${GetParentResourceName()}/te:ready`, { method: 'POST', body: '{}' })
    .then(r => r.json()).then(a => { if (!a.ok) throw 0; }).catch(() => setTimeout(ready, 500));
}
```

Nachrichten, die nur im Augenblick zählen (eine Uhr, ein Treffer), bleiben bei `SendNUIMessage`. Eine Resource, die
`TE.nui` nutzt, setzt `te_bridge_min '1.2.0'`.

### Eigene Taste an einem Punkt { #prompt }

*Seit 1.2.0, Client.* Lesen zwei Skripte an derselben Stelle E, tut ein Druck zwei Dinge. Hat deine Resource eine eigene
Tasten-Schleife (das Auto einparken, in dem der Spieler sitzt, eine Stelle bestätigen), lass te_bridge den Hinweis zeigen
und frag sie nach der Taste:

```lua
CreateThread(function()
    while true do
        local wait = 500
        if atMyParkingSpot() then
            wait = 0
            if TE.prompt.show('park', '[E] Fahrzeug einparken') and IsControlJustReleased(0, 38) then
                TE.prompt.hide('park')
                parkIt()
            end
        else
            TE.prompt.hide('park')
        end
        Wait(wait)
    end
end)
```

| Hilfe | Was sie tut |
|---|---|
| `TE.prompt.show(key, text, opts)` | beansprucht die Taste und zeigt den Hinweis (`text` `nil`: kein Hinweis, du zeichnest selbst). `true`, wenn du jetzt auf die Taste reagieren darfst, `false`, solange ein stärkerer Anspruch sie hat oder ein Fenster bzw. das Pausenmenü offen ist. Darf jeden Frame laufen: te_bridge erfährt nur Änderungen |
| `TE.prompt.hide(key)` | gibt sie zurück; das Stoppen deiner Resource tut dasselbe |

Solange ein Anspruch gilt, bietet te_bridge selbst nichts an (kein Tasten-Hinweis an Punkten, Peds, Fahrzeugen) und zeigt
nur diesen Hinweis. `opts.priority` (Standard `10`) entscheidet zwischen mehreren Ansprüchen, bei Gleichstand gewinnt der
ältere; `opts.passive = true` ist ein Hinweis auf eine **andere** Taste: Er sperrt nichts und erscheint nur, wenn sonst
nichts ansteht. Mit einem Target-Skript gilt dasselbe, dessen Menü bleibt. Für einen einfachen Punkt nimm
`addTargetPoint`, das braucht keine Schleife. Eine Resource, die das nutzt, setzt `te_bridge_min '1.2.0'`.

### Skripte für dieselbe Aufgabe { #warn-foreign }

*Seit 1.2.0, Server.* Ersetzt deine Resource ein Skript, das viele Server schon haben, nenne es:

```lua
TE.warnForeign({
    { resource = 'qb-garages', effect = 'Both write the parking state of a vehicle.', advice = 'Remove it from server.cfg.' },
    { resource = 'other-shop', effect = 'Two shops at the same counter.', when = function() return Config.shops ~= nil end },
})
```

Jede laufende Resource der Liste gibt eine Warnzeile in der Server-Konsole, egal ob sie vor deiner oder später startet; ein
Neustart wiederholt die Zeile nicht, und eine nur installierte sagt nichts. `advice` ist freiwillig, `when` gibt `false`
zurück, solange der Eintrag nicht zählt. Gestoppt wird nichts.

### Admin-Werkzeuge { #admin-tools }

*Seit 1.2.0.* Eine Resource mit eigener Admin-Oberfläche (Preiskatalog von te_economy, Vorlagen von te_hud) meldet sie
als **Admin-Werkzeug** bei te_bridge an. Oberfläche, Befehl und ACE bleiben bei der Resource; te_bridge listet nur, was
ein Spieler nutzen darf, und öffnet es. Wo die Liste erscheint, entscheidet der Bereich `admin` ([Bereiche](#bereiche)):
läuft te_staff, ist jedes Werkzeug ein Punkt seiner unteren Leiste (ein Werkzeug mit `page` erscheint im Menü, siehe
[Eingebettete Seite](#admin-tools-page)); sonst listet sie der eingebaute **Hub** von te_bridge (Befehl `/teadmin`, für
jeden Spieler; die Liste enthält nur Erlaubtes). Eine Resource ruft te_staff nie selbst: te_staff ist optional, jede
te_-Resource läuft ohne.

```lua
-- Server, shared_script '@te_bridge/imports/lib.lua'
TE.admin.register({
    id = "economy",                                   -- Buchstaben, Ziffern, _ - . ; eindeutig in der Resource
    label = { en = "Price catalogue", de = "Preiskatalog" },   -- oder ein Text
    description = { de = "Preise und Revisionen" },   -- optional
    icon = "cash",                                    -- optional, siehe „Icons“ unten
    group = "te_economy",                             -- optional, Überschrift, Standard der Resource-Name
    ace = "command.economy",                          -- Pflicht: diese ACE öffnet das Werkzeug immer
    staffRight = nil,                                 -- optional: ein IC-Recht von te_staff oder "*" (unten)
    hidden = false,                                   -- optional: true = nicht gelistet (siehe unten)
    of = nil,                                         -- optional, mit hidden: id des Werkzeugs, dessen Eintrag
                                                      -- dieses Recht mit erreicht (siehe unten)
    open = { event = "te_economy:openMenu" },         -- genau eins: event (Client-Net-Event der Resource),
                                                      -- export (Client-Export der Resource), server (lokales
                                                      -- Server-Event, bekommt src)
    page = "web/index.html",                          -- optional: Seite der Resource, die te_staff in seinem
                                                      -- Menü zeigt (unten); der Hub nutzt weiter open
    placement = nil,                                  -- optional: wo te_staff das Werkzeug statt als eigenen Punkt
                                                      -- seiner unteren Leiste zeigt („Plätze“ unten)
})
```

| Helfer / Export | Seite | Was er tut |
|---|---|---|
| `TE.admin.register(tool)`, Export `registerAdminTool(tool)` | Server | meldet ein Werkzeug der aufrufenden Resource an oder ersetzt es (gleiche `id`) → Schlüssel `<resource>:<id>`, sonst `false` und das Problem; höchstens 20 je Resource |
| `TE.admin.unregister(id)`, Export `removeAdminTool(id)` | Server | entfernt ein Werkzeug der aufrufenden Resource |
| `TE.admin.allowed(src, id, ace)`, Export `canUseAdminTool(src, id)` | Server | ob `src` das Werkzeug nutzen darf: seine ACE oder, solange te_staff läuft, das genannte Staff-Recht. In **jedem** Server-Callback des Werkzeugs prüfen, nicht nur die ACE; `TE.admin.allowed` prüft bei älterer te_bridge die übergebene ACE. Die ACE des Werkzeugs ist die eines eingeschränkten Befehls oder eine eigene, nie der Name eines Befehls ohne Einschränkung; eine ACE, die jeder Spieler hat, wird abgelehnt ([Befehle und ACEs](#command-aces)). Ein Staff-Recht allein öffnet das Werkzeug über die Leiste von te_staff und `/teadmin`, nicht über den eingeschränkten Befehl |
| Export `getAdminTools(src)` | Server | `{ { key, id, resource, label = { en, de, … }, description, icon, group, page, placement } }`, was `src` nutzen darf, nach Gruppe sortiert; `page` = `https://cfx-nui-<resource>/<page>` oder `nil` |
| Export `openAdminTool(src, key)` | Server | prüft das Recht erneut und öffnet das Werkzeug → `true`, sonst `false` und `unknown`, `denied`, `stopped` |
| Export `openAdminHub(src)` | Server | der Einstieg des Bereichs für diesen Spieler (was `/teadmin` tut) |
| lokales Event `te_bridge:adminToolsChanged` | Server | ein Werkzeug kam dazu oder fiel weg |

Rechte: die eigene ACE des Werkzeugs ist die Grundlage und gilt immer. `staffRight` lässt zusätzlich ein Recht von
te_staff zählen, nur solange te_staff läuft (te_staff beantwortet `hasRight` des Bereichs): der Name eines IC-Rechts aus
dem Panel (`changemoney`; die Dienst-Regeln von te_staff gelten) oder `"*"` für die Panel-Gruppe mit allen IC-Rechten.
Ein Anbieter, der für genau dieses Werkzeug schon vorher ein Recht hatte, darf es ohne `staffRight` zählen lassen
(`hasTool`): te_staff tut das für `te_world:world` mit seinem IC-Recht `editworld`.
Ohne te_staff zählt es nicht; ein Werkzeug ist also nie nur über te_staff erreichbar.

Ein Werkzeug nennt ein `staffRight`. Eine Resource mit zwei Rechte-Stufen meldet für dieselbe Oberfläche ein zweites
Werkzeug mit `hidden = true` an: Kein Einstieg listet es, `TE.admin.allowed` und `openAdminTool` antworten dafür trotzdem
(te_jobs: `jobs` für alles, `edit` für das Recht **Jobscreator**). Mit `of = "<id>"` (ein Werkzeug derselben
Resource) bekommt, wer das versteckte Werkzeug nutzen darf, auch den Eintrag jenes Werkzeugs, im Hub und in te_staff,
und darf es öffnen: ein Punkt für beide Stufen. `canUseAdminTool` bleibt streng, die Oberfläche fragt jede Stufe selbst.
Eine ältere te_bridge übergeht `of`.

Startreihenfolge: `TE.admin.register` läuft über `TE.bridge`; die Anmeldung bleibt gemerkt, solange te_bridge nicht
läuft, und geht bei jedem Start von te_bridge erneut raus; stoppt die Resource, entfernt te_bridge ihre Werkzeuge. Einmal
beim Start anmelden genügt. Der Konsolenbefehl `teadmin` listet alle Werkzeuge mit ihrer ACE.

Icons: ein Name des TE-UI-Icon-Satzes (`TEIcons.names()` in `te_bridge/ui/te-icons.js`: `cash`, `desktop`, `car`,
`gear`, `bank`, `brief`, `globe`, `wrench`, `box`, `people` …) oder ein Font-Awesome-Name, den der Satz zuordnet
(`fa-solid fa-car`, `TEIcons.resolve`). Jeder andere Name zeichnet das neutrale `wrench`, in te_staff wie im Hub.

Plätze: standardmäßig ist jedes Werkzeug ein eigener Punkt der unteren Leiste von te_staff. `placement =
"<bereich>.<stelle>"` (Kleinbuchstaben und `_`) bittet te_staff, es stattdessen an einer festen Stelle seines Menüs zu
zeigen; einen ungültigen Wert verwirft te_bridge und behält das Werkzeug. te_staff bietet diese Plätze:

| Platz | Wo | Passt für |
|---|---|---|
| `vehicles.tuning` | Reiter Fahrzeuge, Aktionskarte rechts neben *Full Tunen* (die Karten rücken nach oben, bei ungerader Zahl wird *Tank füllen* breit) | Werkzeuge für das Fahrzeug neben dem Teammitglied, z. B. Admin-Tuning von te_mechanic |

Einen Platz, den te_staff nicht kennt (neuer als diese te_staff, Tippfehler), ersetzt es durch einen eigenen Punkt der Leiste,
mit einer Konsolenzeile je Werkzeug; ein Werkzeug verschwindet nie wegen seines Platzes. Ohne das Werkzeug (Resource
gestoppt, kein Recht) zeigt der Platz nichts und der Reiter sieht aus wie ohne. Der Hub übergeht `placement`. Ein
Klick auf ein platziertes Werkzeug wirkt wie sein Punkt in der Leiste: mit `page` im Menü, ohne schließt das Menü und
`open` läuft.

#### Eingebettete Seite { #admin-tools-page }

Ein Werkzeug mit `page` erscheint im Fenster von te_staff, statt ein zweites zu öffnen: te_staff lädt
`https://cfx-nui-<resource>/<page>?embed=te_staff&lang=<en|de>&tool=<resource>:<id>` in einen Rahmen, der seinen Inhaltsbereich füllt (etwa
1200 × 560 px bei 1280 × 720, bis etwa 2000 × 1100 px auf Ultrawide; die Seite für 900 × 450 px und mehr auslegen). Die
Datei muss in `files {}` des Manifests stehen. Werkzeuge ohne `page` und jedes Werkzeug im Hub oder in einer älteren
te_staff öffnen wie bisher über `open`, `open` muss also weiter funktionieren.

| Nachricht | Richtung | Bedeutung |
|---|---|---|
| `{ teAdmin = "ready" }` | Seite → Menü (`window.parent.postMessage(msg, "*")`) | die Seite ist geladen und hört zu; bis dahin bleibt der Rahmen unsichtbar, nach 10 s zeigt das Menü einen Fehler mit „Erneut versuchen“ (auch wenn die Resource nicht läuft) |
| `{ teAdmin = "init", host = "te_staff", lang, theme, scheme, tokens }` | Menü → Seite | Antwort auf `ready`: `lang` `en`/`de`, `theme` = das TE-UI-Theme des Menüs (`TEUI.theme(theme)`), `scheme` = Farbschema des Teammitglieds (`pure_black`, `dark`, `light`; TE UI selbst hat kein helles Schema, deshalb trägt `tokens` die Farben, die das Menü gerade zeigt: TE-UI-Variablen nach Namen, `{ ["--te-bg"] = "#f4f5f7", … }`. Eine TE-UI-Seite setzt sie nach `TEUI.theme(theme)` an ihrer Wurzel und nimmt nur Namen mit `--te-` und schlichte Werte) |
| `{ teAdmin = "theme", theme, scheme, tokens }`, `{ teAdmin = "locale", lang }` | Menü → Seite | Theme oder Sprache änderten sich, während die Seite zu sehen ist |
| `{ teAdmin = "close" }` | Seite → Menü | Escape in der Seite oder sie ist fertig (ein Teleport): das Menü schließt (Tasten im Rahmen erreichen das Menü nie) |
| `{ teAdmin = "hide" }`, `{ teAdmin = "show" }` | Seite → Menü | die Seite tritt kurz zur Seite (der Admin geht zu einer Stelle): das Menü verschwindet und gibt den Fokus ans Spiel, der Rahmen läuft mit seinem ungespeicherten Formular weiter; `show` holt das Menü auf dieser Seite mit Fokus zurück |
| `{ teAdmin = "refresh" }` | Menü → Seite | die Werkzeuge des Teammitglieds änderten sich, während die Seite zu sehen ist (Dienst, Rechte): neu laden, was sie zeigt, die Stufe kann jetzt anders sein |

- Der Rahmen lebt, solange sein Punkt gezeigt wird: ein anderer Punkt oder das Schließen des Menüs entfernt ihn, beim
  nächsten Öffnen lädt die Seite neu. Von sich aus versteckt das Menü eine gezeigte Seite nie; `hide`/`show` kommen nur
  von der Seite.
- Eingebettet (erkennbar an `embed=te_staff` in `location.search`; `window.parent !== window` taugt nicht, jede
  `ui_page` läuft in einem Rahmen der NUI des Spiels) zeichnet die Seite keinen Hintergrund-Schleier, keinen
  Fensterrahmen und keinen Schließen-Knopf, bleibt durchsichtig und ruft nie `SetNuiFocus`: den Fokus hält das Menü.
  Daten holt sie über die eigenen NUI-Callbacks (`fetch("https://<resource>/<callback>")` geht aus dem Rahmen, sein
  Ursprung ist die eigene Resource; den Namen aus `location.hostname` ohne `cfx-nui-` nehmen, `GetParentResourceName`
  ist dort unzuverlässig), nicht über `SendNUIMessage`, das nur die eigene `ui_page` erreicht. Die te_-Resources nennen
  ihren `embedOpen`: er liefert, was das eigene Fenster mit seiner Öffnen-Nachricht bekommt, und setzt die Oberfläche auf
  offen ohne `SetNuiFocus`, damit die übrigen Callbacks antworten; `embedClose` vor `close`. Ein späteres Öffnen des
  eigenen Fensters übernimmt, weil ein mit dem Menü geschlossener Rahmen nichts mehr meldet. `tool` nennt das
  Werkzeug, wenn eine Seite mehrere bedient (te_world: Editor und Bevölkerung).
- Größe: das Menü skaliert sich samt Rahmen mit dem Maßstab des Betreibers und schickt sein Theme mit `scale = 1`.
  Eingebettet die Wurzelschrift auf 16 px und `--te-px` auf einem Pixel halten (die te_-Seiten setzen `te-embedded` an
  `<html>`); sonst folgen die Breitenstufen von TE UI (15 px unter 1500 px, 18/21 px ab 2400 px) dem Rahmen und
  skalieren ein zweites Mal.
- Eigenes Fenster und eingebettete Seite sind eine Datei: `TEUI.ready()` nur im eigenen Fenster rufen (`if (!EMBED)`),
  eingebettet meldet sich die Seite stattdessen mit `ready` beim Menü.
- Weggehen und zurückkommen: `hide` posten, einen Callback erst antworten lassen, wenn der Admin fertig ist (ein
  NUI-Callback darf warten), die Antwort übernehmen, `show` posten.
- Jede Aktion der Seite prüft der Server genau wie in der eigenen Oberfläche (`TE.admin.allowed`): der Rahmen gibt der
  Seite kein eigenes Recht.
- Das Menü nimmt Nachrichten nur vom selbst erzeugten Rahmen und von `https://cfx-nui-<resource>` an und schickt nur an
  diesen Ursprung; eigene Nachrichten von te_staff lehnt es von jedem anderen `cfx-nui-`-Ursprung ab. te_bridge nimmt
  `page` nur als relativen `.html`-Pfad ohne Query und `..` an.
- Stoppt die Resource, entfernt te_bridge ihre Werkzeuge, te_staff den Punkt (wird er gezeigt: zurück zum Staff Center
  mit Hinweis) und nimmt ihn wieder auf, sobald sie sich beim nächsten Start anmeldet.
Sprache: `label` und `description` erscheinen in der Sprache des Einstiegs — `locale` von te_bridge beim Hub, `language`
von te_staff in dessen Menü — und auf Englisch, wenn diese Sprache fehlt.

### Fahrzeuge

| Export | |
|---|---|
| `isPlateTaken(plate, cb)` | `cb(true|false)`; `cb(nil, "failed")` oder `cb(nil, "busy")` darf nicht als frei gelesen werden |
| `getOwnedVehicles(characterId, cb)` | `cb({ { plate, model, type, status = "stored"|"out"|"impound", garage, place, impoundReason, position } })`; `place` (*seit 1.2.0*) = wo ein eingeparktes oder beschlagnahmtes Fahrzeug abzuholen ist, als Text für den Spieler, vom Garagen-Skript (Bereich `garage`, `describeVehicle`), `nil` ohne eines; `garage` ist dann die Garage, die das Skript aufgelöst hat |
| `addOwnedVehicle(src, data, cb)` | `data = { plate, props, model, type, garage, nickname }`, wird in der Garage abgestellt; `garage` landet in der Spalte, die das laufende Garagen-Skript liest (`garage_id`, `garage` oder `parking`), Name aus `pickGarage`; in `props` fehlende Farben (Metallic-Weiß, `VehicleLook.complete`) und Zustandswerte werden ergänzt, weil das Spiel ohne gespeicherte Farben bei jedem Erscheinen neue würfelt; `cb(ok)` |
| `storeVehicle(plate, cb)` | markiert es als eingeparkt und entfernt es aus der Welt; `cb(ok)` |
| `deleteOwnedVehicle(characterId, plate, cb)` | löscht die Zeile und entfernt das Fahrzeug aus der Welt; `cb(ok)` |
| `removeWorldVehicle(plate)` | entfernt gespawnte Fahrzeuge mit diesem Kennzeichen (braucht OneSync) |
| `getGarageNames(cb)` | Garagennamen, die in der Fahrzeugtabelle schon vorkommen, für eine Auswahl ohne Garagen-Skript: `cb({ column, names })`; `column` ist `nil`, wenn die Tabelle keine Garagen-Spalte hat |
| `getVehicleSchema()` | Namen der Fahrzeugtabelle für ein Skript, das sie selbst abfragt: `{ framework, table, owner, plate, props, stored, storedValue = 1, outValue = 0, impoundValue = 2, model?, hash?, garage?, type? }` (ESX `owned_vehicles`/`owner`/`vehicle`/`stored`, QBCore und Qbox `player_vehicles`/`citizenid`/`mods`/`state` plus `vehicle`/`hash` fürs Modell); `nil`, solange kein Framework erkannt ist. Namen quotiert einsetzen, Werte als Parameter. Fertige Schicht dafür: `server_script '@te_bridge/imports/vehicledb.lua'` mit `VehicleDb.sql()` und den Platzhaltern `{vehicles}`, `{props}`, `{stored}` (Beschreibung in der englischen Fassung). Für gespeicherte oder gespawnte Fahrzeug-Eigenschaften: `server_script '@te_bridge/imports/vehiclelook.lua'` (*seit 1.2.0*, `VehicleLook.complete`/`fillFromClient`/`valid`: fehlende Farben, Perleffekt, Felgenfarbe und Kennzeichen-Stil fest ergänzen, Werte eines Clients nur dort, wo nichts gespeichert ist; Beschreibung in der englischen Fassung). Für eigene Tabellen: `server_script '@te_bridge/imports/schema.lua'` (`TESchema`: jeder Schritt einzeln mit Fehlermeldung, vorhandene Spalte mit anderem Typ nur Warnung, nie umgetypt; Beschreibung in der englischen Fassung) |
| `getVehicleOwnerValues(src)` | Besitzer-Spalten eines neuen Fahrzeugs für den geladenen Charakter (ESX `{ owner }`, QBCore/Qbox `{ citizenid, license }`), `nil` ohne Charakter |

### Inventar

Der Integrations-Bereich `inventory`: zuerst qs-inventory (beantwortet auch die Export-Namen von ox_inventory
und qb-inventory), dann ox_inventory, qb-inventory, lj-inventory und ps-inventory, dann die Item-Funktionen des Frameworks.

`target` ist unten ein Spieler (Server-ID) oder ein Lager: sein Name, oder `{ name = , owner = Charakter-Kennung }` für ein
Fach eines persönlichen Lagers (seit 1.2.0).

| Export | |
|---|---|
| `getInventorySystem()` | `"qs-inventory"`, `"ox_inventory"`, `"qb-inventory"`, `"lj-inventory"`, `"ps-inventory"`, der Name des Frameworks oder `nil` |
| `addItem(target, item, amount, metadata)` | `ok, err`; auf QBCore muss ein Item, das sich nur durch Metadaten unterscheidet, `unique = true` haben: qb-inventory stapelt andere nach dem Namen und verwirft die Metadaten des neuen Stücks (te_bridge warnt einmal je Item, *seit 1.2.0*) |
| `removeItem(target, item, amount, metadata, slot)` | `ok, reason`; alles oder nichts: `false`, wenn weniger Stück da sind (`"not enough items"` bei einem Spieler, seit 1.2.0 auf jedem Inventar, auch dem eigenen des Frameworks). Aus einem Lager auch über mehrere Stapel |
| `getItemCount(target, item)` | Zahl; bei einem Lager `false, reason`, wenn es nicht lesbar ist (nie `0`) |
| `canCarryItem(target, item, amount, metadata)` | Boolean; bei einem Lager dazu ein Grund (Gewicht und Slots des Lagers) |
| `getItemLabel(item)` | Label oder `nil` (ox_inventory, qs-inventory) |
| `clearInventory(src)` | Boolean |
| `getItems()` | `{ [name] = { label, weight, stack, image } }`, der Item-Katalog, oder `nil`; `image` ist eine Adresse, die die NUI laden kann (`nui://ox_inventory/web/images/…`, `nui://qb-inventory/html/images/…`, `nui://qs-inventory/web/dist/images/…`), oder `nil` |
| `getInventory(src)` | `{ { slot, name, label, count, weight, metadata } }`, was der Spieler trägt, oder `nil` (ESX ohne ox_inventory: ohne `slot`) |
| `getInventoryFeatures()` | `{ stashes, contents, hooks, serverOnly }`: was das Inventar über Items hinaus kann; `contents` (seit 1.2.0) = Items eines Lagers lassen sich lesen, hinzufügen und entfernen; `serverOnly` (seit 1.2.0) = ein `serverOnly`-Lager bleibt für Clients wirklich zu: `true` mit ox_inventory und qb-inventory 2.x, `false` mit qb-inventory 1.x, lj-inventory, ps-inventory und qs-inventory, `nil`, wenn ein eigener Anbieter nichts dazu sagt (`guardsStashes`) |
| `registerStash({ name, label, slots, maxWeight, personal, groups, serverOnly })` | Boolean; `personal` = ein Fach je Charakter, `groups = { [job] = Mindestrang }` sperrt es auf Jobs (`nil` = alle). *Seit 1.2.0* `serverOnly = true`: nur `openStashForPlayer` öffnet es, nach deiner eigenen Prüfung (Hauslager, Beute); das Client-Event von `openStash` wird abgelehnt, ox_inventory lehnt jedes andere Öffnen über einen `openInventory`-Hook ab, qb-inventory 1.x, lj-inventory und ps-inventory bekommen es sofort wieder geschlossen. qs-inventory lässt einen Client ein Lager über eigene Events per Namen öffnen, das sieht te_bridge nicht. `false` ohne Lager. Fasst den Inhalt eines vorhandenen Lagers nie an |
| `clearStash(name)` | Boolean; leert jedes Fach des Lagers |
| `openStash(name)` (Client) | Boolean; öffnet ein registriertes Lager für den eigenen Spieler. ox_inventory prüft den Job selbst, bei jedem anderen Inventar prüft ihn die Bridge auf dem Server. Nicht für ein `serverOnly`-Lager |
| `registerInventoryHook(event, fn)` | Hook-ID oder `nil`, wenn das Inventar das Ereignis nicht hat (ox_inventory: `createItem`, `swapItems`, `openInventory` …; qb-inventory ab 2.1: `swapItems`, seit 1.2.0); fällt weg, wenn deine Resource stoppt |
| `getInventoryItems(target)` | `{ { slot, name, label, count, weight, metadata } }` (`weight` des Stapels; das Feld `slot` nutzen, nicht den Schlüssel), `{}` = leer, `false, reason`, wenn es nicht lesbar ist (bis 1.1.0 `nil`, der Grund kam nie an) |
| `setItemMetadata(target, slot, metadata)` | Boolean; Metadaten eines Fachs. Lager nur mit ox_inventory, Spieler mit jedem Inventar außer den Items des Frameworks |
| `getItemDefinition(name)` | die Item-Definition des Inventars; ohne eigene, etwa qb-inventory, der Eintrag aus `getItems` |
| `addStashItem(stash, item, amount, metadata)`, `removeStashItem(stash, item, amount, metadata, slot)` | `ok, reason`; dasselbe wie `addItem`/`removeItem` mit einem Lager |
| `setStashSlots(name, slots)` | Boolean; ändert die Slots eines schon geladenen Lagers |
| `createTemporaryStash({ label, slots, maxWeight, items = { { item, amount } } })` | Name eines temporären Lagers (Beute) oder `false, reason` (bis 1.1.0 `nil`); `unloadInventory(name)` entfernt es. Wie `serverOnly` nur vom Server zu öffnen (seit 1.2.0): mit `openStashForPlayer` |
| `openStashForPlayer(src, name)` | Boolean; öffnet ein Lager vom Server aus, ohne Job-Prüfung (die macht der Aufrufer); der einzige Weg in ein `serverOnly`-Lager |
| `closeInventory()` (Client) | Boolean; schließt das offene Inventar des eigenen Spielers. ox_inventory, seit 1.2.0 auch qb-inventory, lj-inventory, ps-inventory |
| `closeStashForPlayer(src, name)` | *seit 1.2.0*; schließt ein Lager für einen Spieler, der es offen hat, z. B. nachdem er seinen Schlüssel verloren hat: ein Inventar prüft das Recht nur beim Öffnen. `true` = er kommt nicht mehr heran (ox_inventory lehnt seine Bewegungen ab, bis `openStashForPlayer` ein `serverOnly`-Lager wieder öffnet, qb-inventory 2.x schließt es auf dem Server), `false` = nur sein Client konnte gebeten werden (qb-inventory 1.x, lj-inventory, ps-inventory, wenn der Client nicht binnen 3 s antwortet) oder das Inventar kann es nicht (qs-inventory). Kann warten: aus einem Thread oder Event aufrufen |
| `unloadInventory(id)` | wirft ein geladenes Inventar aus dem Speicher (ox_inventory); jedes andere Inventar entfernt damit nur temporäre Lager |
| `addVehicleItem(vehicle, item, amount, metadata)`, `getVehicleItemCount(vehicle, item)`, `removeVehicleItem(vehicle, item, amount)` | Kofferraum eines Fahrzeugs (Server-Entität); ox_inventory, qb-inventory 2.x |

**Lager je Inventar** (seit 1.2.0 bei allen gleich, davor ging der Inhalt nur mit ox_inventory):

| | ox_inventory | qb-inventory 2.x | qb-inventory 1.x, lj-inventory, ps-inventory | qs-inventory | Items des Frameworks |
|---|---|---|---|---|---|
| registrieren, öffnen, leeren | ja | ja | ja | ja | nein |
| auflisten, zählen, hinzufügen, entfernen, `canCarryItem` | ja | ja | ja, nicht solange ein Spieler es offen hat | ja | nein |
| persönliche Fächer | ja | ja | ja | ja | nein |
| Slots, temporäres Lager, Öffnen vom Server | ja | ja | ja | ja | nein |
| Metadaten eines Items im Lager | ja | nein | nein | nein | nein |
| Item-Hooks | alle von ox_inventory | `swapItems` (ab 2.1) | nein | nein | nein |
| Kofferraum eines Fahrzeugs | ja | ja | nein | nein | nein |
| geprüft an | Quelltext | Quelltext | Quelltext | Dokumentation (Quelltext geschlossen) | – |

- **Rückgaben über Resource-Grenzen.** Antwortet ein Export, verwirft FiveM alles ab dem ersten `nil`. Ein Export mit einem
  Grund beginnt deshalb mit `false`, nie mit `nil`: `false, reason`. Mit `if not value` prüfen, nicht mit `value == nil`,
  und eigene Exports genauso schreiben.
- **Gründe** neben `false`: `not_supported` (das Inventar gibt keinen Zugriff; eine Warnung in der Konsole nennt es und
  die Resource, die gefragt hat), `unknown_stash`, `owner_required`, `not_enough`, `no_space`, `too_heavy`, `unknown_item`,
  `open` (alte Inventare: ein Spieler hat es offen), `busy`, `changed`, `database`, `refused`; ox_inventory gibt auch eigene weiter.
- Für die Bridge gibt es ein Lager, sobald es registriert ist. Nach einem Neustart kommt sein Inhalt aus der Datenbank; der
  erste Aufruf wartet gegebenenfalls darauf, also aus einem Thread oder Ereignis aufrufen.
- **qb-inventory von Mai/Juni 2024** (die ersten Wochen von 2.0, ohne den Export `CreateInventory`) öffnet Lager, gibt aber keinen Zugriff
  auf ihren Inhalt: aktualisieren.
- **Alte Inventare** halten ein offenes Lager nur in ihrem eigenen Speicher: solange ein Spieler es offen hat, antworten Buchungen
  `false, "open"`. Außerdem schneiden sie einen Lagernamen am ersten `-` ab: Namen ohne Bindestrich nehmen.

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

### Config-Kanal { #config-channel }

Seit 1.2.0. Eine Resource hält Einstellungsblöcke (eine Liste von Garagen, Shops …), die das Panel **ohne Datei und
ohne Neustart** veröffentlicht. Ein Block = ein `(resource, name)`; eine Veröffentlichung = der ganze Block als
JSON-Snapshot mit eigener Revision. Über den Kanal gehen nur Daten, nie Code; jeden Wert prüft die Resource selbst.

| Export | Zweck |
|---|---|
| `getConfig(resource, name)` | → `data, revision`: der Block, der gilt, aus dem Cache von te_bridge. `data = false`, `revision = 0`: kein Panel-Wert, es gelten deine Dateien. `false, false, problem`, wenn die Game-DB ihn nicht liefern kann (behalte, was du hast). Aus einem Thread rufen |
| `reportConfig(resource, name, revision, ok, problem)` | was die Resource mit einer Revision gemacht hat: `ok = true` → das Panel zeigt sie als übernommen, mit `problem` als übernommen ohne die genannten Teile; `ok = false` → das Panel zeigt `problem`, die Resource behält ihre letzte gültige Revision. `problem`: ein Text oder eine Liste von Texten, das Panel zeigt je eine Zeile (zusammen 500 Zeichen, der Rest wird gezählt) |
| `publishFileConfig(resource, name, data)` | der Block, wie deine Dateien ihn festlegen (Tabelle oder JSON-Text, höchstens 4 MB), beim Start: das Panel zeigt ihn neben seinem eigenen Wert |
| `publishConfig(resource, name, data, author)` | eine neue Revision, die der Spielserver selbst schreibt, z. B. ein Admin, der im Spiel speichert (Vorlagen von te_hud): Snapshot, geltende Revision und Hinweis wie bei einer Veröffentlichung im Panel, nummeriert über der höchsten Revision in der Game-DB (das Panel nummeriert wiederum darüber); die letzten 20 Snapshots bleiben. → `revision` oder `false, problem`. Aus einem Thread rufen |

Das Panel zeigt auf seiner Seite *Live-Konfiguration* jeden Block, den es in diesen Tabellen findet, auch den einer
Resource ohne Panel-Modul: so ein Block wird dort als JSON bearbeitet, und Revisionen aus `publishConfig` stehen mit
ihrem `author` im Verlauf. Ein Formular, das vor einer neueren Revision geladen wurde, lehnt das Panel ab — eine im
Spiel gespeicherte Änderung wird nie unbemerkt überschrieben.

Das Event `te_bridge:configChanged(resource, name, revision)` (Server, lokal) kommt einmal je Änderung: Das Panel ruft
die signierte Route `/v1/config/changed`, wenn es den Server erreicht, und legt immer den Auftrag `config.changed` ins
Postfach der Game-DB (`te_bridge_actions`), das jeden Server binnen weniger Sekunden erreicht. Beide tragen denselben
Stempel; die Bridge meldet einmal. Alle 5 Minuten vergleicht te_bridge `te_config_active` mit seinem Cache und meldet
eine verpasste Änderung nach — keine Resource fragt ihre Einstellungen selbst ab.

Die Helfer in `imports/lib.lua` erledigen das alles:

```lua
-- Serverseite deiner Resource
TE.publishFileConfig('garages', Config.garages)
TE.onConfig('garages', function(data, revision)
    local garages = data and data.garages or Config.garages   -- nil = kein Panel-Wert, die Datei gilt
    local ok, problem = Garages.check(garages)
    if not ok then return false, problem end                  -- abgelehnt: letzte gültige Liste behalten
    Garages.rebuild(garages)                                  -- dann den Clients Bescheid geben (Event, nicht GlobalState)
end)
```

Die Exports antworten mit `false` statt einem `nil` am Anfang: Über Resource-Grenzen lässt FiveM alle Werte nach so
einem `nil` weg. `TE.onConfig` und `TE.publishConfig` machen daraus wieder `nil`.

`TE.onConfig(name, fn)` ruft `fn` beim Start, nach jeder Änderung und nach einem Neustart von te_bridge, immer nur
einmal gleichzeitig, und meldet das Ergebnis (`fn` gibt nichts oder `true` zurück = übernommen, `true, probleme` = ohne die ungültigen Teile übernommen, `false, problem` = abgelehnt).
`TE.publishConfig(name, data, author)` ruft `publishConfig` für die eigene Resource; `fn` läuft danach mit der
neuen Revision. Namen: Buchstaben,
Ziffern, `_`, `-`, `.`, höchstens 64 Zeichen.

Eine Resource mit eigener Einstellungstabelle (te_jobs, te_world: `*_settings` mit `file_value`/`panel_value`) nutzt nur
das Event: Das Panel schreibt ihre Tabelle und schickt den Hinweis für `(resource, 'settings')`, `revision` ist dann `0`.

Tabellen in der Game-DB (`te_bridge/sql/config.sql`, bei jedem Start angelegt): `te_config_snapshot` (Resource, Name,
Revision, Daten, SHA-256-`checksum`; das Panel behält die letzten 20), `te_config_active` (die Revision, die gilt — `0`
oder keine = die Datei — und `applied_revision`, `applied_at`, `problem` von der Resource), `te_config_file` (der
Dateistand). Einen Snapshot mit falscher Prüfsumme lehnt te_bridge ab. Wer in die Game-DB schreiben darf, kann so
Konfigurationen setzen — das gilt für die Einstellungstabellen und die Items schon heute.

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
| `inventory` | Server, die Inventar-Exports oben | — (nur Anbieter) | `ox_inventory` (Items, Lager, Hooks), `qb-inventory`, `lj-inventory`, `ps-inventory` (Items, Lager; qb-inventory ab 2.1 auch der Hook `swapItems`), `qs-inventory` (Items, Lager; seine Hooks `buyItem`/`swapItems` können nichts abbrechen, darum keine Hooks) | `framework` (Item-Funktionen von ESX/QBCore; keine Lager, keine Hooks) |
| `garage` | Server, `removeWorldVehicle(plate)` und Einparken aus dem Panel; `listGarages()` liefert die Garagen, in die ein Fahrzeug eines Spielers darf, `{ { name, label, type } }` (`type` = `car`, `boat` oder `air`), leer ohne ein Skript, das sie auflistet; `pickGarage(vehicleType, wanted?)` (*seit 1.2.0*) liefert die Garage für ein neues Fahrzeug `{ name, label, type, listed }`: `wanted` (deine Einstellung), außer sie nimmt einen anderen Typ auf, sonst eine zentrale öffentliche Garage, `nil`, wenn nichts bekannt ist | `plate` (groß, ohne Leerzeichen am Rand), liefert `true`, wenn ein Fahrzeug entfernt wurde | `te_garage` (räumt auch die eigene Nachverfolgung), `qb-garages`, `qbx_garages`, `esx_garage` (Liste ab Version 2); jedes listet seine öffentlichen Garagen | `world` (alle Fahrzeuge mit dem Kennzeichen, braucht OneSync; keine Liste) |
| `revive` | Server, `revivePlayer(playerId, { reason, bySrc })`; `getDownState(playerId)` liefert `nil`, solange der Spieler steht, sonst `downed`, `unconscious`, `cardiac_arrest` oder `dead`; `medicalHoldsVoice(playerId)` ist `true`, solange das Medizin-Skript den Spieler stumm hält | `playerId, options` | `esx_ambulancejob`, `qb-ambulancejob` | `native` (belebt an Ort und Stelle wieder). Zustand am Boden ohne Antwort des Anbieters: die Lebenspunkte des Peds (`dead` bei 0), *seit 1.2.0* auch die Metadaten `isdead`/`inlaststand` von QBCore und Qbox und die State-Bags `isDead`/`dead` |
| `log` | Server, `log(event, level, actor, data, options)`; `warn` und `error` stehen immer zusätzlich in der Server-Konsole (`[<resource>] error: <data.message>`, ohne Nachricht Ereignis und Schlüssel), mit oder ohne Log-Skript; `debug` und `info` gehen nur an das Log-Skript. `options.category` wählt den Discord-Webhook (der allgemeine Webhook nimmt Einträge ohne Team-Aktion erst ab der Einstellung `discordLog.minLevel`, Standard `warn`); `options.team = { category, target, actor, targetInfo }` kennzeichnet eine Team-Aktion, die zusätzlich im Panel gespeichert wird ([Discord-Log und Team-Aktionen](bridge.de.md#discord-log-und-team-aktionen)) | dieselben | `discord` (eingebaut, nur wenn gesetzt; Webhooks auch neben einem anderen Skript, außer `discordLog.alongside = false`) | keiner (`warn`/`error` landen trotzdem in der Konsole) |
| `logout` | Server, `logoutPlayer(playerId)`, zurück zur Charakterwahl; `false` ohne Skript | `playerId` | `ZSX_Multicharacter` | keiner |
| `immigration` | Server, siehe [Einreise](#einreise); ein Anbieter nur für das, was die Bridge erfragen muss | `officerId, targetId, note` (Einreisen), liefert `true` oder `false, Code` | — | `events` (die drei Exports, ohne Einreisen) |
| `multijob` | Server, `getMultijobs(identifier)` gibt die Liste des Skripts zurück oder `nil`, wenn kein Skript läuft oder es scheitert; `addMultijob(identifier, job, grade)`, `removeMultijob(identifier, job)`, `setMultijobGrade(identifier, job, grade)` geben die Antwort des Skripts zurück (`false` = abgelehnt), oder `false` und einen Grund, wenn kein Skript läuft oder es scheitert (bis 1.1.0 `nil`); `getMultijobLimit()` ist `nil`, wenn unbekannt. te_staff gibt die Job-Änderungen des Panels hierüber weiter | — (nur Anbieter) | `qbx_core` (Qbox: `AddPlayerToJob`/`RemovePlayerFromJob`, ein schon gehaltener Job wird abgelehnt, Limit = Convar `qbx:max_jobs_per_player`) | keiner |
| `society` | Server, Firmenkonten der Jobs: `addSocietyMoney(job, betrag, grund?)`, `removeSocietyMoney(job, betrag, grund?)` (`false`, wenn das Konto nicht reicht; `grund` = Text im Kontoauszug, bis 128 Zeichen, nur `te_banking` führt ihn, die anderen Skripte haben kein Feld dafür), `getSocietyMoney(job)` (`nil` = unbekannt) | `job, betrag` (Einzahlen) | `te_banking` (ein Firmenkonto je Job, *seit 1.2.0*), `Renewed-Banking`, `qb-management`, `esx_addonaccount` (`society_<job>`) | keiner (nichts gebucht, `false`) |
| `banking` | Server, das Bankkonto eines Charakters und der Geldfluss. Konto: `getBankingFeatures()` → `{ provider, accounts, accountNumber, transfer, transactions, pin, invoices = { provider, create, list, pay } }` (was die gewählten Skripte können; Apps zeigen nur diese Teile), `getBankAccounts(src)` → `{ { id, number, type = personal, label, balance } }` (das Bankgeld des Frameworks), `getBankAccountNumber(src)`, `findBankAccount(nummer)` → Server-ID des Besitzers (online), `bankTransfer(src, ziel, betrag, grund)` → `true` oder `false, warum` (`ziel` = Server-ID oder Kontonummer; der Empfänger muss online sein; `warum` = `amount`, `self`, `offline`, `funds`, `failed`, `no_character`, `no_framework`), `getBankTransactions(src, limit)` → `{ { id, direction = in\|out, amount, reason, counterpart, time } }` (Epoch-Sekunden, `nil` = das Skript führt keinen Verlauf), `checkBankPin(src, pin)` → `ok`, `wrong`, `default`, `locked` oder `nil` (keine PIN), `setBankPin(src, pin)`. Geldfluss: das lokale Server-Event `te_bridge:transaction(entry)`, `entry = { source, character, job, account = cash\|bank\|black, direction = in\|out, amount, reason, resource, staff, at }`; ein Bank-Skript meldet mit `reportTransaction({ source, account, direction, amount, reason, resource, staff })`. Genau eine Quelle zählt: die Geldereignisse des Frameworks für die Bank-Skripte und für `qb-core`/`esx`, nur `reportTransaction` für `events` | — (nur Anbieter, siehe unten) | `te_banking` (*seit 1.2.0*: eigene IBAN, Verlauf, PIN, Überweisung an jede IBAN, auch an Offline-Inhaber; von `auto` gefunden), `Renewed-Banking` (Kontonummer = Citizen-ID, Verlauf, schreibt Überweisungen in seinen Verlauf), `qb-banking` (Kontonummer = Citizen-ID, schreibt Überweisungen in seine Kontoauszüge; kein Export liest sie), `esx_banking` (schreibt Überweisungen in seinen Verlauf), `okokBanking` (nur Verlauf), `qb-core` (QBCore/Qbox, `QBCore:Server:OnMoneyChange`), `esx` (ESX Legacy, `esx:addAccountMoney`/`esx:removeAccountMoney`) — keiner bietet eine PIN als Export. `auto` findet nur `qb-core` (wenn die Resource `qb-core` läuft; Qbox stellt diesen Namen bereit); `esx`, `qb-core` mit `qbx_core` allein und die Bank-Skripte zählen jede Geldänderung des Frameworks und greifen nur, wenn die Einstellung sie nennt | `bridge` (Bankgeld des Frameworks; nur Geldänderungen über te_bridges eigene `addMoney`/`removeMoney`/`setMoney` zählen) |
| `billing` | Server, Rechnungen: `createInvoice({ target, sender, society, label, amount })` → Rechnungsnummer oder `false` (`target`/`sender` = Server-IDs, `sender` leer = der Server, `society` = Job, dessen Firmenkonto das Geld bekommt; bei te_banking braucht `sender` dann das Recht, dafür Rechnungen zu stellen, sonst `false`), `getInvoices(src)` → `{ { id, label, amount, sender, society, status, created } }` oder `nil`, `payInvoice(src, id)`; `getBankingFeatures().invoices` sagt, was davon geht | die bereinigte Tabelle (Senden) | `te_banking` (*seit 1.2.0*: senden, auflisten, bezahlen; fällig in 7 Tagen), `esx_billing` (nur Senden: Auflisten und Bezahlen sind dort Rückrufe des eigenen Clients; eine Rechnung ohne Absender und Firma wird abgelehnt, weil niemand sie bezahlen könnte) | keiner (nichts gesendet) |
| `weather` | Server, `getWeather(x, y)` (oder ein Vektor) → `{ weather, temperature, name, forecast, places, wind, heat, minute }` am Ort des Spielers; `weather` ist ein GTA-Wettertyp in Großbuchstaben, der Rest `nil` bzw. leer, wenn das Skript ihn nicht kennt; `nil` ohne Wetter-Skript. Die Wetter-App von te_phone nutzt ihn | `x, y`, gibt diese Tabelle zurück (nur `weather` nötig) | `te_weather`, `qb-weathersync` (`getWeatherState`; cd_easytime, vSync und Renewed-Weathersync dokumentieren keinen lesenden Export: `export:`) | keiner |
| `prices` | Server, *seit 1.2.0*: ein Katalog für alle Aufrufer. `getPrice(key)` → ganze Zahl ab 0 oder `nil` (kein Preis: eigenen nehmen oder die Leistung sperren), Schlüssel `<resource>:<posten>`, z. B. `te_banking:card`; `getItemPrice(item, context)` → Preis über 0 (auf Cent gerundet) oder `nil` (der Aufrufer behält seinen eigenen), `context = { resource, merchant, account, source }`, alles optional, nutzt te_sellshop; optional `seedPrices({ { key, price, label } })` reicht Startwerte an einen Anbieter mit `seed(entries, resource)`, der nur fehlende Schlüssel anlegt (Rückgabe: Anzahl übergeben, 0 ohne solchen Anbieter) | `price(key, context)`, gibt eine Zahl zurück | `te_economy` (*seit 1.2.0*; aus `<resource>:<name>` wird `<resource>.<name_in_snake_case>`, aus einem Item-Namen `items.<item>`), eigener Preiskatalog per `export:` | keiner (`nil`) |
| `admin` | Server, *seit 1.2.0*: wo Spieler die [Admin-Werkzeuge](#admin-tools) der Resources finden; `openAdminHub(src)` (Befehl `/teadmin`) | `src`, gibt `true` zurück, wenn ein Einstieg gezeigt wurde | `te_staff` (Punkte seiner unteren Leiste, die Seite eines Werkzeugs im Menü; nur für Spieler mit Staff-Session; kann ein Staff-Recht zählen lassen) | `hub` (eigene Liste von te_bridge in TE UI 5) |
| `whitelist` | Server, `whitelistChanged(discordId, whitelisted, reason, updatedBy)`: das Panel hat seine Sicherheits-Whitelist geändert, für Skripte mit eigener Kopie | dieselben (`whitelisted` als Boolean) | — | keiner (niemand wird benachrichtigt) |
| `persistence` | Server und Client, `deleteVehicle(vehicle)` (meldet dem Skript, dann löschen), `releaseVehicle(vehicle)` (nur melden) | `vehicle` | `AdvancedParking` | keiner |
| `notify` | Client, siehe [Meldungen an den Spieler](#meldungen-an-den-spieler) | die Meldungstabelle | `ox_lib`, `esx`, `qbcore` | keiner |
| `announce` | Client, `announce(data)`; Server `announce(ziel, data)`, `-1` = alle. Eine große Ansage eines HUD-Skripts | `{ title, text, duration }` (Millisekunden, Standard 20000) | — | `notify` (als Meldung) |
| `voice` | Server `setVoiceMuted(src, muted)`, `isVoiceMuted(src)` (`nil` = unbekannt); Client `setVoiceListenTarget(serverId)` (von der Position dieses Spielers hören, `false` = wieder die eigene), `getVoiceListenTarget()`. Nutzt te_staff beim Zuschauen (Spectate). Funk: Server `setRadioFrequency(src, channel, frequency)` setzt einen Spieler auf eine gesicherte Frequenz in einem Funkkanal (`false` nimmt sie weg), Client `setActiveRadioChannel(channel)` macht ihn zum Sprechkanal (`false` = der vorige); für Teamfunk (te_arena). Funkgerät, für ein Funk-Skript (te_radio) und eine Sprachanzeige (te_hud), Frequenzen als Text, `"0"` = keine: Server `setRadioRangeSecured(secured, from, to)`, `setRadioRangePermitted(src, permitted, from, to)`, `getRadioPermittedRanges(src)`; Client `setRadioEnabled(on)`, `setRadioChannelFrequency(channel, frequency)`, `selectRadioChannel(channel)`, `setRadioChannelMuted`/`isRadioChannelMuted(channel)`, `setRadioChannelVolume`/`getRadioChannelVolume(channel)` (0–1), `setRadioTalking(talking, channel)`, `getVoiceState()`. Die Ereignisse des Anbieters kommen als lokale Events `te_bridge:voice:ready`, `:plugin`, `:range`, `:talking`, `:micMuted`, `:megaphone`, `:radioEnabled`, `:radioChannel`, `:radioFrequency`, `:radioTalking`, `:radioReceiving`, `:radioVolume`, `:radioMuted` (Client) und `te_bridge:voice:radioFrequency(src, channel, frequency)` (Server). Telefonate, für ein Handy-Skript (te_phone): Server `setPhoneCall(a, b, on, oldEffect)`, `setPhoneSpeaker(src, on)`, `setPhoneMuted(src, muted)`; Client `isPlayerTalking(serverId)` (`nil` = unbekannt). *Seit 1.2.0:* `getVoiceFeatures()` (beide Seiten) sagt, was das laufende Voice-Skript kann, `plugin` hat einen festen Wortschatz, und ein Anbieter muss nichts mehr Pflicht haben; siehe [Voice-Skripte](#voice) | — (nur Anbieter) | `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip` (*seit 1.2.0*; `auto` probiert sie in dieser Reihenfolge) | keiner (nichts passiert) |
| `fuel` | Client, `setFuel(vehicle, level)` | `vehicle, level` (0–100) | `ox_fuel`, `LegacyFuel`, `cdn-fuel`, `ps-fuel`, `lc_fuel`, `okokGasStation`, `Renewed-Fuel` | `native` (`SetVehicleFuelLevel`) |
| `repair` | Client, `repairVehicle(vehicle)`, behält den Tankstand | `vehicle` | — | `native` (`SetVehicleFixed` und die Zustandswerte) |
| `keys` | Client, `giveKeys(vehicle)` für den eigenen Spieler; Server, `secureVehicle(netId, owner?)` stellt ein Fahrzeug unter den Schlüsselschutz (owner = Charakter-Kennung oder `job:<name>`, ohne = niemand hat einen Schlüssel), `removeKeys(netId, characterId)` nimmt einen Schlüssel weg, beide `false`, wenn das Schlüssel-Skript es nicht kann; `hasKey(netId, characterId)` (seit 1.2.0) fragt das Schlüssel-Skript: `true`/`false`, `nil`, wenn es das nicht weiß | `vehicle, plate, model` | `te_garage` (auch die Server-Funktionen), `qb-vehiclekeys`, `wasabi_carlock`, `qs-vehiclekeys`, `MrNewbVehicleKeys`, `Renewed-Vehiclekeys`, `cd_garage` | keiner |
| `clothing` | Client, `openClothing()` öffnet das volle Menü des Skripts (bei `esx_skin` und `qb-clothing` den ganzen Charakter-Editor); `openOutfitMenu()` nur Kleidung, für Umkleiden (`esx_skin`: eingeschränktes speicherndes Menü mit den Kleidungsteilen, `qb-clothing`: gespeicherte Outfits, `crm-appearance`: sein Laden-Menü; ein `export:`/`event:`-Anbieter öffnet sein normales Menü); beide `false` ohne Skript | keine | `crm-appearance`, `qb-clothing`, `esx_skin` | keiner |
| `needs` | Client, `fillNeeds()` füllt Hunger und Durst; `getNeed(name)` (0–100, `nil` = unbekannt, aus einem Zwischenspeicher) und `setNeed(name, prozent)` für `hunger` und `thirst`; lokales Client-Event `te_bridge:needsChanged(changes)`, eine Tabelle je Meldung des Frameworks mit allen Needs, die sich um mindestens 0,5 Punkte geändert haben (0 und 100 immer), z. B. `{ hunger = 87.5 }` — darauf hören statt `getNeed` in einer Schleife zu rufen (te_staff hält beide im Dienst fest, te_hud zeigt sie). Wer darauf mit `setNeed` antwortet, braucht Abstand und Drossel: das Framework meldet das Setzen als Änderung zurück | keine (`export:`/`event:` ersetzen nur das Füllen) | `esx_status`, `qb-smallresources` | keiner |
| `invincible` | Client, `setInvincible(enabled)`, für Medizin-Skripte mit eigenen Verletzungen | `enabled` | — | keiner |
| `target` | Client, `addTargetPoint(key, coords, options)`, `removeTargetPoint(key)`, `removeTargetPoints(prefix)`. `options = { { name, icon, label, distance, canInteract, onSelect } }`. Die Bridge blendet eine Option aus, solange ihr `canInteract` `false` oder (*seit 1.2.0*) `nil` liefert und solange der eigene Spieler am Boden liegt, außer die Option sagt `whenDown = true` (*seit 1.2.0*). Sie stellt ein unsichtbares Objekt an den Punkt und gibt es dem Target-Skript; Schlüssel gehören deiner Resource, ihre Punkte fallen weg, wenn sie stoppt. Dazu `addTargetEntity(entity, options)`/`removeTargetEntity(entity)` für eine Entität (*seit 1.2.0* dürfen mehrere Resources Optionen an dieselbe Entität hängen: das Target-Skript zeigt alle, erneutes Hinzufügen ersetzt nur deine eigenen, Entfernen oder das Stoppen deiner Resource lässt die der anderen stehen; der Rückfall mit Tasten-Hinweis bietet erlaubte Optionen mit `canInteract` vor denen ohne an), `addTargetModels(key, models, options)`/`removeTargetModels(key)` für jeden Ped, jedes Objekt oder Fahrzeug dieser Modelle und `addTargetVehicles(key, options)`/`removeTargetVehicles(key)` für jedes Fahrzeug (Option `bones`, z. B. `{ "boot" }`: nur am nächsten dieser Knochen, mit ox_target und mit dem Tasten-Hinweis; qb-target bietet sie rundum an); sitzt der Spieler in einem Fahrzeug, bietet der Tasten-Hinweis Optionen an Fahrzeugen, auch am eigenen, nur mit `inVehicle = true` an (Punkte, Peds und Objekte bleiben, für Schalter zum Vorfahren); dort bekommen `canInteract(entity)` und `onSelect(entity)` die Entität. Nur lesend für Werkzeuge (Ferntests, Fehlersuche), *seit 1.2.0*: `listTargets(coords?, radius?)` → alles hier Registrierte im Umkreis `radius` (Standard 10 m) um `coords` (Standard der eigene Ped), das Nächste zuerst, `{ { kind = point\|entity\|models\|vehicles, owner, key, entity, coords, distance, options = { { index, name, label, icon, distance, measured, canInteract, onSelect } } } }` (`distance` = Reichweite, `measured` = jetziger Abstand der Option; Modelle und Fahrzeuge: die nächste passende Entität); `canInteract(entity)` und danach `onSelect(entity)` einer Option aufzurufen tut, was ein Klick im Target-Skript tut | — (nur Anbieter: `addEntity(entity, options)`, `removeEntity(entity)`) | `ox_target`, `qb-target` | `prompt` (Tasten-Hinweis `[E] …` über den Bereich `textui` innerhalb von `distance`, gemessen zum nächsten Knochen aus `bones`, sonst zur Außenseite eines großen bzw. zur Mitte eines kleinen Modells, nie durch eine Wand; zuerst kommt die nächste Stelle mit allem, was dort registriert ist (Punkte, Entitäten, Modelle aller Resources im Umkreis von 0,75 m), dann die übrigen Stellen in Reichweite, damit keine Option hinter einer anderen verschwindet; eine Option mit `first = true` führt ihre Stelle an; verborgen und ohne Wirkung, solange ein Fenster den NUI-Fokus hat oder das Pausenmenü offen ist; mehrere erlaubte Optionen: die erste genannt, E öffnet ein Menü über den Bereich `menu`). *Seit 1.2.0* kann die Einstellung `interaction` (`auto`, `target`, `prompt`; Panel > `Config.interaction`, veröffentlicht als `GlobalState.teInteraction`) den Hinweis erzwingen, während ein Target-Skript läuft; sie wirkt sofort ([Interaktion](bridge.de.md#interaction)) |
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
`onResourceStop` nachgeführt. Die Liste steht in der Health-Antwort (`resources: [{ name, version, bridgeMin, compatible, folder }]`,
`bridgeMin` und `compatible` nur bei einer Resource mit dem Manifest-Eintrag `te_bridge_min`, [Versionen](#versions);
`folder` *seit 1.2.0* = Pfad der Resource unter dem `resources`-Ordner des Servers, z. B. `[te]/te_garage`, fehlt bei
einer Resource außerhalb davon; daran findet das Panel den Ordner eines Updates mit einem Klick) und
geht nach einer Änderung über die Ereignis-Warteschlange an das Panel (`POST /api/fivem/server/resources`,
gebündelt 15 Sekunden nach dem letzten Start oder Stopp, außerdem einmal nach dem Start der Bridge). Nach
dieser Liste wählt das Panel die Profile der [Schema-Zuordnung](game-database.de.md#welche-profile-gelten).

### Meldungen an den Spieler

`notify` zeigt einem Spieler eine kurze Meldung, auf dem Server als `notify(src, data)`, auf dem Client
als `notify(data)`. `data = { title, text, kind, duration }`; `kind` ist `success`, `error`, `warning`
oder `info`, `duration` in Millisekunden. Der Server schickt die Meldung an den Client des Spielers,
der sie mit dem Anbieter des Bereichs `notify` zeigt. te_staff schickt alle seine Meldungen so.

Nach jeder Meldung löst der Client das lokale Event `te_bridge:notified(data, shown)` aus (seit 1.2.0): die bereinigte
Meldung und ob ein Anbieter sie angenommen hat. Für Skripte, die mitschreiben oder testen, was ein Spieler gesehen
hat; es ändert nichts.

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

### Voice-Skripte { #voice }

*Seit 1.2.0.* Vier Voice-Skripte sind eingebaut. Unter `auto` gewinnt das erste, das läuft: `yaca-voice` →
`saltychat` → `pma-voice` → `mumble-voip` (Ordner `mumble-voip` oder `mumble-voip-fivem`; es tritt zurück, solange
`pma-voice` läuft, weil pma-voice diesen Namen bereitstellt). Fest wählen mit `integrations.voice = "<name>"`. Einen
Rückfall gibt es nicht: ohne Voice-Skript liefert jeder Export `false` oder `nil`.

`getVoiceFeatures()` (Client und Server) → `{ provider, mute, listen, teamRadio, radioDevice, secureRanges, channels,
channelMute, volume, radioTalk, talking, state, phone, phoneSpeaker, phoneMute, phoneOldEffect, pluginState, events }`.
`listen` ist `"target"` oder `false`; `secureRanges` ist `"voice"` (das Voice-Skript setzt sie durch), `"bridge"`
(te_bridge entfernt einen Spieler ohne Freigabe gleich nach dem Beitritt und alle ohne Freigabe, sobald ein Bereich gesichert wird) oder `false` (nur für
`getRadioPermittedRanges` gemerkt); `channels` ist die Zahl gleichzeitig verbundener Funkkanäle (`nil` = keine
Grenze); `volume` ist `"channel"`, `"global"` oder `false`; `pluginState` ist `true`, wenn das Skript ein Client-Plugin hat
(TeamSpeak: yaca-voice, SaltyChat), dessen Verbindung `plugin` meldet, nur dann zeigt eine Sprachanzeige einen Hinweis
„nicht verbunden“; `events` ist `{ [name] = true }` für jedes Client-Event
`te_bridge:voice:<name>`, das das Skript auslöst. Ohne Voice-Skript ist `provider` `nil` und jede Angabe `false`.
Resources lesen es, um einen Hinweis statt eines kaputten Knopfs zu zeigen.

`plugin` (Event und `getVoiceState().plugin`) nutzt immer diese Wörter: `IN_INGAME_CHANNEL` (Sprache geht),
`IN_EXCLUDED_CHANNEL`, `CONNECTED` (verbunden, falscher Kanal), `NOT_CONNECTED`, `OUTDATED_VERSION`, `WRONG_TS_SERVER`.

✓ = unterstützt · ◐ = teilweise · — = nicht unterstützt (der Export liefert `false`/`nil`)

| | yaca-voice | SaltyChat | pma-voice | mumble-voip |
|---|---|---|---|---|
| Version | 3.3.2 – 3.6.1 | 1.2.4 | ab v7.0.0 | 1.5.5 |
| Stumm (`setVoiceMuted`) | ✓ | — (sein einziger Weg macht auch taub) | ✓ Mumble-Natives, State Bag `muted` | — |
| Von einem Spieler aus hören (`setVoiceListenTarget`) | ✓ | — | — (pma-voices eigener Zuhör-Modus hört beim Zuschauen alle) | — |
| Teamfunk (`setRadioFrequency`) | ✓ | ◐ auf dem Primärkanal | ◐ ersetzt den einen Kanal für das Spiel | ◐ ersetzt den einen Kanal |
| Funkkanäle gleichzeitig | beliebig | 2 (gewählter = primär, letzter andere = sekundär) | 1 (gewählter) | 1 (gewählter) |
| Kanalnamen | Frequenz | `te_<frequenz>` | Frequenz als Zahl | Frequenz × 1000 (`911.5` → `911500`) |
| Gesicherte Bereiche | ✓ Voice-Skript | ◐ te_bridge | ◐ te_bridge | — |
| Stumm je Kanal | ✓ | — | — | — |
| Lautstärke | je Kanal | eine für den Funk | eine für den Funk | — |
| Funken per Skript (`setRadioTalking`) | ✓ | ◐ primär/sekundär | ◐ gewählter Kanal | — |
| Anrufe (`setPhoneCall`) | ✓ auch Alt-Telefon-Klang | ✓ | ✓ | ✓ |
| Lautsprecher, Stumm im Anruf | ✓ | — | — | — |
| `isPlayerTalking` | ✓ | ✓ | ✓ | ✓ |
| Events | alle | ready, plugin, range, talking, micMuted, megaphone, radioEnabled, radioChannel, radioFrequency, radioTalking | ready, plugin, range, radioEnabled, radioChannel, radioFrequency, radioTalking, radioReceiving, radioVolume | ready, plugin, radioEnabled, radioChannel, radioFrequency |

SaltyChat braucht auf jedem Client TeamSpeak 3 mit seinem Plugin. Sein `SetPhoneSpeaker` wirkt in 1.2.4 nicht, darum
gilt der Lautsprecher als nicht unterstützt. yaca-voice 3.6 bringt „Ghosting“ für Zuschauer; te_bridge nutzt es nicht.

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
| `framework` | `getCharacter`, `getSourceByCharacterId`, `getLoadedSources`, `getJob`, `setJob`, `jobExists`, `getJobs`, `accounts`, `getMoney`, `addMoney`, `removeMoney`, `setMoney`, `vehicles`, `vehicleOwnerValues` (siehe die Adapter in `server/framework/`) | `inventory`, `registerItems`, `registeredItems`, `jobMembers`, `saveJob`, `deleteJob`, `getGang`, `removeOfflineMoney` |
| `inventory` | `addItem`, `removeItem`, `getItemCount` | `canCarryItem`, `getItemLabel`, `clearInventory`, `getItems`, `getInventory`; Lager `registerStash(stash)`, `openStash(name)` (Client), `clearStash(name)`, `openStashFor(src, stash, owner)` (Inventare, die auf dem Server öffnen); Hooks `registerHook(event, fn)`, `removeHook(id)`, `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)`; Lager-Inhalt `addStashItem`, `removeStashItem`, `canCarryStashItem` (je `ok, reason`), `stashContents()`, `setStashSlots`, `createTemporaryStash`, `forceOpenStash(src, name)` |
| `notify` | `show(data)` | |
| `fuel` | `set(vehicle, level)` | |
| `repair` | `repair(vehicle)` | |
| `keys` | `give(vehicle, plate, model)` (Client) | `secure(netId, owner)`, `removeKeys(netId, characterId)`, `hasKey(netId, characterId)` (Server) |
| `persistence` | `release(vehicle)` | |
| `garage` | `removeWorldVehicle(plate)` | `listGarages()`, `describeVehicle(vehicle)` (*seit 1.2.0*: `vehicle` = `{ plate, type, status = "stored"\|"impound", garage, legacyGarage, legacyJob, impoundGarage }` mit den rohen Spalten, liefert `{ garage?, place }` oder `nil`, für `getOwnedVehicles`), `garageColumn` (Text: Spalte der Fahrzeugtabelle, aus der dein Skript die Garage liest) |
| `revive` | `revive(playerId, options)` | `downState(playerId)`, `holdsVoice(playerId)` |
| `announce` | `show(data)` | |
| `voice` | — (*seit 1.2.0*; vorher `setMuted`, `isMuted`) | `setMuted(src, muted)`, `isMuted(src)`, `setListenTarget(serverId)`, `getListenTarget()`, `setRadio(src, channel, frequency, previous)`, `setActiveRadio(channel)` (Client); Funkgerät: `secureRange(secured, from, to)`, `permitRange(src, permitted, from, to)`, `permittedRanges(src)` (Server), `enableRadio(on)`, `setFrequency(channel, frequency)`, `selectChannel(channel)`, `muteChannel(channel, muted)`, `isChannelMuted(channel)`, `setVolume(channel, volume)`, `getVolume(channel)`, `radioTalking(talking, channel)`, `state()` (Client); Telefonate: `phoneCall(a, b, on, oldEffect)`, `phoneSpeaker(src, on)`, `phoneMute(src, muted)` (Server), `isTalking(serverId)` (Client); eine Tabelle `features` korrigiert, was `getVoiceFeatures()` aus den Funktionen ableitet (Schlüssel wie dort, `events` = Liste der Event-Namen) |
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
| `prices` | `price(key, context)` | `seed(entries, resource)` |
| `admin` | `open(src)` | `hasRight(src, right)`, `hasTool(src, key)` |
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
`TOO_MANY_REQUESTS` (`429`). Die Ereignis-Warteschlange von te_bridge behält eine Meldung bei `401` und
`FORBIDDEN` (Einrichtungsfragen).

Jeder eingerichtete Server darf das Panel aufrufen. Routen für Rechte und Einstellungen (Gruppen, Rang,
Verbindungsprüfung, Wartung, Banns und Verwarnungen, Team-Aktionen) antworten jedem Server; Routen für
Spielerdaten (Beitritte, Spielerliste, Positionen, Charaktere, Dienst, Reports, Anti-Cheat-Ereignisse)
antworten einem anderen Server als dem Hauptserver mit `204` und behalten nichts, seine Warteschlange zählt die
Meldung als zugestellt ([Server](servers.de.md#mehrere-server)). Panels vor dieser Änderung antworteten
`403 NOT_MAIN_SERVER`; te_bridge verwirft so eine Meldung still.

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
`grade`, `active`, `limit`), `/v1/jobs/online` (`{ characters = [ { id, job, grade } ] }`: Online-Charaktere mit
ihrem Live-Job, für die Mitgliederzahlen im Panel) und `/v1/ui/theme` (das Panel hat das [UI-Theme](#ui-theme)
geändert: die Bridge antwortet `{ ok = true }` und holt `GET /api/fivem/server/ui-theme` neu) sowie
`/v1/config/changed` (`resource`, `name`, `stamp`: ein Block des [Config-Kanals](#config-channel) hat sich geändert,
Antwort `{ success = true }`, `400` bei ungültigem Namen) beantwortet die Bridge selbst. `/v1/apps/mail/address`
(`address`) und `/v1/apps/mail/send` (`sender`, `to`, `subject`, `message`, `key`; *seit 1.2.0*) reicht sie an te_apps weiter: Mail von
einem Programm außerhalb des Spiels, das den Schlüssel des Servers hat, `403`, solange `Mail.api.enabled` von te_apps
aus ist, `503`, solange te_apps nicht läuft. *Seit 1.2.0* fragt die Bridge te_jobs
(`/v1/jobs/save`, `delete`, `settings`, `point`, `point/delete`, `faction-ban/set`, `faction-ban/remove`) und te_world
(`/v1/world/save`, `/v1/world/delete`) selbst und beantwortet `/v1/stash/remove-item` und
`/v1/security/whitelist/update`; keine davon braucht te_staff. `/v1/player/kick`, `/v1/player/relog` und
`/v1/server/message` gehen an te_staff, solange es läuft, sonst erledigt sie die Bridge. Alle anderen sind Funktionen
von te_staff und antworten mit `503`, solange es nicht läuft. Eine fachliche Ablehnung
(Job-Plätze voll, Inventar voll) kommt als `409`, damit das Panel sie von einem nicht erreichbaren
Server unterscheiden kann.

## Aufbau der Resource

| Ordner | Inhalt |
|---|---|
| `config/` | `config.default.lua` und die `config.lua` des Betreibers ([Einstellungen](bridge.de.md#einstellungen)) |
| `shared/` | Lader der Einstellungen (Export `loadConfig(resource, folder[, whole])`: `config.default.lua` + `config.lua` des Betreibers; Listen, leere Tabellen und die in `whole` genannten Maps ersetzt die Betreiber-Datei ganz, sonst Schlüssel für Schlüssel), die Warnung vor replizierten Geheimnissen und das UI-Theme (Standardwerte, Prüfung, Zusammenführung) |
| `integrations/` | `registry.lua` (das eine Register) und je Bereich eine Datei in `areas/` |
| `custom/` | eigene Anbieter des Betreibers |
| `server/core/` | ConVars, Protokoll, HTTP mit Signatur, SHA-256/HMAC, Datenbank, eigene Tabellen, Postfach, Ereignis-Warteschlange |
| `server/framework/` | Erkennung und die Adapter für ESX, QBCore und Qbox, Format der Charakter-Kennung |
| `server/api/` | die framework-neutralen Exports: Spieler, Fahrzeuge, Inventar |
| `server/panel/` | Abfragen und Meldungen ans Panel, je Bereich eine Datei mit ihren Exports; `uitheme.lua` veröffentlicht das UI-Theme |
| `server/routes/` | die Routen, die das Panel ruft: von der Bridge beantwortet (`bridge.lua`, `stash.lua`, `players.lua`), an te_jobs und te_world (`scripts.lua`), te_apps (`apps.lua`) oder te_staff (`staff.lua`) weitergereicht |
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
