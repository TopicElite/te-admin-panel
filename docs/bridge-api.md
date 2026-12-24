# Bridge interface

What a script or a second implementation needs to talk to `te_bridge`: the exports for other
resources, how requests between panel and bridge are signed, and how the bridge answers the panel.
Installing and configuring the bridge on a game server is described in [te_bridge](bridge.md).

## Versions { #versions }

The `version` in the manifest of te_bridge is the version of this interface, following SemVer: **MAJOR** when an
export, helper of `imports/lib.lua`, event, area or field is removed or changes its meaning (`imports/lib.lua` is
loaded from te_bridge at run time, so it is part of the interface); **MINOR** for a new export, helper, area,
provider or field; **PATCH** for a fix. Everything on this page exists **since 1.0.0** unless its row says
*since x.y.z*.

A resource names the oldest te_bridge it works with in its own manifest, next to the dependency (FiveM has no
version condition in `dependency`):

```lua
dependency 'te_bridge'
te_bridge_min '1.1.0'
```

te_bridge checks this entry at every start of a resource (also for those running before it) and, when it is newer
than itself, prints **one** line, e.g. `[te_bridge] te_garage 1.3.0 needs te_bridge >= 1.1.0, this is 1.0.1 — update
te_bridge`. The resource keeps running. The same shows up in `te_bridge integrations` and in the health answer
(`resources[].bridgeMin`, `resources[].compatible`), from where the panel shows it under **Detected in game**.
Between two releases the repository carries the next version with `-SNAPSHOT` (`1.2.0-SNAPSHOT`, a development
state); a release carries its own version, `0.x` releases included. For this check a pre-release of te_bridge counts
as its release number: `1.2.0-SNAPSHOT` and `1.2.0-rc.1` meet `te_bridge_min '1.2.0'` (they already have its
exports, and the resources of the same state name it), `1.1.5-SNAPSHOT` does not. An unreadable version on either side
gives no verdict (`compatible` empty, no line). When te_bridge runs an older state than its folder (folder replaced, te_bridge not restarted),
`imports/lib.lua` prints the same line in the console of the resource.

| Export / helper | Side | Since | Returns |
|---|---|---|---|
| `version()` | both | 1.1.0 | the version of the running te_bridge, e.g. `"1.1.0"` |
| `replayAt(occurredAtMs, name, ...)` | server | 1.2.0 | runs the export `name` like a direct call, a report it queues for the panel carrying `occurredAtMs`; only for `imports/lib.lua` ([calls across a restart](#restart)) |
| `TE.bridge`, `TE.bridgeReady()`, `TE.BRIDGE_CALLS` | both | 1.2.0 | `exports.te_bridge` with the [restart handling](#restart); `true` while te_bridge runs on this side; the class of every export |
| `getUpdates()` | server | 1.1.0 | newer releases of the running te_ resources ([update notice](bridge.md#updates)): `{ { name, running, latest, url, bridgeMin } }`, empty while none are known |
| `TE.bridgeVersion()`, `TE.bridgeAtLeast(min)` | both | 1.1.0 | the version of the running te_bridge (`nil` while it does not run); `true` when it meets `min` as above (`1.1.0-SNAPSHOT` meets `1.1.0`; always when its own version is unreadable) |
| `TE.parseVersion(text)`, `TE.compareVersions(a, b)`, `TE.isDevelopmentVersion(text)`, `TE.bridgeMeets(version, min)` | both | 1.1.0 | `MAJOR.MINOR.PATCH` (leading `v`, a pre-release such as `-rc.1` and build metadata `+…` allowed) → `{ 1, 2, 3, pre }`; `-1`, `0` or `1` after Semantic Versioning 2.0 (`1.2.0-SNAPSHOT < 1.2.0-rc.1 < 1.2.0 < 1.2.1-SNAPSHOT`, build metadata does not count), `nil` when one is unreadable; `true` for `-SNAPSHOT` and unreadable versions (not for `0.x` releases); `true`/`false` for a te_bridge version against a `te_bridge_min`, its pre-release counted as its release number, `nil` when one is unreadable |

The entry is required: the CI of both repositories and their release workflows fail for a resource that uses
te_bridge (a `te_bridge` dependency, a file loaded from `@te_bridge/`, or a call through `exports.te_bridge`) without
a `te_bridge_min 'X.Y.Z'` (`scripts/ci/check-bridge-min.sh`).

A script that uses something newer than its `te_bridge_min` only where it is there can ask first:

```lua
if TE.bridgeAtLeast("1.1.0") then
    local updates = exports.te_bridge:getUpdates()
end
```

### Files an update keeps { #update-keep }

*Since 1.2.0 of the panel.* A one-click update in the panel never overwrites the operator's files: `config.lua` and
`config/config.lua`, every `*.local.lua`, the operator's providers in te_bridge `custom/` and what the panel generates.
A resource names further such files itself, as globs relative to its folder (`*` within a folder name, `**` across
folders):

```lua
te_update_keep { 'config/garages.lua', 'data/*.json' }
```

The panel reads the entry from the manifest of the **new** release. A glob that is absolute, contains `..` or a
backslash, or covers the whole resource is ignored; `scripts/ci/check-update-keep.sh` finds such a glob in the CI of both
repositories.

## Exports

All functions return `nil`/`false` when no framework runs or the player has no character loaded. Call
them like any export: `exports.te_bridge:getCharacterId(source)`.

### Players

| Export | Returns |
|---|---|
| `getFramework()` | `"esx"`, `"qbcore"`, `"qbox"` or `nil` |
| `getCharacter(src)` | `{ id, slot, firstName, lastName, name }` |
| `getCharacterId(src)` / `getCharacterName(src)` | id / full name |
| `getCharacterNames(ids)` | *since 1.2.0*: `{ [characterId] = name }` for a list of character ids, offline characters included; one query, at most 500 ids. An id without a character or name is missing, `nil` = the database does not answer |
| `getPlaytime(src)` | play time of the character in minutes, `nil` when the framework keeps none (ESX `getPlayTime()`; QBCore/Qbox only the metadata `playtime` of a script that writes it) |
| `getSourceByCharacterId(id)` | server id of the loaded character |
| `getCharacterSources()` | server ids of all players with a loaded character |
| `getJob(src)` | `{ name, label, grade, gradeLabel, gradeName, boss, onDuty }` (`onDuty` from the framework job, `true` where it has no duty flag) |
| `getGang(src)` | *since 1.2.0*: `{ name, label, grade, gradeLabel, boss }` of the QBCore/Qbox gang, `nil` without one (`none`) and always on ESX, which has no gangs |
| `setJob(src, name, grade)` | `ok, err` |
| `jobExists(name, grade)` | boolean |
| `getJobs()` | `{ { name, label, whitelisted?, type?, grades = { { grade, name, label, salary, boss? } } } }`, grades sorted |
| `getJobMembers(name)` | `{ [grade] = count }` of all characters with the job, offline included (`nil` = unknown). Online characters count with their live job and are left out of the database count (ESX and QBCore save the job late); Qbox counts `player_groups`, which it writes at once |
| `getJobEmployees(name)` | `{ { id, name, grade } }` of all characters with the job, offline included (`id` = character id, at most 500; `nil` = unknown) |
| `setDuty(src, on)` | sets the duty flag of the player's current job (ESX Legacy `job.onDuty`, QBCore/Qbox `SetJobDuty`); `true` when set |
| `saveJob(def, map)` | `true` or `{ error = reason }`. For a job creator (te_jobs): `def = { name, label, whitelisted, type, grades = { { grade, name, label, salary, boss } } }`, grades from 0; `map = { [old grade] = new grade }` moves the members in the same step (database and online). ESX: tables `jobs`/`job_grades` + `ESX.RefreshJobs()`; QBCore: `AddJob`/`UpdateJob` (until qb-core restarts); Qbox: `CreateJobs` (until qbx_core restarts) |
| `deleteJob(name)` | `true` or `{ error = reason }`; the caller checks first that nobody has the job |
| `registerUsableItem(item, fn)` | `true` when the framework took it: `fn(src)` runs when a player uses the item (ESX `RegisterUsableItem`, QBCore/Qbox `CreateUseableItem`) |
| `getMoney(src)` | `{ cash, bank, black }` (missing account = `nil`) |
| `addMoney(src, account, amount, reason?)`, `removeMoney`, `setMoney` | `ok, err`; account `cash`, `bank`, `black` (ESX names accepted); `reason` goes with the booking to the area `banking` and to the framework, so give a text a player can read; without one the name of the calling resource stands there. *Since 1.2.0* `removeMoney` takes only what the account holds, on every framework: `false, "not enough money"` otherwise (no account goes below zero), `false` as well when the framework took nothing; check and debit run without a pause, so two calls on one balance cannot both pass |
| `removeOfflineMoney(characterId, account, amount, reason?)` | *since 1.2.0*: takes money from a character that is **not online** (standing orders, collection, garnishment of a bank script), straight in the framework's table (ESX `users.accounts`, QBCore/Qbox `players.money`) and only when it covers the amount, in one statement; `true` or `{ error = online \| funds \| unknown_account \| unknown_character \| bad_amount \| unsupported }`. An online character is refused (`online`): use `removeMoney` |

Events (server side): `te_bridge:characterLoaded(src, character)`, `te_bridge:characterUnloaded(src)` and
`te_bridge:jobChanged(src, job)` (`job` as from `getJob`), the same on every framework.

On the client the bridge keeps the own character: `isPlayerLoaded()`, `isPlayerDown()` (*since 1.2.0*, `true` while
the player is dead or lies on the ground), `getPlayerJob()` (the same table
as `getJob`) and `getPlayerCharacterId()`, with the local events `te_bridge:playerLoaded(job, characterId)`, `te_bridge:playerUnloaded()` and
`te_bridge:jobChanged(job)`. Scripts read them through `TE.getJob()`, `TE.getCharacterId()` and `TE.isLoaded()`
(below), which keep a cache in the calling resource; calling these exports in a loop serializes the job table
every time.

### Helpers for your resource

`shared_script '@te_bridge/imports/lib.lua'` loads a global table `TE` into your resource, so it needs no
framework or ox_lib of its own:

| Helper | Side | What it does |
|---|---|---|
| `TE.callback.register(name, fn)` | both | server `fn(src, ...)`, client `fn(...)`; the return values are the answer |
| `TE.callback.registerCb(name, fn(src, cb, ...))` | server | the same in callback style |
| `TE.callback.await(name, ...)` | both | client asks the server; the server asks a client with `await(name, src, ...)`; nothing after 15 s |
| `TE.callback.trigger(name, cb, ...)` | client | `await` with a callback |
| `TE.locale(key, ...)`, `TE.setLocale(lang)` | both | text from `locales/<lang>.json` of your resource, English as fallback; `setLocale` shortens the code (`de-DE`, `en_US` → `de`, `en`, anything unusable → `en`) and returns it, so store it: `Config.Locale = TE.setLocale(Config.Locale)` |
| `TE.languageCode(code)`, `TE.getLocale()` | both | the same shortening on its own; the language set last |
| `TE.command(name, def, handler)` | both | a command under its English `name` (always) and the name of the language (`command.<name>` in `locales/<lang>.json`, or `def.key` / `def.localized`); `def.restricted` (server: console and ACE `command.<English name>` for every spelling), description and parameters for the chat ([required for every te_ command](#command-help), `def.help` + `def.params` or the texts of the command, `def.text`), `def.aliases`, `def.keymap = { description, key, mapper }` (client, bound to the English name), `def.lang` (language of per-language operator names, default the one of `TE.setLocale`, else `Config.Locale`/`Config.locale`), `def.legacy` (value of an older config key that named the command); `handler(source, args, raw, rest)` with `rest` = the text after the command word. The operator's names (`Config.Commands`) come first, see below |
| `TE.aceAllowed(src, ace)` | server | whether player `src` has the ACE, as a boolean; the console always; refused while `builtin.everyone` holds it ([Commands and ACEs](#command-aces), since 1.2.0) |
| `TE.allowedCommands(src)` | server | names of the registered commands `src` may run, for chat suggestions; a spelling of a restricted `TE.command` counts with the ACE of its English name (since 1.2.0) |
| `TE.commandName(name)` | both | the name a player types (operator's name, else the name of the language, else the English one); works for commands of the other side too |
| `TE.setCommands(tbl)` | both | the operator's command names, for a resource whose settings are not the global `Config` (te_staff); call it before the first `TE.command`. Default: `Config.Commands`, else `Config.commands` |
| `TE.keybind(name, def)` | client | a command only for a key (`def.description`, `key`, `press`, `release` → `+name`/`-name`), fixed name, never translated; every name goes to te_bridge (client export `reportKeyCommand(name)`) |
| `TE.keyCommands()` | client | *since 1.2.0*: `{ [name in lower case] = true }` of the commands every resource registered with `TE.keybind` (client export `getKeyCommands()`); a chat leaves them out of its suggestions |
| `TE.chatSuggestions()` | client | *since 1.2.0*: the command suggestions scripts sent since the player joined (`chat:addSuggestion`, `chat:addSuggestions`, without those of `chat:removeSuggestion`): `{ { name = '/cmd', help, params = { { name, help } } } }`, each command once with its last text (client export `getChatSuggestions()`); kept across a restart of te_bridge. A chat resource reads them at its start, because most scripts send theirs only once |
| `TE.getPlayer(src)` | server | the character with `identifier`, `source`, `job` (`name`, `label`, `grade`, `grade_name`, `grade_label`, `boss`) and `getName`, `getJob`, `getMoney`, `getAccount`, `addMoney`, `removeMoney`, `addAccountMoney`, `removeAccountMoney`, `getInventoryItem`, `addInventoryItem`, `removeInventoryItem`, `canCarryItem`, `setJob` — all through the exports above |
| `TE.heldJobs(job, identifier)` | server | the jobs a character holds as `{ [name] = grade }`: `job` (`{ name, grade }`, the framework job) and the further ones of a multijob script (`getMultijobs`); a job listed twice counts with the higher grade (since 1.2.0) |
| `TE.multijobEntry(entry)` | both | one entry of `getMultijobs` as `name, grade`, whichever keys the script uses (`job`, `name`, `jobname`; `grade`, `rank`); `nil` without a name (since 1.2.0) |
| `TE.getPlayerByIdentifier(id)`, `TE.getPlayers()`, `TE.notify(src, text, kind)` | server | |
| `TE.cache`, `TE.onCache(key, fn(new, old))` | client | `ped`, `playerId`, `serverId`, `vehicle` (`false` on foot), `seat`, `coords`. `ped`, `vehicle` and `seat` are read every 100 ms in one loop of te_bridge for all resources and arrive as the local event `te_bridge:cache(key, value)` (only on a change); `coords` is read when you ask for it. While te_bridge is not running, the helper reads them itself |
| `TE.requestModel(model)`, `TE.requestAnimDict(dict)`, `TE.notify(text, kind)` | client | |
| `TE.bridge`, `TE.bridgeReady()` | both | `exports.te_bridge` with the restart handling below (the library wraps `exports.te_bridge` itself, so both are the same); `bridgeReady()` is `true` while te_bridge runs on this side. Since 1.2.0 |
| `TE.waitForBridge(timeoutMs)` | client | waits until te_bridge runs on this client (at most `timeoutMs`, default 15 s), `true` when it does. Call it in a start thread before the first export of te_bridge: after `restart te_bridge` a client may start your resource first. Start paths only, never in a loop |
| `TE.getJob()`, `TE.getCharacterId()`, `TE.isLoaded()` | client | the own character from a cache in your resource: filled once from te_bridge's exports, then kept by the events `te_bridge:playerLoaded`/`playerUnloaded`/`jobChanged` (your own handlers of these events already read the new value), checked again every 60 s and after te_bridge restarts. `TE.getJob()` returns a copy, so changing it changes nothing. Cheap enough for loops |

*Since 1.2.0* the file also guards the natives that place something (peds, vehicles, objects, blips, cameras, walking
tasks): a whole number as a coordinate becomes a float. Without that a native reads the integer `-930` as "not a
number", and a ped or vehicle placed there crashes every client around it. So `x = 190` in a config, from JSON or from
the database is as good as `190.0`. Drawing natives such as `DrawMarker` are not covered.

Callbacks are events of your own resource (`__te_cb:<resource>:<name>`), so names only have to be unique
within it; the server only takes an answer from the player it asked.

Commands: every te_ resource registers its commands with `TE.command`, so `/furnish` is also `/einrichten`
on a German server. The English name always works (documentation, support, key bindings: FiveM stores a
player's binding per command name, so it stays bound to the English one when the language changes). One ACE
line `command.<English name>` covers every spelling. The name of the language is read when the command is
registered: after changing the language, restart the resource. The operator renames commands in the config of
the resource (`Commands = { furnish = 'moebel' }`, per language `{ furnish = { de = 'moebel' } }`, `false` = off,
`_english = false` = without the English names, [Command names](bridge.md#command-names)); ACE and key bindings
stay on the English name. A resource therefore always passes the fixed English name to `TE.command`, never a
config value.

### Commands and ACEs { #command-aces }

FXServer grants `command.<name>` to **every** player (`builtin.everyone`) for each
command registered without restriction, while the resource runs. So:

- A command that only some may use is `restricted = true` (any value but `false`/`nil` counts). `TE.command`
  registers its English name restricted (FXServer itself asks for `command.<English name>`); the other spellings
  (language, operator's name, aliases) are registered without restriction, and `TE.command` checks
  `command.<English name>` for them before your handler runs. The one ACE line keeps covering every spelling. A refused
  player gets a short message (te_bridge export `refuseCommand(src)`, its own language), and the spellings go to te_bridge
  with their ACE (`reportRestrictedCommand(names, ace)`, read with `getRestrictedCommands()` → `{ [spelling] = ace }`),
  so a chat lists them only for players with that ACE (`TE.allowedCommands`).
- Never check `command.<x>` where `<x>` is a command without restriction, yours or anybody's: every player has it. A
  right that also counts outside the command (a staff right, an NUI callback) is checked with the ACE of a restricted
  command or an ACE of its own that is no command name (e.g. `te_coinshop.admin`).
- `TE.aceAllowed(src, ace)` (server, since 1.2.0) answers whether a player has an ACE: always a boolean (some builds
  answer `1`/`0`, and `0` passes a plain Lua test), the console (`0`) always. It refuses an ACE that `builtin.everyone`
  holds and names it once in the console: then another script registers that command without restriction, or the
  server.cfg grants it to everyone. Restricted `TE.command`, `TE.admin.allowed` and the admin tools use it, so such a
  clash closes the command instead of opening it.
- FXServer compares command names without case. When two registrations share a name, the **first** one decides the
  ACE and the **last** one the handler. An operator name equal to another command's English name therefore either
  leaves that ACE restricted and hands its handler over (the handler then checks the ACE of its own command), or, when
  the unrestricted spelling came first, gives the ACE to everyone, which `TE.aceAllowed` then refuses. Both fail closed,
  but one of the two commands no longer works under that name: give the operator name a name of its own.
- Register commands only with `TE.command`/`TE.keybind`, never with `RegisterCommand` directly.

Restricted commands need te_bridge 1.2.0 or later (`te_bridge_min '1.2.0'`).

### Description and parameters { #command-help }

Every command of a te_ resource that somebody types needs a description and its parameters, in English and German; the
chat shows them while typing. Commands for a key only (`TE.keybind`) need none. Since 1.2.0 `TE.command` reads them from
the texts of your resource:

```json
"command.radio": "radio",
"command.radio.help": "Set or leave a radio channel; without values a dialog opens.",
"command.radio.param1": "channel: number of the channel slot, from 1",
"command.radio.param2": "frequency: e.g. 123.4; 0 or nothing leaves the channel"
```

- `<key>.help` is one short sentence, `<key>.param1`, `<key>.param2` … are `name: what is expected`, without brackets
  (the chat adds them). `<key>` is `command.<name>` or `def.key`.
- A resource with its own texts passes its function: `def.text = L` (`L(key)` returns the text; returning the key or
  `nil` means there is none). At most ten parameters are read. `def.help` and `def.params` (`{ { name = 'id', help = 'server id' } }`) win over the texts;
  `params = {}` means none.
- te_bridge sends the suggestions to the running chat, the cfx `chat` as well as the one of te_hud: when the client
  starts, when a chat reports that its page is ready, and when a resource with commands starts or stops. Your resource
  sends no `chat:addSuggestion` for its commands.
- A restricted command is suggested only to players with its ACE. FXServer reports no change of an ACE, so te_bridge
  compares every 30 seconds; a script that gives or takes ACEs calls `exports.te_bridge:refreshCommandHelp()` afterwards
  and the lists follow in about two seconds. The local server event `te_bridge:commandRightsChanged(src)` tells a chat
  that builds its own list.
- Commands of other scripts are left alone: they show what those scripts registered.

`TE.command` hands all this to `reportCommandHelp(name, names, help, params, ace)` (both sides, since 1.2.0); you do not
call it yourself.

### Calls across a restart of te_bridge { #restart }

Since 1.2.0 `imports/lib.lua` wraps `exports.te_bridge` in your resource. While te_bridge runs, a call goes straight
through (errors included). While it does not — `restart te_bridge`, or a client that starts your resource before
te_bridge — every export is handled by its class (the table `TE.BRIDGE_CALLS`, one entry per export):

| Class | Exports (examples) | While te_bridge is down |
|---|---|---|
| queue | `log`, `logAction`, `notify`, `announce`, `dispatch`, reports to the panel (`notifyPlayerJoin`, `sendAntiCheatBan` …) | kept in order and sent once te_bridge runs again; at most 200 calls, a message 30 s, the rest 5 min; a notice to a player who left is dropped. Team actions (`log` with `options.team`) and the panel reports also go into the KVP of your resource (at most 500, 24 h), so they survive when FXServer stops your resource together with te_bridge. They reach the panel with the time of the call |
| skip | `sendPlayerList`, `sendPlayerPositions`, `hideTextUI`, `cancelProgress`, `stopMinigame`, `closeInventory`, `closeStashForPlayer`, `setRadioTalking`, `refuseCommand`, `refreshCommandHelp` | dropped: a late snapshot or UI step is worth nothing |
| register | `claimPrompt`, `addTargetPoint`, `addTargetEntity`, `addTargetModels`, `addTargetVehicles`, `registerHudModule` (+ the last `setHudModule` values), `setHudHidden`, `registerStash`, `registerUsableItem`, `registerInventoryHook`, `reportRestrictedCommand`, `reportCommandHelp`, `reportKeyCommand` | remembered while your resource runs and repeated after every start of te_bridge; the matching `remove…` forgets it. A call while te_bridge is down returns `true` |
| write | money, items, jobs, vehicles, stashes, society, invoices, multijob, voice, dialogs, progress bar … | waits up to 5 s; then it gives up **without calling**: returns `false`, a callback gets its failure values (`addOwnedVehicle` → `false, "te_bridge unavailable"`), and the player (the first argument on the server, the own player on the client) gets "briefly unavailable, please try again" in English or German. Never kept for later, so nothing is booked late or half |
| read | getters, `fetch…` of the panel, `loadConfig` | waits up to 3 s, then `nil` (a callback gets its failure values) |

Waiting needs a thread or an event handler. In the main chunk of a script (`loadConfig` at the top of a file) a call
fails at once while te_bridge is down, so `TE.waitForBridge()` still belongs into client start paths. A sequence of
writes (take money, then give the item) is your resource's job: check each result before the next step. The export
`replayAt(occurredAtMs, name, ...)` is what the library uses to send a kept call with its original time; do not call it
yourself.

`server_script '@te_bridge/imports/vehicledb.lua'` (after `@oxmysql/lib/MySQL.lua`) is for a resource that
queries the owned vehicles table itself. Write the queries with tokens and pass them through
`VehicleDb.sql(template)`: `{vehicles}` (ESX `owned_vehicles`, QBCore/Qbox `player_vehicles`), `{props}`
(`vehicle` / `mods`) and `{stored}` (`stored` / `state`; 0 out, 1 parked, 2 impounded). Select them with an
alias (`{props} AS vehicle`), then a row looks the same everywhere. On QBCore/Qbox `VehicleDb.ensureOwnerColumn(cb)`
adds a column `owner` next to `citizenid` (which has a foreign key to `players` on Qbox, so a job vehicle
`job:police` cannot be stored there) and `VehicleDb.adopt(cb)` copies `citizenid` into it for vehicles of
other scripts; `VehicleDb.insertValues(owner, model, src)` returns the columns the framework needs on a new
row (`citizenid`, `license`, `vehicle`, `hash`). `VehicleDb.ready(cb)` waits until te_bridge named the table.

`server_script '@te_bridge/imports/vehiclelook.lua'` (since 1.2.0, pure Lua) is for a resource that stores or spawns
vehicle properties. While the props leave out colours, pearl, wheel colour or plate style, the game rolls them anew
each time the vehicle is created, so a preview and every take-out show another car. `VehicleLook.complete(props)` fills
what is missing with a fixed look (metallic white `111`, pearl like the paint, rims `156`, plate style `0`; one colour
alone: the other follows it) and returns the names of the filled fields; it never changes a stored value.
`VehicleLook.fillFromClient(target, stored, client)` copies only look values `stored` lacks (the colours, `extras`,
`modLivery`, where `-1` counts as missing) and only when `VehicleLook.valid(key, value)` accepts them, so a client cannot
repaint or retune a vehicle. `addOwnedVehicle` uses the same rule.

`server_script '@te_bridge/imports/schema.lua'` (after `@oxmysql/lib/MySQL.lua`) sets up the tables of a resource
without hanging or failing silently. Call it from a thread: `local schema = TESchema.new({ error = …, warn = …,
info = … })` (printf-style log functions, default: the console). `schema:runStatements(list)` runs
`CREATE TABLE IF NOT EXISTS` statements one by one; `schema:ensureTable({ name, create, columns, required })` creates a
table or adds its missing columns and checks the columns your code needs; `schema:ensureColumns(table, columns,
{ foreign = true })` adds columns to a table of the framework or another script; `schema:ensureIndex(table, { name,
columns })`. Every query runs in `pcall`, a failure is logged with its table and the next step still runs, so one
start names every problem; `schema.ok` is `false` afterwards and `schema.failures` lists them. A column that exists
with another type (say `mileage` as `DECIMAL` from another garage script) is kept and reported as a warning, never
retyped; `json` and `longtext` count as the same (MariaDB stores JSON as `LONGTEXT`). A missing index is only a warning. When the setup fails, do not set your ready flag and do not start loops
on the tables: a resource cannot stop itself (`StopResource` on its own name does nothing), it has to stay idle.

`client_script '@te_bridge/imports/ground.lua'` (since 1.2.0, after `lib.lua`) puts local peds and objects of your
config onto the floor. The configured z may be the floor or a player's standing height (floor + 1), while `CreatePed`
wants the height of the feet. `local foot = TE.ground.find(x, y, z)` measures once (second value `true` when a floor was
found; without one it is one metre below z, never floating). Create the ped at `foot`, then
`TE.ground.stand(ped, { x, y, z, h, foot = foot, onMoved = fn })` corrects it while the player comes near, until the height
was measured from close by; `onMoved(ped)` starts its scenario or animation again, `offset` lifts it in metres, `root` is
the height of an object's origin above its lowest point. Call `TE.ground.release(ped)` before you delete it.

`exports.te_bridge:loadConfig(resource, folder[, whole])` reads the settings of your resource in the layout of
te_bridge: `<folder>config.default.lua` with the operator's `<folder>config.lua` merged in (both plain data).
Tables are merged key by key and a key the defaults do not know is reported and dropped; a list, an empty table
of the defaults and every map named in `whole` (dotted names, `*` for any one key, e.g.
`{ "Workshops", "Services.*" }`) are replaced as a whole — use `whole` for maps the operator fills with keys of
his own. Whole numbers in positions (tables with `x`, `y` and `z`) come back as floats.

### UI theme { #ui-theme }

te_bridge keeps one theme for the in-game UI of every resource: accent colour, font, corners, motion, glow, surface,
logo, scale, currency and number locale. It merges the panel (**Settings → Game UI**, [Game UI](configuration.md#game-ui)) and its own
`Config.ui` ([UI theme](bridge.md#ui-theme)), checks every value and publishes the result
as the replicated state bag `GlobalState.teUiTheme`. It fetches the panel's values at start, after every change in the
panel (route `/v1/ui/theme`) and every 10 minutes as a safety net.

| Helper | Side | Since | What it does |
|---|---|---|---|
| `TE.uiTheme()` | both | 1.2.0 | a copy of the theme: `{ accent, font, corners, motion, glow, surface, logo, scale, currency, numberLocale }`; the defaults while te_bridge has not published one. `logo` is ready to load (`https://…`, `nui://te_bridge/ui/logo/<file>` or `""`) |
| `TE.money(amount, language?)` | both | 1.2.0 | a whole amount as text for a message, like the windows show it: currency and number locale of the theme, else the language (default: the one of `TE.setLocale`): `$6,200`, German `6.200 $` |
| `TE.date(epoch, withTime?, language?)` | both | 1.2.0 | a moment (Unix seconds) as text for a message, language as in `TE.money`: `2026-12-23 14:51`, German `23.12.2026 14:51`; `withTime = false` leaves the time out, `"only"` the date. It uses the time zone of the side that calls it: send windows the seconds and format them there |
| `TE.onUiTheme(fn(theme))` | both | 1.2.0 | calls `fn` with a copy of the new theme on every change (state bag handler on `teUiTheme`, no polling); inside `fn`, `TE.uiTheme()` and `TE.sendUiTheme()` already use the new theme; the defaults when the state is cleared |
| `TE.sendUiTheme()` | client | 1.2.0 | sends `{ action = "te:theme", theme = TE.uiTheme() }` to the NUI of your resource; `TEUI.listen()` of the shared UI script applies it |

| Field | Values | Default |
|---|---|---|
| `accent` | `"#rrggbb"`, lower case | `"#9fb0c6"` |
| `font` | `"fira"`, `"dm-sans"` | `"fira"` |
| `corners` | `"sharp"`, `"rounded"` | `"sharp"` |
| `motion` | `"normal"`, `"reduced"` (short fades instead of movement), `"off"` | `"normal"` |
| `glow` | `"off"`, `"on"` | `"off"` |
| `surface` | `"opaque"`, `"translucent"` | `"opaque"` |
| `logo` | `""`, an `https://` address, or a file name in `te_bridge/ui/logo/` | `""` |
| `scale` | number from `0.75` to `1.5` | `1` |
| `currency` | ISO 4217 code, `"EUR"` | `"USD"` |
| `numberLocale` | `""` (the language of your resource) or a locale such as `"de-DE"` | `""` |

```lua
-- client: theme the NUI when it opens and while it is open
local function open()
    TE.sendUiTheme()
    SetNuiFocus(true, true)
    SendNUIMessage({ action = "open" })
end
TE.onUiTheme(function() TE.sendUiTheme() end)
```

A resource that uses these helpers sets `te_bridge_min '1.2.0'` or asks `TE.bridgeAtLeast("1.2.0")` first.

### NUI page { #nui }

*Since 1.2.0, client.* `SendNUIMessage` is lost while the page of your resource is still loading, `SetNuiFocus` is not: a
window opened in the first seconds after a start leaves the player with a cursor over nothing. `TE.nui` keeps the
messages and the focus until the page has reported that it is ready.

| Helper | What it does |
|---|---|
| `TE.nui.open(message, opts)` | sends the UI theme and `message` (`nil`: focus only), then takes the focus. Before the page is ready the window waits, and a newer `open` replaces it. Returns `true` when it is open now, `false` while it waits |
| `TE.nui.send(message)` | a message that describes a lasting state (new data, a card, the language). Before the page is ready only the latest per `action` (or `type`) is kept, in the order of the calls |
| `TE.nui.close(message)` | drops a waiting window, gives the focus back and sends `message` (optional) when the page is ready |
| `TE.nui.isReady()` | `true` once the page has reported |

`opts`: `cursor` (default `true`), `keepInput` (passed to `SetNuiFocusKeepInput`, left alone when missing), `timeout` in
ms (default `10000`), `onTimeout()`. When the page never reports, the window is dropped, no focus is taken, the console
gets one line, the player a notification, and `onTimeout` runs so you can take back your own "is open" state.

```lua
-- client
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

The page calls `TEUI.ready()` of the shared UI script once its message listeners are registered. A page without that
script posts to `te:ready` itself and repeats it until the answer is `{ "ok": true }`:

```js
function ready() {
  fetch(`https://${GetParentResourceName()}/te:ready`, { method: 'POST', body: '{}' })
    .then(r => r.json()).then(a => { if (!a.ok) throw 0; }).catch(() => setTimeout(ready, 500));
}
```

Messages that only count in their moment (a clock, a hit marker) stay with `SendNUIMessage`. A resource that uses
`TE.nui` sets `te_bridge_min '1.2.0'`.

### Own key at a point { #prompt }

*Since 1.2.0, client.* Two scripts that both read E at the same spot do two things with one press. If your resource has a
key loop of its own (park the car the player sits in, confirm a spot), let te_bridge show the hint and ask it for the key:

```lua
CreateThread(function()
    while true do
        local wait = 500
        if atMyParkingSpot() then
            wait = 0
            if TE.prompt.show('park', '[E] Store vehicle') and IsControlJustReleased(0, 38) then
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

| Helper | What it does |
|---|---|
| `TE.prompt.show(key, text, opts)` | claims the key and shows the hint (`text` `nil`: no hint, you draw your own). `true` when you may react to the key now, `false` while a stronger claim holds it or a window or the pause menu is open. May run every frame: only changes reach te_bridge |
| `TE.prompt.hide(key)` | gives it back; stopping your resource does the same |

While a claim holds, te_bridge offers nothing itself (no key prompt at points, peds, vehicles) and shows only that hint.
`opts.priority` (default `10`) decides between several claims, the older one wins a tie; `opts.passive = true` is a hint for
**another** key: it blocks nothing and is shown only while there is nothing else. It works the same with a target script,
which keeps its own menu. For a plain point use `addTargetPoint` instead, it needs no loop.
A resource that uses it sets `te_bridge_min '1.2.0'`.

### Scripts for the same job { #warn-foreign }

*Since 1.2.0, server.* When your resource replaces a script many servers already run, name it:

```lua
TE.warnForeign({
    { resource = 'qb-garages', effect = 'Both write the parking state of a vehicle.', advice = 'Remove it from server.cfg.' },
    { resource = 'other-shop', effect = 'Two shops at the same counter.', when = function() return Config.shops ~= nil end },
})
```

Each running resource of the list gives one warning line in the server console, whether it was started before yours or
later; a restart of it does not repeat the line, and one that is only installed says nothing. `advice` is optional, `when`
returns `false` while the entry does not count. Nothing is stopped.

### Admin tools { #admin-tools }

*Since 1.2.0.* A resource with an admin screen of its own (te_economy's price catalogue, te_hud's presets) registers it
as an **admin tool** with te_bridge. The resource keeps its own UI, command and ACE; te_bridge only lists the tools a
player may use and opens them. Where the list appears is the area `admin` ([Areas](#areas)): while te_staff runs, every
tool is an item of its bottom bar (a tool with a `page` shows inside the menu, see [Embedded page](#admin-tools-page));
otherwise the built-in **hub** of te_bridge lists them (command `/teadmin`, open to every player; the list only holds
what the player may use). A resource never calls te_staff itself: te_staff is optional, and every
te_ resource works without it.

```lua
-- server, shared_script '@te_bridge/imports/lib.lua'
TE.admin.register({
    id = "economy",                                   -- letters, digits, _ - . ; unique within your resource
    label = { en = "Price catalogue", de = "Preiskatalog" },   -- or one string
    description = { en = "Prices and revisions" },    -- optional
    icon = "cash",                                    -- optional, see "Icons" below
    group = "te_economy",                             -- optional heading, default the resource name
    ace = "command.economy",                          -- required: this ACE always opens the tool
    staffRight = nil,                                 -- optional: a te_staff IC right, or "*" (see below)
    hidden = false,                                   -- optional: true = not listed (see below)
    of = nil,                                         -- optional, with hidden: the id of the tool whose entry this
                                                      -- right reaches as well (see below)
    open = { event = "te_economy:openMenu" },         -- exactly one: event (client net event of your resource),
                                                      -- export (client export of your resource), server (local
                                                      -- server event, gets src)
    page = "web/index.html",                          -- optional: a page of your resource that te_staff shows
                                                      -- inside its menu (see below); the hub still uses open
    placement = nil,                                  -- optional: where te_staff puts the tool instead of an own
                                                      -- item of its bottom bar (see "Places" below)
})
```

| Helper / export | Side | What it does |
|---|---|---|
| `TE.admin.register(tool)`, export `registerAdminTool(tool)` | server | registers or replaces (same `id`) a tool of the calling resource → key `<resource>:<id>`, or `false` and the problem; at most 20 per resource |
| `TE.admin.unregister(id)`, export `removeAdminTool(id)` | server | removes a tool of the calling resource |
| `TE.admin.allowed(src, id, ace)`, export `canUseAdminTool(src, id)` | server | whether `src` may use the tool: its ACE, or the staff right it names while te_staff runs. Check it in **every** server callback of the tool, not only the ACE; `TE.admin.allowed` also checks the ACE you pass when te_bridge is older. The tool's ACE is that of a restricted command or one of its own, never the name of a command without restriction; an ACE every player holds is refused ([Commands and ACEs](#command-aces)). A staff right alone opens the tool through te_staff's bar and `/teadmin`, not through the restricted command |
| export `getAdminTools(src)` | server | `{ { key, id, resource, label = { en, de, … }, description, icon, group, page, placement } }` that `src` may use, sorted by group; `page` = `https://cfx-nui-<resource>/<page>` or `nil` |
| export `openAdminTool(src, key)` | server | checks the right again and opens the tool → `true`, or `false` and `unknown`, `denied`, `stopped` |
| export `openAdminHub(src)` | server | the entry point of the area for this player (what `/teadmin` does) |
| local event `te_bridge:adminToolsChanged` | server | a tool was registered or removed |

Rights: the tool's own ACE is the basis and always counts. `staffRight` lets a te_staff right count as well, only
while te_staff runs (te_staff answers `hasRight` of the area): the name of an IC right of the panel (`changemoney`; the
duty rules of te_staff apply) or `"*"` for the panel's group with all IC rights. A provider that had a right for exactly this tool before may let it
count without `staffRight` (`hasTool`): te_staff does so for `te_world:world` with its IC right `editworld`. Without te_staff it counts for
nothing, so a tool is never reachable through te_staff alone.

A tool names one `staffRight`. A resource with two levels of rights registers a second tool for the same UI with
`hidden = true`: no entry point lists it, but `TE.admin.allowed` and `openAdminTool` answer for it (te_jobs: `jobs` for
everything, `edit` for the right **Job creator**). With `of = "<id>"` (a tool of the same resource) whoever may use the
hidden tool also gets the entry of that tool, in the hub and in te_staff, and may open it: one item for both levels.
`canUseAdminTool` stays strict, so your UI asks for each level itself. An older te_bridge ignores `of`.

Start order: `TE.admin.register` goes through `TE.bridge`, so the registration is kept while te_bridge is down and sent
again each time te_bridge starts; te_bridge drops a resource's tools when it stops. Register once at the start of your
resource, nothing else is needed. The console command `teadmin` lists every tool with its ACE.

Icons: a name of the TE UI icon set (`TEIcons.names()` in `te_bridge/ui/te-icons.js`: `cash`, `desktop`, `car`,
`gear`, `bank`, `brief`, `globe`, `wrench`, `box`, `people` …) or a Font Awesome name the set maps
(`fa-solid fa-car`, `TEIcons.resolve`). Any other name draws the neutral `wrench`, in te_staff and in the hub alike.

Places: by default every tool is an own item of te_staff's bottom bar. `placement = "<area>.<spot>"` (lower-case
letters and `_`) asks te_staff to show it at a fixed spot of its menu instead; te_bridge drops a malformed value and
keeps the tool. te_staff offers these places:

| Place | Where | Fits |
|---|---|---|
| `vehicles.tuning` | Vehicles tab, an action card right of *Full tune* (the cards move up, an odd number widens *Fuel*) | tools that act on the vehicle next to the team member, e.g. te_mechanic's admin tuning |

A place te_staff does not know (newer than this te_staff, a typo) puts the tool back into the bottom bar, with one console
line per tool; a tool never disappears because of its place. Without the tool (resource stopped, no right) the place
shows nothing and the tab looks as without it. The hub ignores `placement`. Clicking a placed tool works like its bar
item: with `page` it shows inside the menu, without it the menu closes and `open` runs.

#### Embedded page { #admin-tools-page }

A tool with `page` appears inside te_staff's window instead of opening a second one: te_staff loads
`https://cfx-nui-<resource>/<page>?embed=te_staff&lang=<en|de>&tool=<resource>:<id>` in a frame that fills its content area (about
1200 × 560 px at 1280 × 720, up to about 2000 × 1100 px on an ultrawide screen; lay the page out for 900 × 450 px and
more). The file must be in the `files {}` of your manifest. Tools without `page`, and every tool in the hub or in an
older te_staff, open through `open` as before, so keep `open` working.

| Message | Direction | Meaning |
|---|---|---|
| `{ teAdmin = "ready" }` | page → menu (`window.parent.postMessage(msg, "*")`) | the page is loaded and listens; until it arrives the frame stays hidden, after 10 s the menu shows an error with "Try again" (also when the resource does not run) |
| `{ teAdmin = "init", host = "te_staff", lang, theme, scheme, tokens }` | menu → page | answer to `ready`: `lang` `en`/`de`, `theme` = the TE UI theme the menu applies (`TEUI.theme(theme)`), `scheme` = the team member's colour scheme (`pure_black`, `dark`, `light`; TE UI itself has no light scheme, so `tokens` carries the colours the menu shows right now: TE UI variables by name, `{ ["--te-bg"] = "#f4f5f7", … }`. A TE UI page sets them on its root after `TEUI.theme(theme)`, taking only names that start with `--te-` and plain values) |
| `{ teAdmin = "theme", theme, scheme, tokens }`, `{ teAdmin = "locale", lang }` | menu → page | the theme or the language changed while the page is shown |
| `{ teAdmin = "close" }` | page → menu | Escape was pressed inside the page, or it is done (a teleport): the menu closes (keys inside the frame never reach the menu) |
| `{ teAdmin = "hide" }`, `{ teAdmin = "show" }` | page → menu | the page steps aside for a moment (the admin walks to a spot): the menu hides and gives the focus to the game, the frame keeps running with its unsaved form; `show` brings the menu back on this page with the focus |
| `{ teAdmin = "refresh" }` | menu → page | the team member's tools changed while the page is shown (duty, rights): load what you show again, the level may differ now |

- The frame lives while its item is shown: switching to another item or closing the menu removes it, opening it again
  loads the page again. The menu never hides a shown page on its own; `hide`/`show` come only from the page.
- Embedded (detect it by `embed=te_staff` in `location.search`; `window.parent !== window` is no sign, every
  `ui_page` runs in a frame of the game's NUI) the page draws no scrim, window frame or close button, keeps
  a transparent background and never calls `SetNuiFocus`: the menu holds the focus. Data comes from the page's own NUI
  callbacks (`fetch("https://<resource>/<callback>")` works from the frame, its origin is your resource; take the
  name from `location.hostname` minus `cfx-nui-`, `GetParentResourceName` is not reliable there), not from
  `SendNUIMessage`, which only reaches your `ui_page`. The te_ resources call theirs `embedOpen`: it returns what the
  own window gets with its open message and marks the UI open without `SetNuiFocus`, so the other callbacks answer;
  `embedClose` before `close`. A later open of the own window takes over, because a frame closed together with the
  menu says nothing. `tool` names the tool when one page serves several (te_world: editor and population).
- Size: the menu scales itself, frame included, with the operator's scale and sends its theme with `scale = 1`.
  Embedded, keep the root font at 16 px and `--te-px` at one pixel (the te_ pages set `te-embedded` on `<html>`);
  otherwise TE UI's width steps (15 px below 1500 px, 18/21 px from 2400 px) follow the frame and scale a second time.
- Own window and embedded page are one file: call `TEUI.ready()` only in the own window (`if (!EMBED)`), embedded the
  page answers with `ready` to the menu instead.
- Walking somewhere and coming back: post `hide`, let a callback answer only when the admin is done (a NUI callback may
  wait), apply the answer, post `show`.
- Every action of the page is checked on the server exactly as in your own UI (`TE.admin.allowed`): the frame gives
  the page no right of its own.
- The menu takes messages only from the frame it created and from `https://cfx-nui-<resource>`, and posts only to that
  origin; te_staff's own messages are refused from any other `cfx-nui-` origin. te_bridge accepts `page` only as a
  relative `.html` path without query and `..`.
- When the resource stops, te_bridge drops its tools, te_staff removes the item (shown: back to the Staff Center with a
  note) and adds it again when the resource registers on its next start.
Language: `label` and `description` appear in the language of the entry point — `locale` of te_bridge for the hub,
`language` of te_staff for its menu — and in English when that language is missing.

### Vehicles

| Export | |
|---|---|
| `isPlateTaken(plate, cb)` | `cb(true|false)`; `cb(nil, "failed")` or `cb(nil, "busy")` must not be read as free |
| `getOwnedVehicles(characterId, cb)` | `cb({ { plate, model, type, status = "stored"|"out"|"impound", garage, place, impoundReason, position } })`; `place` (*since 1.2.0*) = where a stored or impounded vehicle can be collected, as text for the player, from the garage script (area `garage`, `describeVehicle`), `nil` without one; `garage` then is the garage the script resolved |
| `addOwnedVehicle(src, data, cb)` | `data = { plate, props, model, type, garage, nickname }`, stored in the garage; `garage` goes into the column the running garage script reads (`garage_id`, `garage` or `parking`), take it from `pickGarage`; colours (metallic white, `VehicleLook.complete`) and condition missing in `props` are filled in, because without stored colours the game picks new ones each time the vehicle appears; `cb(ok)` |
| `storeVehicle(plate, cb)` | marks it parked in and removes it from the world; `cb(ok)` |
| `deleteOwnedVehicle(characterId, plate, cb)` | deletes the row and removes the vehicle from the world; `cb(ok)` |
| `removeWorldVehicle(plate)` | removes spawned vehicles with this plate (needs OneSync) |
| `getGarageNames(cb)` | garage names already used in the vehicle table, for a choice without a garage script: `cb({ column, names })`; `column` is `nil` when the table has no garage column |
| `getVehicleSchema()` | names of the owned vehicles table for a script that queries it itself: `{ framework, table, owner, plate, props, stored, storedValue = 1, outValue = 0, impoundValue = 2, model?, hash?, garage?, type? }` (ESX `owned_vehicles`/`owner`/`vehicle`/`stored`, QBCore and Qbox `player_vehicles`/`citizenid`/`mods`/`state` plus `vehicle`/`hash` for the model); `nil` while no framework is detected. Quote the names, pass values as parameters |
| `getVehicleOwnerValues(src)` | owner columns of a new vehicle for the loaded character (ESX `{ owner }`, QBCore/Qbox `{ citizenid, license }`), `nil` without a character |

### Inventory

The integration area `inventory`: qs-inventory first (it also answers the export names of ox_inventory and
qb-inventory), then ox_inventory, qb-inventory, lj-inventory and ps-inventory, then the item functions of the framework.

`target` below is a player (server id) or a stash: its name, or `{ name = , owner = character id }` for one compartment of
a personal stash (since 1.2.0).

| Export | |
|---|---|
| `getInventorySystem()` | `"qs-inventory"`, `"ox_inventory"`, `"qb-inventory"`, `"lj-inventory"`, `"ps-inventory"`, the framework name or `nil` |
| `addItem(target, item, amount, metadata)` | `ok, err`; on QBCore an item told apart by its metadata has to be `unique = true`: qb-inventory stacks others by name and drops the metadata of the new piece (te_bridge warns once per item, *since 1.2.0*) |
| `removeItem(target, item, amount, metadata, slot)` | `ok, reason`; all or nothing: `false` when fewer pieces are there (`"not enough items"` for a player, on every inventory since 1.2.0, the framework's own inventory included). From a stash also over several stacks |
| `getItemCount(target, item)` | number; for a stash `false, reason` when it cannot be read (never `0`) |
| `canCarryItem(target, item, amount, metadata)` | boolean; for a stash also a reason (weight and slots of the stash) |
| `getItemLabel(item)` | label or `nil` (ox_inventory, qs-inventory) |
| `clearInventory(src)` | boolean |
| `getItems()` | `{ [name] = { label, weight, stack, image } }`, the item catalog, or `nil`; `image` is an address the NUI can load (`nui://ox_inventory/web/images/…`, `nui://qb-inventory/html/images/…`, `nui://qs-inventory/web/dist/images/…`) or `nil` |
| `getInventory(src)` | `{ { slot, name, label, count, weight, metadata } }` the player carries, or `nil` (ESX without ox_inventory: no `slot`) |
| `getInventoryFeatures()` | `{ stashes, contents, hooks, serverOnly }`: what the inventory in use can do beyond items; `contents` (since 1.2.0) = items of a stash can be read, added and removed; `serverOnly` (since 1.2.0) = a client is really kept out of a `serverOnly` stash: `true` with ox_inventory and qb-inventory 2.x, `false` with qb-inventory 1.x, lj-inventory, ps-inventory and qs-inventory, `nil` when a provider of your own does not say (`guardsStashes`) |
| `registerStash({ name, label, slots, maxWeight, personal, groups, serverOnly })` | boolean; `personal` = one compartment per character, `groups = { [job] = minimum grade }` locks it to jobs (`nil` = everybody). *Since 1.2.0* `serverOnly = true`: only `openStashForPlayer` opens it, after your own check (a house storage, loot); the client event of `openStash` is refused, ox_inventory refuses every other opening through an `openInventory` hook, qb-inventory 1.x, lj-inventory and ps-inventory get it closed again. qs-inventory lets a client open a stash by name through its own events, which te_bridge cannot see. `false` without stashes. Never touches the content of a stash that exists already |
| `clearStash(name)` | boolean; empties every compartment of the stash |
| `openStash(name)` (client) | boolean; opens a registered stash for the local player. ox_inventory checks the job itself, for every other inventory the bridge checks it on the server. Not for a `serverOnly` stash |
| `registerInventoryHook(event, fn)` | hook id or `nil` when the inventory does not have the event (ox_inventory: `createItem`, `swapItems`, `openInventory` …; qb-inventory 2.1 and newer: `swapItems`, since 1.2.0); removed when your resource stops |
| `getInventoryItems(target)` | `{ { slot, name, label, count, weight, metadata } }` (`weight` of the stack; use the field `slot`, not the key), `{}` = empty, `false, reason` when it cannot be read (up to 1.1.0 `nil`, and the reason never arrived) |
| `setItemMetadata(target, slot, metadata)` | boolean; metadata of a slot. Stashes with ox_inventory only, players with every inventory except the framework's own items |
| `getItemDefinition(name)` | the inventory's own item definition; without one, e.g. qb-inventory, the entry of `getItems` |
| `addVehicleItem(vehicle, item, amount, metadata)` | boolean; puts the item into the trunk of the vehicle (server entity). ox_inventory, qb-inventory 2.x |
| `getVehicleItemCount(vehicle, item)`, `removeVehicleItem(vehicle, item, amount)` | count in the trunk (`0` without trunks) and take out of it (boolean). ox_inventory, qb-inventory 2.x |
| `unloadInventory(id)` | drops a loaded inventory (trunk, glovebox, stash; id as the inventory names it) from memory, so the next opening loads the saved state; `false` without the function. ox_inventory; every other inventory only removes temporary stashes with it |
| `dropItems(coords, items, label)` | boolean; leaves `{ { item, amount } }` on the ground. ox_inventory only |
| `setInventoryBusy(busy)` (client) | boolean; keeps the local player out of the inventory and the weapon wheel (ox_inventory, qb-inventory) |
| `closeInventory()` (client) | boolean; closes the open inventory of the local player. ox_inventory, since 1.2.0 also qb-inventory, lj-inventory, ps-inventory |
| `closeStashForPlayer(src, name)` | *since 1.2.0*; closes a stash for a player who has it open, e.g. after he lost his key: an inventory checks the right only when a stash is opened. `true` = he has no access to it any more (ox_inventory refuses his moves until `openStashForPlayer` opens a `serverOnly` stash again, qb-inventory 2.x closes it on the server), `false` = only his client could be asked (qb-inventory 1.x, lj-inventory, ps-inventory when the client does not answer within 3 s) or the inventory cannot (qs-inventory). May wait, call it from a thread or an event |
| `addStashItem(stash, item, amount, metadata)`, `removeStashItem(stash, item, amount, metadata, slot)` | `ok, reason`; the same as `addItem`/`removeItem` with a stash |
| `setStashSlots(name, slots)` | boolean; changes the slots of a stash that is loaded already |
| `createTemporaryStash({ label, slots, maxWeight, items = { { item, amount } } })` | name of a temporary stash (a loot stash) or `false, reason` (up to 1.1.0 `nil`); `unloadInventory(name)` removes it. Server-only like `serverOnly` (since 1.2.0): open it with `openStashForPlayer` |
| `openStashForPlayer(src, name)` | boolean; opens a stash for a player from the server, without a job check (the caller checks); the only way into a `serverOnly` stash |

**Stashes per inventory** (since 1.2.0 the same on every one of them, before that the contents worked with ox_inventory only):

| | ox_inventory | qb-inventory 2.x | qb-inventory 1.x, lj-inventory, ps-inventory | qs-inventory | framework items |
|---|---|---|---|---|---|
| register, open, clear | yes | yes | yes | yes | no |
| list, count, add, remove, `canCarryItem` | yes | yes | yes, not while a player has it open | yes | no |
| personal compartments | yes | yes | yes | yes | no |
| slots, temporary stash, open from the server | yes | yes | yes | yes | no |
| metadata of an item in a stash | yes | no | no | no | no |
| item hooks | all of ox_inventory | `swapItems` (2.1 and newer) | no | no | no |
| trunk of a vehicle | yes | yes | no | no | no |
| checked against | its source | its source | their source | its documentation (closed source) | – |

- **Results across resources.** FiveM drops everything from the first `nil` on when an export answers. So an export that
  gives a reason starts with `false`, never with `nil`: `false, reason`. Check with `if not value`, not with `value == nil`,
  and write your own exports the same way.
- **Reasons** next to `false`: `not_supported` (the inventory gives no access; one warning in the console names it and
  the resource that asked), `unknown_stash`, `owner_required`, `not_enough`, `no_space`, `too_heavy`, `unknown_item`, `open`
  (legacy inventories: a player has it open), `busy`, `changed`, `database`, `refused`; ox_inventory also hands on its own.
- A stash exists for the bridge once it is registered. After a restart its content comes from the database; the first call
  may wait for that, so call from a thread or an event.
- **qb-inventory from May/June 2024** (the first weeks of 2.0, without the export `CreateInventory`) opens stashes, but gives no access to
  their contents: update it.
- **Legacy inventories** keep an open stash only in their own memory: while a player has it open, bookings answer `false, "open"`.
  They also cut a stash name at the first `-`: use names without one.

A function the inventory in use does not have answers the default (`false`, `0`, `nil`). Another
inventory script (qs-inventory, core_inventory …) plugs in as a provider of the area, see
[Integrations](#integrations).

### Panel

Reports and questions to the panel, used by te_staff: `notifyPlayerJoin`, `notifyPlayerDrop`,
`notifyCharLogin`, `notifyCharLogout`, `checkPlayerConnect`, `fetchMaintenance`, `logAction`,
`reportCreate`, … (full list in `te_bridge/server/panel/`, one file per area). Reports without an answer go through a
persistent queue and are delivered in order once the panel is reachable again. A `204` from the panel
means the module behind the route is switched off; the caller gets a neutral answer.

### Web services

Only te_bridge sends HTTP requests. A resource that needs a web service asks through
`externalRequest(target, { method, path, body, contentType }, cb)`; `cb(status, body, err)` gets the answer,
`status` 0 with `err` when the bridge refused the request or no answer came. Only the targets of the
setting `external` are reachable: the resource names one and a path below its `url` (no leading `/`, no
`..`), with one of its `methods` (default `GET`; a body only without GET, at most 64 KB).

```lua
exports.te_bridge:externalRequest("tebex", { path = "payments/" .. code }, function(status, body, err)
    -- status 200: body is the answer of Tebex
end)
```

A header value `convar:<name>` is read from that server convar (`convar:a|b`: the first one that is set), so
the key of a service is set in `server.cfg` (`set`, never `setr`) and never reaches the calling resource.
Built in: `tebex` (te_coinshop, `sv_tebexSecret`), `youtube` (te_phone, song titles), `fivemanage` (te_phone,
`te_phone_media_key` or `FIVEMANAGE_MEDIA_API_KEY`). In `config/config.lua` you can change these targets, not
add new ones.

### Config channel { #config-channel }

Since 1.2.0. A resource keeps blocks of settings (a list of garages, shops …) that the panel publishes **without a
file and without a restart**. One block = one `(resource, name)`; one publication = the whole block as a JSON snapshot
with its own revision. Only data goes through the channel, never code; the resource checks every value itself.

| Export | Use |
|---|---|
| `getConfig(resource, name)` | → `data, revision`: the block that counts, from the cache of te_bridge. `data = false`, `revision = 0`: no panel value, your own files count. `false, false, problem` when the game database cannot give it (keep what you have). Call from a thread |
| `reportConfig(resource, name, revision, ok, problem)` | what the resource did with a revision: `ok = true` → the panel shows it as taken, with a `problem` as taken without the parts it names; `ok = false` → the panel shows `problem`, the resource keeps its last valid revision. `problem`: a text or a list of texts, the panel shows one line each (500 characters in all, the rest is counted) |
| `publishFileConfig(resource, name, data)` | the block as your files define it (table or JSON text, at most 4 MB), at the start: the panel shows it next to its own value |
| `publishConfig(resource, name, data, author)` | a new revision written by the game server itself, e.g. an admin saving in game (te_hud presets): snapshot, revision that counts and announcement like a panel publication, numbered above the highest revision in the game database (the panel numbers above it in turn); the last 20 snapshots stay. → `revision`, or `false, problem`. Call from a thread |

The panel lists every block it finds in these tables on its page *Live configuration*, also one of a resource
without a panel module: such a block is edited there as JSON, and revisions from `publishConfig` show in its history
with their `author`. A panel form loaded before a newer revision was written is refused, so a save in game is never
overwritten unseen.

The event `te_bridge:configChanged(resource, name, revision)` (server, local) comes once per change: the panel calls
the signed route `/v1/config/changed` when it reaches the server, and it always leaves the notice `config.changed`
in the mailbox of the game database (`te_bridge_actions`), which reaches every server within a few seconds. Both carry
the same stamp; the bridge announces once. Every 5 minutes te_bridge compares `te_config_active` with its cache and
announces a change it missed — no resource polls its own settings.

The helpers in `imports/lib.lua` do all of that:

```lua
-- server side of your resource
TE.publishFileConfig('garages', Config.garages)
TE.onConfig('garages', function(data, revision)
    local garages = data and data.garages or Config.garages   -- nil = no panel value, the file counts
    local ok, problem = Garages.check(garages)
    if not ok then return false, problem end                  -- refused: keep the last valid list
    Garages.rebuild(garages)                                  -- then tell your clients (event, not GlobalState)
end)
```

The exports answer `false` instead of a leading `nil`: across resources FiveM drops every value after one. `TE.onConfig`
and `TE.publishConfig` turn it back into `nil`.

`TE.onConfig(name, fn)` runs `fn` at the start, after every change and after te_bridge started again, one call at a
time, and reports the result (`fn` returns nothing or `true` = taken, `true, problems` = taken without the invalid parts, `false, problem` = refused). `TE.publishConfig(name, data, author)` calls
`publishConfig` for the resource itself; `fn` then runs with the new revision. Names: letters, digits, `_`, `-`, `.`, at most
64 characters.

A resource with a settings table of its own (te_jobs, te_world: `*_settings` with `file_value`/`panel_value`) uses only
the event: the panel writes its table and sends the notice for `(resource, 'settings')`, `revision` is then `0`.

Tables in the game database (`te_bridge/sql/config.sql`, created at every start): `te_config_snapshot` (resource, name,
revision, data, SHA-256 `checksum`; the panel keeps the last 20), `te_config_active` (the revision that counts — `0` or
none = the file — and `applied_revision`, `applied_at`, `problem` from the resource), `te_config_file` (the file state).
te_bridge refuses a snapshot whose checksum does not match. Whoever can write to the game database can set
configurations this way — the same holds for the settings tables and the items already.

## Listen, do not poll

Every call of an export crosses the resource border, and its arguments and results are serialized on the
way. In a loop that runs every frame or every few hundred milliseconds that adds up to visible hitches.
So te_bridge and the te_* resources follow one rule:

- State (character, job, needs, money, duty, vehicle, inventory …) comes from events — the framework's,
  state bags or te_bridge's own (`te_bridge:playerLoaded`, `te_bridge:jobChanged`, `te_bridge:needsChanged` …) —
  into a cache. Getters read that cache.
- Reading on a timer is only a rare check against a missed event (seconds to minutes, never every frame),
  with a comment that names the event it backs up.
- A `Wait(0)` loop runs only while something really has to be drawn or checked every frame (a marker or
  prompt in range), and it calls no export directly; take the value from an event or from outside the loop.
- The core object of a framework (`GetCoreObject`, `getSharedObject`) is serialized as a whole on every call.
  Inside te_bridge only `shared/framework_object.lua` fetches it, once; your resource asks te_bridge.


Where each kind of state belongs:

| State | Way |
|---|---|
| framework state (job, money, needs …) | framework events into a cache in te_bridge, read through its exports and events |
| your own state per player (duty, rights, bans …) | state bags (`Player(src).state` on the server, `LocalPlayer.state` and `AddStateBagChangeHandler` on the client): replicated, right again after a reconnect, readable without an export |
| server-wide settings and switches | `GlobalState` |
| places (stashes, NPCs, blips, markers, target points) | a grid or zones like `lib.points`: only the player's cell is checked, `Wait(0)` only in range, otherwise a wait that grows with the distance |
| frequent fast changes (money, status) | bundle them (about 250 ms) and send only changes to the NUI |
| values without an event | a cache with a maximum age |

On the server: no database query on a timer, and writes are bundled. A check against missed events runs
rarely (minutes) and after a reconnect, a character change or a resource restart.

`src/test/js/framework-object.test.js` checks the last two points of the list above for every `te_*` resource.

## Integrations

te_bridge hands every job that another script does on the server — framework, inventory, messages,
fuel, keys, revive … — to one **area**. te_staff and your own scripts only call the export of the
area and never the script behind it. Which script an area uses is a setting in
`integrations` of `config.lua` ([Settings](bridge.md#settings)):

| Value | Meaning |
|---|---|
| `auto` (default) | the first known script of the area that runs (order below), else the fallback of the area; a few providers are only used when you name them (see `banking`) |
| a known name | exactly this script; if it does not run, the fallback and a console message |
| `none` | no script: only the fallback of the area, where it has one |
| `export:<resource>:<function>` | call this export with the arguments of the area |
| `event:<name>` | trigger this local event with the arguments of the area (on the side of the area) |

`export:`/`event:` stand in for the one function of an area; `framework`, `inventory`, `voice`,
`multijob`, `hud` and `minigame` need several functions and take a [provider](#your-own-provider) instead. If the chosen script fails, the fallback
runs (where there is one) and the console says so once. A script that starts after te_bridge counts as
soon as it runs.

### Areas

| Area | Side, export | Arguments for your export or event | Known scripts (order for `auto`) | Fallback |
|---|---|---|---|---|
| `framework` | server, the player and job exports above | — (provider only) | `qbox`, `qbcore`, `esx` | none |
| `inventory` | server, the inventory exports above | — (provider only) | `ox_inventory` (items, stashes, hooks), `qb-inventory`, `lj-inventory`, `ps-inventory` (items, stashes; qb-inventory 2.1 and newer also the hook `swapItems`), `qs-inventory` (items, stashes; its hooks `buyItem`/`swapItems` cannot cancel, so no hooks) | `framework` (item functions of ESX/QBCore; no stashes, no hooks) |
| `garage` | server, `removeWorldVehicle(plate)` and parking from the panel; `listGarages()` returns the garages a player's own vehicle may be parked in, `{ { name, label, type } }` (`type` = `car`, `boat` or `air`), empty without a script that lists them; `pickGarage(vehicleType, wanted?)` (*since 1.2.0*) returns the garage for a new vehicle `{ name, label, type, listed }`: `wanted` (your setting) unless it takes another type, else a central public garage, `nil` when nothing is known | `plate` (upper case, trimmed), returns `true` when a vehicle was removed | `te_garage` (also clears its own tracking), `qb-garages`, `qbx_garages`, `esx_garage` (list from version 2); each lists its public garages | `world` (all vehicles with the plate, needs OneSync; no list) |
| `revive` | server, `revivePlayer(playerId, { reason, bySrc })`; `getDownState(playerId)` returns `nil` while the player stands, else `downed`, `unconscious`, `cardiac_arrest` or `dead`; `medicalHoldsVoice(playerId)` is `true` while the medical script keeps the player muted | `playerId, options` | `esx_ambulancejob`, `qb-ambulancejob` | `native` (resurrects on the spot). Down state without an answer of the provider: the ped's health (`dead` at 0), *since 1.2.0* also the metadata `isdead`/`inlaststand` of QBCore and Qbox and the state bags `isDead`/`dead` |
| `log` | server, `log(event, level, actor, data, options)`; `options.resource` is set to the calling resource unless you set it. `warn` and `error` are always printed to the server console as well (`[<resource>] error: <data.message>`, without a message the event and its keys), with or without a log script; `debug` and `info` only go to the log script. `options.category` picks the Discord webhook (the general webhook takes entries that are no team action only from the setting `discordLog.minLevel` on, default `warn`); `options.team = { category, target, actor, targetInfo }` marks a team action, which is also stored in the panel ([Discord log and team actions](bridge.md#discord-log-and-team-actions)) | the same | `discord` (built in, only when set; webhooks also alongside another script unless `discordLog.alongside = false`) | none (`warn`/`error` still reach the console) |
| `ban` | server, `banPlayer(playerId, reason, data)` → `true` when banned or kicked, `false` when the player is not online; for scripts that catch a cheat | the same | `WaveShield` | `kick` (`DropPlayer` with the reason) |
| `logout` | server, `logoutPlayer(playerId)`, back to the character selection; `false` without a script | `playerId` | `ZSX_Multicharacter` | none |
| `immigration` | server, see [Immigration](#immigration); a provider only for what the bridge has to ask | `officerId, targetId, note` (admit), returns `true` or `false, code` | — | `events` (the three exports, nothing to admit with) |
| `society` | server, business accounts of jobs: `addSocietyMoney(job, amount, reason?)`, `removeSocietyMoney(job, amount, reason?)` (`false` when the account lacks the money; `reason` = statement text up to 128 characters, kept by `te_banking`, the other scripts have no field for it), `getSocietyMoney(job)` (`nil` = unknown) | `job, amount` (adding) | `te_banking` (one business account per job, *since 1.2.0*), `Renewed-Banking`, `qb-management`, `esx_addonaccount` (`society_<job>`) | none (nothing is booked, `false`) |
| `multijob` | server, `getMultijobs(identifier)` returns the list of the script or `nil` when no script runs or it failed; `addMultijob(identifier, job, grade)`, `removeMultijob(identifier, job)`, `setMultijobGrade(identifier, job, grade)` return the script's answer (`false` = refused), or `false` and a reason when no script runs or it failed (up to 1.1.0 `nil`); `getMultijobLimit()` is `nil` when unknown. te_staff hands the panel's job changes to it | — (provider only) | `qbx_core` (Qbox: `AddPlayerToJob`/`RemovePlayerFromJob`, a job already held is refused, limit = convar `qbx:max_jobs_per_player`) | none |
| `screenshot` | client, `uploadScreenshot(url, field, options, cb)` takes a picture of the game and uploads it (`options`: `encoding` jpg/png/webp, `quality` 0–1, `headers`); `cb(body)` gets the answer of the upload address, `false` = no screenshot script. For a camera app (te_phone) | — (provider only: `upload(url, field, options, cb)`) | `screenshot-basic` | none (no picture) |
| `vehicleprops` | client, `getVehicleProperties(vehicle)` → table in the common layout of ESX and QBCore (`plate`, `color1`, `modEngine`, `extras`, `neonEnabled`, `bodyHealth` …), `setVehicleProperties(vehicle, props)` | — (provider only: `get(vehicle)`, `set(vehicle, props)`) | `esx`, `qbcore` (also Qbox with its qb-core exports) | `native` (the same fields with natives) |
| `banking` | server, the bank account of a character and the money flow. Account: `getBankingFeatures()` → `{ provider, accounts, accountNumber, transfer, transactions, pin, invoices = { provider, create, list, pay } }` (what the chosen scripts can do; apps show only these parts), `getBankAccounts(src)` → `{ { id, number, type = personal, label, balance } }` (the framework's bank money), `getBankAccountNumber(src)`, `findBankAccount(number)` → server id of the online owner, `bankTransfer(src, target, amount, reason)` → `true` or `false, why` (`target` = server id or account number; the receiver must be online; `why` = `amount`, `self`, `offline`, `funds`, `failed`, `no_character`, `no_framework`), `getBankTransactions(src, limit)` → `{ { id, direction = in\|out, amount, reason, counterpart, time } }` (epoch seconds, `nil` = the script keeps no history), `checkBankPin(src, pin)` → `ok`, `wrong`, `default`, `locked` or `nil` (no PIN), `setBankPin(src, pin)`. Money flow: the local server event `te_bridge:transaction(entry)`, `entry = { source, character, job, account = cash\|bank\|black, direction = in\|out, amount, reason, resource, staff, at }` (te_economy writes its money flow from it); a banking script reports with `reportTransaction({ source, account, direction, amount, reason, resource, staff })`. Exactly one source counts: the framework's money events for the banking scripts and for `qb-core`/`esx`, only `reportTransaction` for `events` | — (provider only, see below) | `te_banking` (*since 1.2.0*: own account numbers, history, PIN, transfers to any account number, also to offline owners; found by `auto`), `Renewed-Banking` (account number = citizen id, history, writes transfers into its history), `qb-banking` (account number = citizen id, writes transfers into its statements; no export reads them), `esx_banking` (writes transfers into its history), `okokBanking` (history only), `qb-core` (QBCore/Qbox, `QBCore:Server:OnMoneyChange`), `esx` (ESX Legacy, `esx:addAccountMoney`/`esx:removeAccountMoney`) — none of them offers a PIN as an export. `auto` finds only `qb-core` (when the resource `qb-core` runs; Qbox provides that name); `esx`, `qb-core` on `qbx_core` alone and the banking scripts count every money change of the framework and are used only when the setting names them | `bridge` (framework bank money; only money changes through te_bridge's own `addMoney`/`removeMoney`/`setMoney` count) |
| `billing` | server, invoices: `createInvoice({ target, sender, society, label, amount })` → invoice id or `false` (`target`/`sender` = server ids, `sender` empty = the server, `society` = job whose business account gets the money; with te_banking a `sender` then needs the right to invoice for it, otherwise `false`), `getInvoices(src)` → `{ { id, label, amount, sender, society, status, created } }` or `nil`, `payInvoice(src, id)`; `getBankingFeatures().invoices` tells which of them work | the cleaned table (sending) | `te_banking` (*since 1.2.0*: sends, lists and pays; due in 7 days), `esx_billing` (sending only: listing and paying are callbacks of the player's own client there; a bill without sender and society is refused because nobody could pay it) | none (nothing sent) |
| `whitelist` | server, `whitelistChanged(discordId, whitelisted, reason, updatedBy)`: the panel changed its security whitelist, for scripts that keep their own copy | the same (`whitelisted` as boolean) | — | none (nothing is told) |
| `persistence` | server and client, `deleteVehicle(vehicle)` (tells the script, then deletes), `releaseVehicle(vehicle)` (only tells it) | `vehicle` | `AdvancedParking` | none |
| `notify` | client, see [Messages to the player](#messages-to-the-player) | the message table | `te_hud`, `ox_lib`, `esx`, `qbcore` | none |
| `announce` | client, `announce(data)`; server `announce(target, data)`, `-1` = everybody. A large announcement of a HUD script | `{ title, text, duration }` (milliseconds, default 20000) | `te_hud` | `notify` (shown as a message) |
| `voice` | server `setVoiceMuted(src, muted)`, `isVoiceMuted(src)` (`nil` = unknown); client `setVoiceListenTarget(serverId)` (hear from that player's position, `false` = own again), `getVoiceListenTarget()`. Used by te_staff while spectating. Radio: server `setRadioFrequency(src, channel, frequency)` puts a player on a secured frequency in a radio channel (`false` takes it away), client `setActiveRadioChannel(channel)` makes it the one to talk in (`false` = the one before); for team radios (te_arena). Radio device, for a radio script (te_radio) and a voice display (te_hud), frequencies as strings, `"0"` = none: server `setRadioRangeSecured(secured, from, to)`, `setRadioRangePermitted(src, permitted, from, to)`, `getRadioPermittedRanges(src)`; client `setRadioEnabled(on)`, `setRadioChannelFrequency(channel, frequency)`, `selectRadioChannel(channel)`, `setRadioChannelMuted`/`isRadioChannelMuted(channel)`, `setRadioChannelVolume`/`getRadioChannelVolume(channel)` (0–1), `setRadioTalking(talking, channel)`, `getVoiceState()`. The provider's events arrive as local events `te_bridge:voice:ready`, `:plugin`, `:range`, `:talking`, `:micMuted`, `:megaphone`, `:radioEnabled`, `:radioChannel`, `:radioFrequency`, `:radioTalking`, `:radioReceiving`, `:radioVolume`, `:radioMuted` (client) and `te_bridge:voice:radioFrequency(src, channel, frequency)` (server); arguments in `integrations/areas/voice.lua`. Phone calls, for a phone script (te_phone): server `setPhoneCall(a, b, on, oldEffect)`, `setPhoneSpeaker(src, on)`, `setPhoneMuted(src, muted)`; client `isPlayerTalking(serverId)` (`nil` = unknown). *Since 1.2.0:* `getVoiceFeatures()` (both sides) tells what the running voice script can do, `plugin` uses a fixed vocabulary, and nothing is required of a provider any more; see [Voice scripts](#voice) | — (provider only) | `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip` (*since 1.2.0*; `auto` tries them in this order) | none (nothing happens) |
| `fuel` | client, `setFuel(vehicle, level)` | `vehicle, level` (0–100) | `ox_fuel`, `LegacyFuel`, `cdn-fuel`, `ps-fuel`, `lc_fuel`, `okokGasStation`, `Renewed-Fuel` | `native` (`SetVehicleFuelLevel`) |
| `repair` | client, `repairVehicle(vehicle)`, keeps the fuel level | `vehicle` | — | `native` (`SetVehicleFixed` and the health values) |
| `keys` | client, `giveKeys(vehicle)` for the local player; server, `secureVehicle(netId, owner?)` puts a vehicle under the key system (owner = character id or `job:<name>`, none = nobody has a key), `removeKeys(netId, characterId)` takes a key away, both `false` when the key script cannot; `hasKey(netId, characterId)` (since 1.2.0) asks the key script: `true`/`false`, `nil` when it cannot tell | `vehicle, plate, model` | `te_garage` (also the server functions), `qb-vehiclekeys`, `wasabi_carlock`, `qs-vehiclekeys`, `MrNewbVehicleKeys`, `Renewed-Vehiclekeys`, `cd_garage` | none |
| `clothing` | client, `openClothing()` opens the full menu of the script (with `esx_skin` and `qb-clothing` the whole character editor); `openOutfitMenu()` only clothes, for cloakrooms (`esx_skin`: restricted saveable menu with the clothing parts, `qb-clothing`: saved outfits, `crm-appearance`: its store menu; an `export:`/`event:` provider opens its normal menu); both `false` without a script | none | `crm-appearance`, `qb-clothing`, `esx_skin` | none |
| `needs` | client, `fillNeeds()` fills hunger and thirst; `getNeed(name)` (0–100, `nil` = unknown, answered from a cache) and `setNeed(name, percent)` for `hunger` and `thirst`; local client event `te_bridge:needsChanged(changes)`, one table per report of the framework with every need that changed by at least 0.5 points (always for 0 and 100), e.g. `{ hunger = 87.5 }` — listen to it instead of calling `getNeed` in a loop (te_staff keeps both while on duty, te_hud shows them). A handler that answers with `setNeed` needs a margin and a rate limit: the framework reports the set back as a change | none (`export:`/`event:` only stand in for filling) | `esx_status`, `qb-smallresources` | none |
| `invincible` | client, `setInvincible(enabled)`, for medical scripts with their own injuries | `enabled` | — | none |
| `target` | client, `addTargetPoint(key, coords, options)`, `removeTargetPoint(key)`, `removeTargetPoints(prefix)`. `options = { { name, icon, label, distance, canInteract, onSelect } }`. The bridge hides an option while its `canInteract` answers `false` or (*since 1.2.0*) `nil`, and while the own player is down, unless the option says `whenDown = true` (*since 1.2.0*). It puts an invisible object at the point and hands it to the target script; keys belong to your resource and its points go when it stops. Also `addTargetEntity(entity, options)`/`removeTargetEntity(entity)` for an entity (*since 1.2.0* several resources may add options to the same entity: the target script shows all of them, adding again replaces only your own options, removing them or stopping your resource leaves those of the others; the prompt fallback offers allowed options with `canInteract` before those without), `addTargetModels(key, models, options)`/`removeTargetModels(key)` for every ped, object or vehicle of these models and `addTargetVehicles(key, options)`/`removeTargetVehicles(key)` for every vehicle (option `bones`, e.g. `{ "boot" }`: only at the nearest of these bones, with ox_target and with the key prompt; qb-target offers it all around); while the player sits in a vehicle the key prompt offers options on vehicles, his own included, only with `inVehicle = true` (points, peds and objects stay, for drive-up counters); there `canInteract(entity)` and `onSelect(entity)` get the entity. Read-only for tools (remote tests, debugging), *since 1.2.0*: `listTargets(coords?, radius?)` → everything registered here within `radius` (default 10 m) of `coords` (default the own ped), closest first, `{ { kind = point|entity|models|vehicles, owner, key, entity, coords, distance, options = { { index, name, label, icon, distance, measured, canInteract, onSelect } } } }` (`distance` = reach, `measured` = how far the option is now; models and vehicles: the closest matching entity); calling `canInteract(entity)` and then `onSelect(entity)` of an option does what a click in the target script does | — (provider only: `addEntity(entity, options)`, `removeEntity(entity)`) | `ox_target`, `qb-target` | `prompt` (key prompt `[E] …` through the area `textui` within `distance`, measured to the nearest bone of `bones`, else to the outside of a large model or the middle of a small one, never through a wall; the closest place comes first with everything registered there (points, entities, models of all resources within 0.75 m), then the other places in reach, so no option gets lost behind another; an option with `first = true` leads its place; hidden and without effect while a window has the NUI focus or the pause menu is open; several allowed options: the first one named, E opens a menu through the area `menu`). *Since 1.2.0* the setting `interaction` (`auto`, `target`, `prompt`; panel > `Config.interaction`, published as `GlobalState.teInteraction`) can force the prompt while a target script runs; it changes live ([interaction style](bridge.md#interaction)) |
| `menu` | client, `showMenu({ id, title, options = { { title, description, icon, disabled, onSelect } } })`, `false` without a script. `icon` is a Font Awesome name as ox_lib takes it (`"fa-solid fa-car"`); te_hud maps common names onto its own icon set and leaves out the rest | the cleaned-up menu | `te_hud`, `ox_lib`, `qb-menu` | none |
| `hud` | client, small permanent displays: `registerHudModule(id, { label, kind = "chip" \| "text", icon, text, color })`, `setHudModule(id, values)` (`false` = the HUD does not know the id, register again), `removeHudModule(id)`. Displays belong to your resource and go when it stops. `setHudHidden(hidden)` hides the whole HUD, `isHudHidden()` | — (provider only) | `te_hud` | `text` (text lines at the bottom of the screen; hiding switches off these lines and the minimap; the minimap is only shown again if te_bridge hid it, so a HUD script that hides it itself keeps control) |
| `progress` | client, `progress({ duration, label, canCancel, disable = { move, car, combat }, anim = { dict, clip, flag } \| { scenario } })` waits and returns `true` when the bar ran through; `cancelProgress()` ends a running bar from outside | the cleaned-up table, returns `true`/`false` | `te_hud`, `ox_lib`, `progressbar` | `native` (label with the seconds left, X cancels) |
| `minigame` | client, `playMinigame(round, { title, anchor, leash })` waits and returns `{ won, score, why }`; `stopMinigame(why)`. The caller deals the round on its server and checks the result there; without a script `why = "silent"` | — (provider only) | `te_hud` | none |
| `dispatch` | server, `dispatch({ title, text, coords, code, kind, priority, location, jobs, agency, fields })`; `registerWeapon({ serial, weapon, label, identifier, ownerName, issuer, note })` enters a weapon in the register of a police MDT (`false` without one; no built-in script has one) | the cleaned-up table | `cd_dispatch` (client event `cd_dispatch:AddNotification` to the jobs of the call) | `notify` (message and a blip for a minute to every player whose job is in `jobs`) |
| `licenses` | server, `hasLicense(owner, type)` (`nil` = unknown), `getLicenses(owner)` → `{ { type, issuedAt, expiresAt, issuedByName, soon } }`, `getLicenseHolders(type)` → `{ { identifier, name, expiresAt, soon } }`; *since 1.2.0* `grantLicense(owner, type)`, `revokeLicense(owner, type)` → `true`, or `false` and why (`invalid`, `unsupported` = no script or it cannot, `offline`, `refused`, e.g. a type esx_license does not know); they check no right, that is up to the caller; `owner` = server id or character id | `owner, type` (has) | `qbcore` (metadata `licences` of QBCore/Qbox), `esx_license`; both online players only, no holders list | none |
| `duty` | server, `isOnDuty(src)`, `getOnDutySources(jobs)` | `job`, returns the character ids on duty in it (`nil` = ask the framework) | — | `framework` (the duty flag of the job) |
| `weather` | server, `getWeather(x, y)` (or a vector) → `{ weather, temperature, name, forecast, places, wind, heat, minute }` where the player is; `weather` is a GTA weather type in capitals, the rest is `nil` or empty when the script does not know it; `nil` without a weather script. The weather app of te_phone uses it | `x, y`, returns that table (only `weather` needed) | `te_weather`, `qb-weathersync` (`getWeatherState`; cd_easytime, vSync and Renewed-Weathersync document no read export: `export:`) | none |
| `prices` | server, *since 1.2.0*: one catalogue for every caller. `getPrice(key)` → whole number from 0 or `nil` (no price: take your own or treat the service as off), keys `<resource>:<item>`, e.g. `te_banking:card`; `getItemPrice(item, context)` → a price above 0 (rounded to cents) or `nil` (the caller keeps its own price), `context = { resource, merchant, account, source }`, all optional, used by te_sellshop; optional `seedPrices({ { key, price, label } })` hands starting values to a provider with `seed(entries, resource)`, which adds only missing keys (returns how many were handed over, 0 without such a provider) | `price(key, context)`, returns a number | `te_economy` (*since 1.2.0*; maps `<resource>:<name>` to `<resource>.<name_in_snake_case>` and an item name to `items.<item>`), a price catalogue of your own with `export:` | none (`nil`) |
| `admin` | server, *since 1.2.0*: where players find the [admin tools](#admin-tools) of your resources; `openAdminHub(src)` (command `/teadmin`) | `src`, returns `true` when it showed an entry point | `te_staff` (items of its bottom bar, a tool's page inside the menu; only for a player with a staff session; may let a staff right count) | `hub` (te_bridge's own list in TE UI 5) |
| `anticheat` | server, `anticheatGrace(src, seconds)`: the anti-cheat looks away while your script gives or takes weapons itself | `src, seconds` | `WaveShield` | none |
| `textui` | client, `showTextUI(text)`, `hideTextUI()`: a hint that stays until hidden; text only, the provider places it the same way for every resource | — (provider only: `show(text)`, `hide()`) | `te_hud`, `ox_lib` | `native` (GTA help text) |
| `input` | client, `inputDialog(title, { { label, type = "input" \| "number" \| "textarea", default, min, max, required } })` returns the values in field order or `nil`; `confirmDialog({ title, text })` returns `true` when confirmed | — (provider only: `input(title, fields)`, `confirm(data)`) | `te_hud`, `ox_lib` | `native` (on-screen keyboard, E / Backspace) |
| `skillcheck` | client, `skillCheck({ "easy" \| "medium" \| "hard", … })`, one entry per round, `true` when every round was hit | — (provider only: `run(rounds)`) | `te_hud`, `ox_lib` | `native` (bar with a zone in the accent colour of the UI theme, E inside it hits) |

```lua
integrations = {
    fuel = "LegacyFuel",
    repair = "export:my_mechanic:RepairVehicle",
    keys = "event:my_keys:give",
}
```

`getIntegration(area)` (server and client) returns the provider an area uses right now.

### What is in use

The server console command `te_bridge integrations` prints one line per area: the setting, what
answers (provider, resource and version), and whether the fallback answers and why. The same list goes
to the panel with every connection test and is shown under **Settings → Servers → Detected in game**;
it also names the optional functions the provider has (`functions`), from which the panel learns, for
example, whether the inventory has stashes.
At start the console names every setting that does not work (a fixed script that is not started, an
unknown value, a provider for an unknown area).

### Running resources

The bridge also reports which resources run, with the `version` of their manifest
(`te_bridge/server/status/running.lua`): read once at start, then kept up to date by `onResourceStart` and
`onResourceStop`. The list is part of the health answer (`resources: [{ name, version, bridgeMin, compatible, folder }]`,
`bridgeMin` and `compatible` only for a resource with the manifest entry `te_bridge_min`, [Versions](#versions); `folder`
*since 1.2.0* = the path of the resource below the server's `resources` folder, e.g. `[te]/te_garage`, missing for a
resource outside of it; the panel finds the folder of a one-click update by it) and, after a
change, goes to the panel through the event queue (`POST /api/fivem/server/resources`, bundled 15 seconds
after the last start or stop, also once after the bridge starts). The panel chooses the profiles of its
[game database mapping](game-database.md#which-profiles-apply) by this list.

### Messages to the player

`notify` shows a short message to a player, on the server as `notify(src, data)` and on the client as
`notify(data)`. `data = { title, text, kind, duration }`; `kind` is `success`, `error`, `warning` or
`info`, `duration` in milliseconds. The server sends the message to the client of the player, which
shows it with the provider of the area `notify`. te_staff sends all its messages this way.

After every message the client fires the local event `te_bridge:notified(data, shown)` (since 1.2.0): the cleaned-up
message and whether a provider took it. For scripts that log or test what a player saw; it changes nothing.

| Value | Shown by |
|---|---|
| `auto` (default) | ox_lib when it runs, else the notification of the framework |
| `ox_lib` | `ox_lib:notify`, at the place of the setting `notifyPosition` (default `center-right`, clear of the top right corner where framework HUDs show logo, money and job; `top-right`, `top`, `top-left`, `center-left`, `bottom-right`, `bottom`, `bottom-left`; `""` = ox_lib's own default) |
| `esx` | `esx:showNotification` |
| `qbcore` | `QBCore:Notify` (also Qbox) |
| `none` | nothing |
| `event:<name>` | your own client event, e.g. `event:my_hud:notify`; it gets the table `{ title, text, kind, duration, id, sound }` |

### Immigration

Immigration (a new character waits until an officer lets them in) works with any immigration script. The
script tells te_bridge what happens through three exports; add one line each where it starts the waiting,
lets a player in and switches an officer's duty:

| Export | Arguments | Returns | When |
|---|---|---|---|
| `immigrationStarted(playerId)` | server id of the waiting player | `true`, `false` when the player is not online | the player waits for immigration now (puts them on the panel's waiting list) |
| `immigrationCompleted(playerId, options)` | server id of the player let in; `options = { officer = officerId, note = "…" }`, `officerDiscordId` instead of `officer` works too | `true` when reported, `false` when the player is not online or no officer's Discord id is known | an officer let the player in — also when the panel triggered it |
| `immigrationOfficerDuty(playerId, onDuty)` | server id of the officer, `true` (on duty) or `false` (off) | `true`, `false` when the player is not online | an officer goes on or off immigration duty |

All three are server exports; call them on the server side of your script. A disconnect needs no call.

te_bridge resolves character, license and the officer's Discord id itself and reports them to the panel
through the queue. Duty is sent as the full list of officers on duty, on every change and every few minutes
as a safety net; a player who disconnects leaves both lists. Without these exports the panel reads who waits
from the game database ([schema mapping](game-database.md#immigration)), without live waiting times and
without duty times.

The **Admit** button of the panel needs a [provider](#your-own-provider) that asks the script, because only
the script knows how to let someone in. Its `admit(officerId, targetId, note)` returns `true`, or `false` and
an error code: `officer_offline`, `target_offline`, `not_loaded`, `already_admitted`, `busy`, `failed` (any
other text is shown as it is). Scripts with a "only after immigration" rule ask `isImmigrationDone(playerId)`:
`true`/`false` from the provider's optional `isAdmitted(playerId)`; without it `false` while the player waits
(`immigrationStarted`), otherwise `nil` (unknown). The script reports the admission with `immigrationCompleted` as usual; one
that comes within a few seconds of the button counts as an admission from the panel. Two optional functions
make the lists exact: `waitingPlayers()` (the script's own waiting list, entries
`{ id, identifier, characterName, discord, sessionSeconds }`) and `isOnDuty(playerId)` (heals a missed duty
change).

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
-- in my_immigration, server side
exports.te_bridge:immigrationStarted(playerId)
exports.te_bridge:immigrationCompleted(playerId, { officer = officerId, note = note })
exports.te_bridge:immigrationOfficerDuty(officerId, true)
```

Without a provider, `immigration = "export:my_immigration:Approve"` in `config.lua` does the same for the
button, as long as the export takes `(officerId, targetId, note)` and returns `true` on success.

### Voice scripts { #voice }

*Since 1.2.0.* Four voice scripts are built in. Under `auto` the first one that runs wins: `yaca-voice` →
`saltychat` → `pma-voice` → `mumble-voip` (folder `mumble-voip` or `mumble-voip-fivem`; it steps aside while
`pma-voice` runs, because pma-voice provides that name). Fix one with `integrations.voice = "<name>"`. There is no
fallback: without a voice script every export returns `false` or `nil`.

`getVoiceFeatures()` (client and server) → `{ provider, mute, listen, teamRadio, radioDevice, secureRanges, channels,
channelMute, volume, radioTalk, talking, state, phone, phoneSpeaker, phoneMute, phoneOldEffect, pluginState, events }`.
`listen` is `"target"` or `false`; `secureRanges` is `"voice"` (the voice script enforces them), `"bridge"` (te_bridge
removes a player without a permit right after the join, and everybody without one when a range gets secured) or `false` (only kept for `getRadioPermittedRanges`);
`channels` is the number of radio channels connected at the same time (`nil` = no limit); `volume` is `"channel"`,
`"global"` or `false`; `pluginState` is `true` when the script has a client plugin (TeamSpeak: yaca-voice, SaltyChat) whose
connection `plugin` reports, a voice display shows a "not connected" hint only then; `events` is `{ [name] = true }` for every client event `te_bridge:voice:<name>` the script fires.
Without a voice script `provider` is `nil` and every flag `false`. Resources read it to show a hint instead of a
broken button.

`plugin` (event and `getVoiceState().plugin`) always uses these words: `IN_INGAME_CHANNEL` (voice works),
`IN_EXCLUDED_CHANNEL`, `CONNECTED` (connected, wrong channel), `NOT_CONNECTED`, `OUTDATED_VERSION`, `WRONG_TS_SERVER`.

✓ = supported · ◐ = in part · — = not supported (the export returns `false`/`nil`)

| | yaca-voice | SaltyChat | pma-voice | mumble-voip |
|---|---|---|---|---|
| Version | 3.3.2 – 3.6.1 | 1.2.4 | v7.0.0 and later | 1.5.5 |
| Mute (`setVoiceMuted`) | ✓ | — (its only way also makes the player deaf) | ✓ Mumble natives, state bag `muted` | — |
| Listen from a player (`setVoiceListenTarget`) | ✓ | — | — (pma-voice's own listener mode hears everybody while spectating) | — |
| Team radio (`setRadioFrequency`) | ✓ | ◐ on the primary channel | ◐ replaces the one channel for the match | ◐ replaces the one channel |
| Radio channels at once | any | 2 (selected = primary, last other = secondary) | 1 (selected) | 1 (selected) |
| Channel names | frequency | `te_<frequency>` | frequency as number | frequency × 1000 (`911.5` → `911500`) |
| Secured ranges | ✓ voice script | ◐ te_bridge | ◐ te_bridge | — |
| Mute per channel | ✓ | — | — | — |
| Volume | per channel | one for the radio | one for the radio | — |
| Talking by script (`setRadioTalking`) | ✓ | ◐ primary/secondary | ◐ selected channel | — |
| Calls (`setPhoneCall`) | ✓ also old-phone effect | ✓ | ✓ | ✓ |
| Speaker, mute in calls | ✓ | — | — | — |
| `isPlayerTalking` | ✓ | ✓ | ✓ | ✓ |
| Events | all | ready, plugin, range, talking, micMuted, megaphone, radioEnabled, radioChannel, radioFrequency, radioTalking | ready, plugin, range, radioEnabled, radioChannel, radioFrequency, radioTalking, radioReceiving, radioVolume | ready, plugin, radioEnabled, radioChannel, radioFrequency |

SaltyChat needs TeamSpeak 3 with its plugin on every client. Its `SetPhoneSpeaker` has no effect in 1.2.4, so the
speaker counts as unsupported. yaca-voice 3.6 adds "ghosting" for spectators; te_bridge does not use it.

### Your own provider

A provider is a Lua file in `te_bridge/custom/` (loaded on server and client, after the built-in
areas). It registers with `Integrations.provide` and must have the required functions of its area;
otherwise the console says which one is missing and the provider is not used.

```lua
-- te_bridge/custom/my_garage.lua
Integrations.provide("garage", {
    id = "my_garage",                  -- the value for config.lua
    resources = { "my_garage" },       -- runs when one of them is started
    priority = 1,                      -- before the built-in ones under auto (default 100)
    -- autoResources = {},             -- optional: what auto looks for (default: resources; {} = only by name)
    removeWorldVehicle = function(plate)
        return exports.my_garage:Despawn(plate)
    end,
})
```

| Area | Required functions | Optional |
|---|---|---|
| `framework` | `getCharacter`, `getSourceByCharacterId`, `getLoadedSources`, `getJob`, `setJob`, `jobExists`, `getJobs`, `accounts`, `getMoney`, `addMoney`, `removeMoney`, `setMoney`, `vehicles`, `vehicleOwnerValues` (see the adapters in `server/framework/`) | `inventory`, `registerItems`, `registeredItems`, `jobMembers`, `saveJob`, `deleteJob`, `getGang`, `removeOfflineMoney` |
| `inventory` | `addItem`, `removeItem`, `getItemCount` | `canCarryItem`, `getItemLabel`, `clearInventory`, `getItems`, `getInventory`, `addVehicleItem(vehicle, item, amount, metadata)`, `getVehicleItemCount(vehicle, item)`, `removeVehicleItem(vehicle, item, amount)`, `dropItems(coords, items, label)`, `setBusy(busy)` (client); stashes `registerStash(stash)`, `openStash(name)` (client), `clearStash(name)`, `openStashFor(src, stash, owner)` (inventories that open on the server); hooks `registerHook(event, fn)`, `removeHook(id)`, `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)`, `unloadInventory(id)`; stash contents `addStashItem`, `removeStashItem`, `canCarryStashItem` (each `ok, reason`), `stashContents()`, `setStashSlots`, `createTemporaryStash`, `forceOpenStash(src, name)`, `close()` (client) |
| `notify` | `show(data)` | |
| `fuel` | `set(vehicle, level)` | |
| `repair` | `repair(vehicle)` | |
| `keys` | `give(vehicle, plate, model)` (client) | `secure(netId, owner)`, `removeKeys(netId, characterId)`, `hasKey(netId, characterId)` (server) |
| `persistence` | `release(vehicle)` | |
| `garage` | `removeWorldVehicle(plate)` | `listGarages()`, `describeVehicle(vehicle)` (*since 1.2.0*: `vehicle` = `{ plate, type, status = "stored"\|"impound", garage, legacyGarage, legacyJob, impoundGarage }` with the raw columns, returns `{ garage?, place }` or `nil`, for `getOwnedVehicles`), `garageColumn` (text: the column of the vehicle table your script reads the garage from) |
| `revive` | `revive(playerId, options)` | `downState(playerId)`, `holdsVoice(playerId)` |
| `announce` | `show(data)` | |
| `voice` | — (*since 1.2.0*; before: `setMuted`, `isMuted`) | `setMuted(src, muted)`, `isMuted(src)`, `setListenTarget(serverId)`, `getListenTarget()`, `setRadio(src, channel, frequency, previous)`, `setActiveRadio(channel)` (client); radio device: `secureRange(secured, from, to)`, `permitRange(src, permitted, from, to)`, `permittedRanges(src)` (server), `enableRadio(on)`, `setFrequency(channel, frequency)`, `selectChannel(channel)`, `muteChannel(channel, muted)`, `isChannelMuted(channel)`, `setVolume(channel, volume)`, `getVolume(channel)`, `radioTalking(talking, channel)`, `state()` (client); phone calls: `phoneCall(a, b, on, oldEffect)`, `phoneSpeaker(src, on)`, `phoneMute(src, muted)` (server), `isTalking(serverId)` (client); a table `features` corrects what `getVoiceFeatures()` derives from the functions (keys as there, `events` = list of event names) |
| `log` | `write(event, level, actor, data, options)`; `options` also carries `team`, `category` and `people` (actor and target with name, server id, Discord ID, character) | |
| `ban` | `ban(playerId, reason, data)` | |
| `logout` | `logout(playerId)` | |
| `immigration` | | `admit(officerId, targetId, note)`, `waitingPlayers()`, `isOnDuty(playerId)`, `isAdmitted(playerId)` |
| `clothing` | `open()` | `outfit()` (clothes only) |
| `needs` | `fill()` | `get(name)`, `set(name, percent)` |
| `invincible` | `set(enabled)` | |
| `target` | `addEntity(entity, options)`, `removeEntity(entity)` | `addModels(models, options, prefix)`, `removeModels(models, options, prefix)`, `addVehicles(options, prefix)`, `removeVehicles(options, prefix)` |
| `menu` | `show(menu)` | |
| `hud` | `register(id, def)`, `set(id, values)` (`false` for an unknown id), `remove(id)` | `hide(hidden)`, `isHidden()` |
| `progress` | `run(data)` | `cancel()` |
| `textui` | `show(text)`, `hide()` | |
| `input` | `input(title, fields)`, `confirm(data)` | |
| `skillcheck` | `run(rounds)` | |
| `screenshot` | `upload(url, field, options, cb)` | |
| `vehicleprops` | `get(vehicle)`, `set(vehicle, props)` | |
| `society` | `add(job, amount)` | `remove(job, amount)`, `get(job)` |
| `banking` | | `accounts(src)`, `accountNumber(src)`, `findAccount(number)` → server id, `transfer(src, target, amount, reason)` (a whole transfer of its own, else te_bridge moves the money), `record(from, to, amount, reason)` (history of a transfer te_bridge made), `transactions(src, limit)`, `checkPin(src, pin)`, `setPin(src, pin)`; field `observes` = which money events count (`qb-core`, `esx`, `events`, `bridge`; default the id) |
| `billing` | `create(invoice)` | `list(src)`, `pay(src, id)` |
| `minigame` | `play(round, options)`, `stop(why)` | |
| `dispatch` | `dispatch(data)` | `registerWeapon(data)` |
| `licenses` | `has(owner, type)` | `list(owner)`, `holders(type)`, `grant(owner, type)`, `revoke(owner, type)` (→ `true` or `false, why`) |
| `duty` | `onDuty(job)` | |
| `weather` | `current(x, y)` | |
| `prices` | `price(key, context)` | `seed(entries, resource)` |
| `admin` | `open(src)` | `hasRight(src, right)`, `hasTool(src, key)` |
| `anticheat` | `grace(src, seconds)` | |
| `multijob` | `getJobs(identifier)`, `addJob(identifier, job, grade)`, `removeJob(identifier, job)`, `setGrade(identifier, job, grade)` | `maxJobs()` |
| `whitelist` | `changed(discordId, whitelisted, reason, updatedBy)` | |

A provider with the `id` of a built-in one replaces it. Client areas run on the client; the server
still loads the file, so it knows the provider for the console command and the panel.

## Signed requests

Both directions sign every request with the bridge key (HMAC-SHA256); the key itself never travels.

| Header | Value |
|---|---|
| `X-TE-Timestamp` | Unix time in seconds |
| `X-TE-Nonce` | 8–64 characters `[A-Za-z0-9-]`, new for every request |
| `X-TE-Signature` | lowercase hex `HMAC-SHA256(key, text)` |

```
text = "TE1" \n METHOD \n path-with-query \n timestamp \n nonce \n hex(SHA-256(body))
```

`path-with-query` is the raw path after the base address, exactly as sent: `/api/fivem/player/join`
after `te_bridge_url`, `/v1/player/kick?source=1` after the bridge URL (FiveM passes it to the
resource without `/te_bridge`). A request whose timestamp is more than 120 seconds off, or whose nonce
was already seen, is refused with `401` — keep the clocks of panel and game server in sync (NTP).

The panel answers a refusal with `{"error": "…", "code": "…"}`: `UNAUTHORIZED` and `CLOCK_SKEW` (`401`,
signature or clock), `REPLAY` (`401`), `FORBIDDEN` (`403`, the sender address is neither the bridge host nor
an allowed sender, [te_bridge](bridge.md#panel-in-docker-behind-nat-or-a-proxy)), `TOO_MANY_REQUESTS` (`429`).
The event queue of te_bridge keeps a report on `401` and `FORBIDDEN` (setup questions).

Every configured server may call the panel. Routes for rights and settings (groups, ranks, connect check,
maintenance, bans and warnings, team actions) answer every server; routes for player data (joins, player
list, positions, characters, duty, reports, anti-cheat events) answer a server other than the main server
with `204` and keep nothing, so its event queue counts the report as delivered
([Servers](servers.md#several-servers)). Panels before this change answered `403 NOT_MAIN_SERVER`; te_bridge
still drops such a report quietly.

te_bridge itself answers a request from an address outside `te_bridge_allowed_ips` with `403` and
`{"error": "Forbidden", "address": "<address it saw, without port>"}`, before it looks at the signature; a
request with a wrong or missing signature gets `401` and `{"error": "Unauthorized"}`.

Test vectors (key `test-bridge-key`, timestamp `1764633600`, nonce `0123456789abcdef`):

| Method, path, body | Signature |
|---|---|
| `GET`, `/v1/player/kick?source=1&reason=Test+kick`, empty | `e8a25f24207e277c2e4633404a7540d761bb2b6983f0ae99069dadab6eb26fcb` |
| `POST`, `/api/fivem/player/join`, `{"playerName":"Max"}` | `f768c0a2c14ec69df9c500e70ed7cc712f74a74a842f415657dc56341c2ed0b4` |

The SHA-256 of the empty body is `e3b0c442…b855`, of `{"playerName":"Max"}` it is
`abb43c9ba026caf0aca2e6b10f26aa9947404147b86414aef302cc44fd33d65e`.

## Routes of the bridge

The panel calls `GET <bridge URL>/v1/...` with query parameters. `/v1/server/health`,
`/v1/server/panel-check` (the bridge calls `GET /api/fivem/server/health` of the panel and answers
`{ status, code, url }`: the status it got, `0` without an answer within 5 seconds, for **Test connection**),
`/v1/vehicle/store`, `/v1/vehicle/plate`, `/v1/immigration/*`, `/v1/multijob/*` (`add`, `remove`,
`grade`, `active`, `limit`), `/v1/jobs/online` (`{ characters = [ { id, job, grade } ] }`: online characters with their
live job, for the member counts of the panel) and `/v1/ui/theme` (the panel changed the [UI theme](#ui-theme): the bridge
answers `{ ok = true }` and fetches `GET /api/fivem/server/ui-theme` again) and `/v1/config/changed` (`resource`, `name`,
`stamp`: a block of the [config channel](#config-channel) changed, answer `{ success = true }`, `400` for an invalid
name) are answered by the bridge. `/v1/apps/mail/address` (`address`) and `/v1/apps/mail/send` (`sender`, `to`,
`subject`, `message`, `key`; *since 1.2.0*) hand over to te_apps: mail from a program outside the game that holds the key of the
server, `403` while `Mail.api.enabled` of te_apps is off, `503` while te_apps does not run. *Since 1.2.0* the bridge asks te_jobs (`/v1/jobs/save`, `delete`, `settings`, `point`,
`point/delete`, `faction-ban/set`, `faction-ban/remove`) and te_world (`/v1/world/save`, `/v1/world/delete`) itself, and answers
`/v1/stash/remove-item` and `/v1/security/whitelist/update`; none of them needs te_staff. `/v1/player/kick`,
`/v1/player/relog` and `/v1/server/message` go to te_staff while it runs, otherwise the bridge does them. All others are
functions of te_staff and answer `503` while it does not run. A business rejection (job slots full, inventory full)
comes as `409`, so the panel can tell it from an unreachable server.

## Layout of the resource

| Folder | Content |
|---|---|
| `config/` | `config.default.lua` and the operator's `config.lua` ([Settings](bridge.md#settings)) |
| `shared/` | the settings loader (export `loadConfig`), the warning about replicated secrets and the UI theme (defaults, checks, merge) |
| `integrations/` | `registry.lua` (the one registry) and one file per area in `areas/` |
| `custom/` | the operator's own providers |
| `server/core/` | convars, logging, HTTP with the signature, SHA-256/HMAC, database, own tables, mailbox, event queue |
| `server/framework/` | detection and the adapters for ESX, QBCore and Qbox, character key format |
| `server/api/` | the framework-neutral exports: players, vehicles, inventory |
| `server/panel/` | calls and reports to the panel, one file per area, each with its exports; `uitheme.lua` publishes the UI theme |
| `server/routes/` | the routes the panel calls: answered by the bridge (`bridge.lua`, `stash.lua`, `players.lua`), handed to te_jobs and te_world (`scripts.lua`), te_apps (`apps.lua`) or te_staff (`staff.lua`) |
| `server/items/` | items of the database for ox_inventory, qb-core and ESX |
| `server/status/` | running resources with their `te_bridge_min`, the state of the integrations (health answer, console command), the update notice |
| `sql/`, `stubs/`, `generated/` | own tables, the stub for `ox_inventory/data/items.lua`, the generated item file |

`fxmanifest.lua` lists the server scripts one by one, a file before the files that use it; the areas and
`custom/` are loaded by pattern, after the registry. `client/` holds the own character (`player.lua`) and the
one loop behind `TE.cache` (`cache.lua`).

## Performance rules for scripts

Every `te_` resource aims at less than 0.05 ms per frame while the player stands around. The resource
monitor charges an export to the resource that runs it (often te_bridge) and, as "inclusive", to the caller,
so a facade that others call often costs like a loop of its own.

- **Listen, don't poll.** State that has an event or a state bag goes into a cache when it changes; getters
  read the cache. Framework state (job, money, needs) comes from the framework's events, own player state
  from state bags (`Player(src).state` on the server, `LocalPlayer.state` on the client; mind that a
  replicated player state bag reaches every client), server-wide flags from `GlobalState`.
- **Polling only as a net** against a missed event: seconds to minutes, never per frame, with a comment that
  names the event it backs up; also after reconnecting, a character change or a resource restart.
- **`Wait(0)` only while something has to happen every frame** (drawing a marker or a help text, reading a
  key, a `…ThisFrame` native). Otherwise wait by distance: about half the time the player needs to reach the
  next threshold, capped (te_bridge `Target_nextWait`). Many points: look them up by grid cell
  (te_bridge `Target_gridAdd`/`Target_gridEach`, or `lib.points` of ox_lib).
- **No export of another resource inside a `Wait(0)` loop** (checked by `src/test/js/lua-hot-loops.test.js`)
  and no framework core object per call: `GetCoreObject()`/`getSharedObject()` copy the whole object across
  the resource border.
- **Bundle fast changes** (money, status) to about 250 ms and send the NUI only what changed; values without
  an event get a cache with an expiry time.
- **Server:** no database query on a timer when an event can tell; bundle writes.
- `TE.cache` (`imports/lib.lua`) already follows this: one loop in te_bridge for all resources, changes as the
  local event `te_bridge:cache`. So do `TE.getJob()`, `TE.getCharacterId()` and `TE.isLoaded()`; a te_ resource
  never calls the exports `getPlayerJob`, `getPlayerCharacterId` or `isPlayerLoaded` itself (checked by the same
  test).

## Checks

`luacheck` runs in CI over the Lua resources (`.luacheckrc` in the repository root), and the Lua tests in
`src/test/lua/` with the Lua 5.3 of the same image. Locally:

```bash
docker run --rm -v "$PWD":/code -w /code pipelinecomponents/luacheck luacheck .
docker run --rm -v "$PWD":/code -w /code --entrypoint lua5.3 pipelinecomponents/luacheck src/test/lua/integrations_test.lua
```

`src/test/js/fxmanifest-files.test.js` checks that every script, file and glob in the `fxmanifest.lua` of each `te_*`
resource matches a file in the repository (FXServer only warns about an empty glob at start). Files that are built or
shipped separately are listed in `EXTERNAL` at the top of the test. Locally: `node --test src/test/js/fxmanifest-files.test.js`.
`src/test/js/framework-object.test.js` fails on a `GetCoreObject`/`getSharedObject` outside
`te_bridge/shared/framework_object.lua` and on an export call directly inside a `Wait(0)` loop
([Listen, do not poll](#listen-do-not-poll)).
