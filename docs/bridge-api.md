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

## Exports

All functions return `nil`/`false` when no framework runs or the player has no character loaded. Call
them like any export: `exports.te_bridge:getCharacterId(source)`.

### Players

| Export | Returns |
|---|---|
| `getFramework()` | `"esx"`, `"qbcore"`, `"qbox"` or `nil` |
| `getCharacter(src)` | `{ id, slot, firstName, lastName, name }` |
| `getCharacterId(src)` / `getCharacterName(src)` | id / full name |
| `getPlaytime(src)` | play time of the character in minutes, `nil` when the framework keeps none (ESX `getPlayTime()`; QBCore/Qbox only the metadata `playtime` of a script that writes it) |
| `getSourceByCharacterId(id)` | server id of the loaded character |
| `getCharacterSources()` | server ids of all players with a loaded character |
| `getJob(src)` | `{ name, label, grade, gradeLabel, gradeName, boss, onDuty }` (`onDuty` from the framework job, `true` where it has no duty flag) |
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
| `addMoney(src, account, amount, reason?)`, `removeMoney`, `setMoney` | `ok, err`; account `cash`, `bank`, `black` (ESX names accepted); `reason` goes with the booking to the area `banking` |

Events (server side): `te_bridge:characterLoaded(src, character)`, `te_bridge:characterUnloaded(src)` and
`te_bridge:jobChanged(src, job)` (`job` as from `getJob`), the same on every framework.

On the client the bridge keeps the own character: `isPlayerLoaded()`, `getPlayerJob()` (the same table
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
| `TE.command(name, def, handler)` | both | a command under its English `name` (always) and the name of the language (`command.<name>` in `locales/<lang>.json`, or `def.key` / `def.localized`); `def.restricted` (server: console and ACE `command.<English name>` for every spelling), `def.help` + `def.params` (chat suggestions), `def.aliases`, `def.keymap = { description, key, mapper }` (client, bound to the English name), `def.lang` (language of per-language operator names, default the one of `TE.setLocale`, else `Config.Locale`/`Config.locale`), `def.legacy` (value of an older config key that named the command); `handler(source, args, raw, rest)` with `rest` = the text after the command word. The operator's names (`Config.Commands`) come first, see below |
| `TE.commandName(name)` | both | the name a player types (operator's name, else the name of the language, else the English one); works for commands of the other side too |
| `TE.setCommands(tbl)` | both | the operator's command names, for a resource whose settings are not the global `Config` (te_staff); call it before the first `TE.command`. Default: `Config.Commands`, else `Config.commands` |
| `TE.keybind(name, def)` | client | a command only for a key (`def.description`, `key`, `press`, `release` → `+name`/`-name`), fixed name, never translated |
| `TE.getPlayer(src)` | server | the character with `identifier`, `source`, `job` (`name`, `label`, `grade`, `grade_name`, `grade_label`, `boss`) and `getName`, `getJob`, `getMoney`, `getAccount`, `addMoney`, `removeMoney`, `addAccountMoney`, `removeAccountMoney`, `getInventoryItem`, `addInventoryItem`, `removeInventoryItem`, `canCarryItem`, `setJob` — all through the exports above |
| `TE.getPlayerByIdentifier(id)`, `TE.getPlayers()`, `TE.notify(src, text, kind)` | server | |
| `TE.cache`, `TE.onCache(key, fn(new, old))` | client | `ped`, `playerId`, `serverId`, `vehicle` (`false` on foot), `seat`, `coords`. `ped`, `vehicle` and `seat` are read every 100 ms in one loop of te_bridge for all resources and arrive as the local event `te_bridge:cache(key, value)` (only on a change); `coords` is read when you ask for it. While te_bridge is not running, the helper reads them itself |
| `TE.requestModel(model)`, `TE.requestAnimDict(dict)`, `TE.notify(text, kind)` | client | |
| `TE.waitForBridge(timeoutMs)` | client | waits until te_bridge runs on this client (at most `timeoutMs`, default 15 s), `true` when it does. Call it in a start thread before the first export of te_bridge: after `restart te_bridge` a client may start your resource first. Start paths only, never in a loop |
| `TE.getJob()`, `TE.getCharacterId()`, `TE.isLoaded()` | client | the own character from a cache in your resource: filled once from te_bridge's exports, then kept by the events `te_bridge:playerLoaded`/`playerUnloaded`/`jobChanged` (your own handlers of these events already read the new value), checked again every 60 s and after te_bridge restarts. `TE.getJob()` returns a copy, so changing it changes nothing. Cheap enough for loops |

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

`server_script '@te_bridge/imports/vehicledb.lua'` (after `@oxmysql/lib/MySQL.lua`) is for a resource that
queries the owned vehicles table itself. Write the queries with tokens and pass them through
`VehicleDb.sql(template)`: `{vehicles}` (ESX `owned_vehicles`, QBCore/Qbox `player_vehicles`), `{props}`
(`vehicle` / `mods`) and `{stored}` (`stored` / `state`; 0 out, 1 parked, 2 impounded). Select them with an
alias (`{props} AS vehicle`), then a row looks the same everywhere. On QBCore/Qbox `VehicleDb.ensureOwnerColumn(cb)`
adds a column `owner` next to `citizenid` (which has a foreign key to `players` on Qbox, so a job vehicle
`job:police` cannot be stored there) and `VehicleDb.adopt(cb)` copies `citizenid` into it for vehicles of
other scripts; `VehicleDb.insertValues(owner, model, src)` returns the columns the framework needs on a new
row (`citizenid`, `license`, `vehicle`, `hash`). `VehicleDb.ready(cb)` waits until te_bridge named the table.

`server_script '@te_bridge/imports/schema.lua'` (after `@oxmysql/lib/MySQL.lua`) sets up the tables of a resource
without hanging or failing silently. Call it from a thread: `local schema = TESchema.new({ error = …, warn = …,
info = … })` (printf-style log functions, default: the console). `schema:runStatements(list)` runs
`CREATE TABLE IF NOT EXISTS` statements one by one; `schema:ensureTable({ name, create, columns, required })` creates a
table or adds its missing columns and checks the columns your code needs; `schema:ensureColumns(table, columns,
{ foreign = true })` adds columns to a table of the framework or another script; `schema:ensureIndex(table, { name,
columns })`. Every query runs in `pcall`, a failure is logged with its table and the next step still runs, so one
start names every problem; `schema.ok` is `false` afterwards and `schema.failures` lists them. A column that exists
with another type (say `mileage` as `DECIMAL` from another garage script) is kept and reported as a warning, never
retyped. A missing index is only a warning. When the setup fails, do not set your ready flag and do not start loops
on the tables: a resource cannot stop itself (`StopResource` on its own name does nothing), it has to stay idle.

`exports.te_bridge:loadConfig(resource, folder[, whole])` reads the settings of your resource in the layout of
te_bridge: `<folder>config.default.lua` with the operator's `<folder>config.lua` merged in (both plain data).
Tables are merged key by key and a key the defaults do not know is reported and dropped; a list, an empty table
of the defaults and every map named in `whole` (dotted names, `*` for any one key, e.g.
`{ "Workshops", "Services.*" }`) are replaced as a whole — use `whole` for maps the operator fills with keys of
his own.

### Vehicles

| Export | |
|---|---|
| `isPlateTaken(plate, cb)` | `cb(true|false)`; `cb(nil, "failed")` or `cb(nil, "busy")` must not be read as free |
| `getOwnedVehicles(characterId, cb)` | `cb({ { plate, model, type, status = "stored"|"out"|"impound", garage, impoundReason, position } })` |
| `addOwnedVehicle(src, data, cb)` | `data = { plate, props, model, type, garage, nickname }`, stored in the garage; `cb(ok)` |
| `storeVehicle(plate, cb)` | marks it parked in and removes it from the world; `cb(ok)` |
| `deleteOwnedVehicle(characterId, plate, cb)` | deletes the row and removes the vehicle from the world; `cb(ok)` |
| `removeWorldVehicle(plate)` | removes spawned vehicles with this plate (needs OneSync) |
| `getGarageNames(cb)` | garage names already used in the vehicle table, for a choice without a garage script: `cb({ column, names })`; `column` is `nil` when the table has no garage column |
| `getVehicleSchema()` | names of the owned vehicles table for a script that queries it itself: `{ framework, table, owner, plate, props, stored, storedValue = 1, outValue = 0, impoundValue = 2, model?, hash?, garage?, type? }` (ESX `owned_vehicles`/`owner`/`vehicle`/`stored`, QBCore and Qbox `player_vehicles`/`citizenid`/`mods`/`state` plus `vehicle`/`hash` for the model); `nil` while no framework is detected. Quote the names, pass values as parameters |
| `getVehicleOwnerValues(src)` | owner columns of a new vehicle for the loaded character (ESX `{ owner }`, QBCore/Qbox `{ citizenid, license }`), `nil` without a character |

### Inventory

The integration area `inventory`: qs-inventory first (it also answers the export names of ox_inventory and
qb-inventory), then ox_inventory, then qb-inventory, then the item functions of the framework.

| Export | |
|---|---|
| `getInventorySystem()` | `"qs-inventory"`, `"ox_inventory"`, `"qb-inventory"`, the framework name or `nil` |
| `addItem(src, item, amount, metadata)` | `ok, err` |
| `removeItem(src, item, amount, metadata, slot)` | boolean |
| `getItemCount(src, item)` | number |
| `canCarryItem(src, item, amount, metadata)` | boolean |
| `getItemLabel(item)` | label or `nil` (ox_inventory, qs-inventory) |
| `clearInventory(src)` | boolean |
| `getItems()` | `{ [name] = { label, weight, stack, image } }`, the item catalog, or `nil`; `image` is an address the NUI can load (`nui://ox_inventory/web/images/…`, `nui://qb-inventory/html/images/…`, `nui://qs-inventory/web/dist/images/…`) or `nil` |
| `getInventory(src)` | `{ { slot, name, label, count, weight, metadata } }` the player carries, or `nil` (ESX without ox_inventory: no `slot`) |
| `getInventoryFeatures()` | `{ stashes, hooks }`: what the inventory in use can do beyond items |
| `registerStash({ name, label, slots, maxWeight, personal, groups })` | boolean; `personal` = one compartment per character, `groups = { [job] = minimum grade }` locks it to jobs (`nil` = everybody). `false` without stashes |
| `clearStash(name)` | boolean; empties every compartment of the stash |
| `openStash(name)` (client) | boolean; opens a registered stash for the local player. ox_inventory checks the job itself; for qb-inventory and qs-inventory the bridge checks it on the server |
| `registerInventoryHook(event, fn)` | hook id or `nil` without hooks (ox_inventory: `createItem`, `swapItems`, `openInventory` …); removed when your resource stops |
| `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)` | slots of a player or stash, write metadata of a slot, the inventory's own item definition; with hooks only |
| `addVehicleItem(vehicle, item, amount, metadata)` | boolean; puts the item into the trunk of the vehicle (server entity). ox_inventory only |
| `getVehicleItemCount(vehicle, item)`, `removeVehicleItem(vehicle, item, amount)` | count in the trunk (`0` without trunks) and take out of it (boolean). ox_inventory only |
| `unloadInventory(id)` | drops a loaded inventory (trunk, glovebox, stash; id as the inventory names it) from memory, so the next opening loads the saved state; `false` without the function. ox_inventory only |
| `dropItems(coords, items, label)` | boolean; leaves `{ { item, amount } }` on the ground. ox_inventory only |
| `setInventoryBusy(busy)` (client) | boolean; keeps the local player out of the inventory and the weapon wheel (ox_inventory, qb-inventory) |
| `closeInventory()` (client) | boolean; closes the open inventory of the local player. ox_inventory only |
| `addStashItem(name, item, amount, metadata)`, `removeStashItem(name, item, amount, metadata, slot)` | boolean; items into or out of a stash. ox_inventory only |
| `setStashSlots(name, slots)` | boolean; changes the slots of a stash that is loaded already. ox_inventory only |
| `createTemporaryStash({ label, slots, maxWeight, items = { { item, amount } } })` | name of a stash that lives in memory only (a loot stash); `unloadInventory(name)` removes it. ox_inventory only |
| `openStashForPlayer(src, name)` | boolean; opens a stash for a player from the server, without a job check (the caller checks). ox_inventory only |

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
| `inventory` | server, the inventory exports above | — (provider only) | `ox_inventory` (items, stashes, hooks), `qb-inventory` (items, stashes), `qs-inventory` (items, stashes; its hooks `buyItem`/`swapItems` cannot cancel, so no hooks) | `framework` (item functions of ESX/QBCore; no stashes, no hooks) |
| `garage` | server, `removeWorldVehicle(plate)` and parking from the panel; `listGarages()` returns the garages a player's own vehicle may be parked in, `{ { name, label, type } }` (`type` = `car`, `boat` or `air`), empty without a script that lists them | `plate` (upper case, trimmed), returns `true` when a vehicle was removed | `te_garage` (also clears its own tracking; lists its public garages) | `world` (all vehicles with the plate, needs OneSync; no list) |
| `revive` | server, `revivePlayer(playerId, { reason, bySrc })`; `getDownState(playerId)` returns `nil` while the player stands, else `downed`, `unconscious`, `cardiac_arrest` or `dead`; `medicalHoldsVoice(playerId)` is `true` while the medical script keeps the player muted | `playerId, options` | `esx_ambulancejob`, `qb-ambulancejob` | `native` (resurrects on the spot; down state from the ped's health, `dead` at 0) |
| `log` | server, `log(event, level, actor, data, options)`; `options.resource` is set to the calling resource unless you set it. `warn` and `error` are always printed to the server console as well (`[<resource>] error: <data.message>`, without a message the event and its keys), with or without a log script; `debug` and `info` only go to the log script. `options.category` picks the Discord webhook (the general webhook takes entries that are no team action only from the setting `discordLog.minLevel` on, default `warn`); `options.team = { category, target, actor, targetInfo }` marks a team action, which is also stored in the panel ([Discord log and team actions](bridge.md#discord-log-and-team-actions)) | the same | `discord` (built in, only when set; webhooks also alongside another script unless `discordLog.alongside = false`) | none (`warn`/`error` still reach the console) |
| `ban` | server, `banPlayer(playerId, reason, data)` → `true` when banned or kicked, `false` when the player is not online; for scripts that catch a cheat | the same | `WaveShield` | `kick` (`DropPlayer` with the reason) |
| `logout` | server, `logoutPlayer(playerId)`, back to the character selection; `false` without a script | `playerId` | `ZSX_Multicharacter` | none |
| `immigration` | server, see [Immigration](#immigration); a provider only for what the bridge has to ask | `officerId, targetId, note` (admit), returns `true` or `false, code` | — | `events` (the three exports, nothing to admit with) |
| `society` | server, business accounts of jobs: `addSocietyMoney(job, amount)`, `removeSocietyMoney(job, amount)` (`false` when the account lacks the money), `getSocietyMoney(job)` (`nil` = unknown) | `job, amount` (adding) | `Renewed-Banking`, `qb-management`, `esx_addonaccount` (`society_<job>`) | none (nothing is booked, `false`) |
| `multijob` | server, `getMultijobs(identifier)`, `addMultijob(identifier, job, grade)`, `removeMultijob(identifier, job)`, `setMultijobGrade(identifier, job, grade)` return the script's answer (`false` = refused) or `nil` and a reason when no script runs or it failed; `getMultijobLimit()` is `nil` when unknown. te_staff hands the panel's job changes to it | — (provider only) | `qbx_core` (Qbox: `AddPlayerToJob`/`RemovePlayerFromJob`, a job already held is refused, limit = convar `qbx:max_jobs_per_player`) | none |
| `screenshot` | client, `uploadScreenshot(url, field, options, cb)` takes a picture of the game and uploads it (`options`: `encoding` jpg/png/webp, `quality` 0–1, `headers`); `cb(body)` gets the answer of the upload address, `false` = no screenshot script. For a camera app (te_phone) | — (provider only: `upload(url, field, options, cb)`) | `screenshot-basic` | none (no picture) |
| `vehicleprops` | client, `getVehicleProperties(vehicle)` → table in the common layout of ESX and QBCore (`plate`, `color1`, `modEngine`, `extras`, `neonEnabled`, `bodyHealth` …), `setVehicleProperties(vehicle, props)` | — (provider only: `get(vehicle)`, `set(vehicle, props)`) | `esx`, `qbcore` (also Qbox with its qb-core exports) | `native` (the same fields with natives) |
| `banking` | server, the bank account of a character and the money flow. Account: `getBankingFeatures()` → `{ provider, accounts, accountNumber, transfer, transactions, pin, invoices = { provider, create, list, pay } }` (what the chosen scripts can do; apps show only these parts), `getBankAccounts(src)` → `{ { id, number, type = personal, label, balance } }` (the framework's bank money), `getBankAccountNumber(src)`, `findBankAccount(number)` → server id of the online owner, `bankTransfer(src, target, amount, reason)` → `true` or `false, why` (`target` = server id or account number; the receiver must be online; `why` = `amount`, `self`, `offline`, `funds`, `failed`, `no_character`, `no_framework`), `getBankTransactions(src, limit)` → `{ { id, direction = in\|out, amount, reason, counterpart, time } }` (epoch seconds, `nil` = the script keeps no history), `checkBankPin(src, pin)` → `ok`, `wrong`, `default`, `locked` or `nil` (no PIN), `setBankPin(src, pin)`. Money flow: the local server event `te_bridge:transaction(entry)`, `entry = { source, character, job, account = cash\|bank\|black, direction = in\|out, amount, reason, resource, staff, at }` (te_economy writes its money flow from it); a banking script reports with `reportTransaction({ source, account, direction, amount, reason, resource, staff })`. Exactly one source counts: the framework's money events for the banking scripts and for `qb-core`/`esx`, only `reportTransaction` for `events` | — (provider only, see below) | `Renewed-Banking` (account number = citizen id, history, writes transfers into its history), `qb-banking` (account number = citizen id, writes transfers into its statements; no export reads them), `esx_banking` (writes transfers into its history), `okokBanking` (history only), `qb-core` (QBCore/Qbox, `QBCore:Server:OnMoneyChange`), `esx` (ESX Legacy, `esx:addAccountMoney`/`esx:removeAccountMoney`) — none of them offers a PIN as an export. `auto` finds only `qb-core` (when the resource `qb-core` runs; Qbox provides that name); `esx`, `qb-core` on `qbx_core` alone and the banking scripts count every money change of the framework and are used only when the setting names them | `bridge` (framework bank money; only money changes through te_bridge's own `addMoney`/`removeMoney`/`setMoney` count) |
| `billing` | server, invoices: `createInvoice({ target, sender, society, label, amount })` → invoice id or `false` (`target`/`sender` = server ids, `sender` empty = the server, `society` = job whose business account gets the money), `getInvoices(src)` → `{ { id, label, amount, sender, society, status, created } }` or `nil`, `payInvoice(src, id)`; `getBankingFeatures().invoices` tells which of them work | the cleaned table (sending) | `esx_billing` (sending only: listing and paying are callbacks of the player's own client there; a bill without sender and society is refused because nobody could pay it) | none (nothing sent) |
| `whitelist` | server, `whitelistChanged(discordId, whitelisted, reason, updatedBy)`: the panel changed its security whitelist, for scripts that keep their own copy | the same (`whitelisted` as boolean) | — | none (nothing is told) |
| `persistence` | server and client, `deleteVehicle(vehicle)` (tells the script, then deletes), `releaseVehicle(vehicle)` (only tells it) | `vehicle` | `AdvancedParking` | none |
| `notify` | client, see [Messages to the player](#messages-to-the-player) | the message table | `te_hud`, `ox_lib`, `esx`, `qbcore` | none |
| `announce` | client, `announce(data)`; server `announce(target, data)`, `-1` = everybody. A large announcement of a HUD script | `{ title, text, duration }` (milliseconds, default 20000) | `te_hud` | `notify` (shown as a message) |
| `voice` | server `setVoiceMuted(src, muted)`, `isVoiceMuted(src)` (`nil` = unknown); client `setVoiceListenTarget(serverId)` (hear from that player's position, `false` = own again), `getVoiceListenTarget()`. Used by te_staff while spectating. Radio: server `setRadioFrequency(src, channel, frequency)` puts a player on a secured frequency in a radio channel (`false` takes it away), client `setActiveRadioChannel(channel)` makes it the one to talk in (`false` = the one before); for team radios (te_arena). Radio device, for a radio script (te_radio) and a voice display (te_hud), frequencies as strings, `"0"` = none: server `setRadioRangeSecured(secured, from, to)`, `setRadioRangePermitted(src, permitted, from, to)`, `getRadioPermittedRanges(src)`; client `setRadioEnabled(on)`, `setRadioChannelFrequency(channel, frequency)`, `selectRadioChannel(channel)`, `setRadioChannelMuted`/`isRadioChannelMuted(channel)`, `setRadioChannelVolume`/`getRadioChannelVolume(channel)` (0–1), `setRadioTalking(talking, channel)`, `getVoiceState()`. The provider's events arrive as local events `te_bridge:voice:ready`, `:plugin`, `:range`, `:talking`, `:micMuted`, `:megaphone`, `:radioEnabled`, `:radioChannel`, `:radioFrequency`, `:radioTalking`, `:radioReceiving`, `:radioVolume`, `:radioMuted` (client) and `te_bridge:voice:radioFrequency(src, channel, frequency)` (server); arguments in `integrations/areas/voice.lua`. Phone calls, for a phone script (te_phone): server `setPhoneCall(a, b, on, oldEffect)`, `setPhoneSpeaker(src, on)`, `setPhoneMuted(src, muted)`; client `isPlayerTalking(serverId)` (`nil` = unknown) | — (provider only) | `yaca-voice` | none (nothing happens) |
| `fuel` | client, `setFuel(vehicle, level)` | `vehicle, level` (0–100) | `ox_fuel`, `LegacyFuel`, `cdn-fuel`, `ps-fuel`, `lc_fuel`, `okokGasStation`, `Renewed-Fuel` | `native` (`SetVehicleFuelLevel`) |
| `repair` | client, `repairVehicle(vehicle)`, keeps the fuel level | `vehicle` | — | `native` (`SetVehicleFixed` and the health values) |
| `keys` | client, `giveKeys(vehicle)` for the local player; server, `secureVehicle(netId, owner?)` puts a vehicle under the key system (owner = character id or `job:<name>`, none = nobody has a key), `removeKeys(netId, characterId)` takes a key away; both `false` when the key script cannot | `vehicle, plate, model` | `te_garage` (also the server functions), `qb-vehiclekeys`, `wasabi_carlock`, `qs-vehiclekeys`, `MrNewbVehicleKeys`, `Renewed-Vehiclekeys`, `cd_garage` | none |
| `clothing` | client, `openClothing()` opens the full menu of the script (with `esx_skin` and `qb-clothing` the whole character editor); `openOutfitMenu()` only clothes, for cloakrooms (`esx_skin`: restricted saveable menu with the clothing parts, `qb-clothing`: saved outfits, `crm-appearance`: its store menu; an `export:`/`event:` provider opens its normal menu); both `false` without a script | none | `crm-appearance`, `qb-clothing`, `esx_skin` | none |
| `needs` | client, `fillNeeds()` fills hunger and thirst; `getNeed(name)` (0–100, `nil` = unknown, answered from a cache) and `setNeed(name, percent)` for `hunger` and `thirst`; local client event `te_bridge:needsChanged(changes)`, one table per report of the framework with every need that changed by at least 0.5 points (always for 0 and 100), e.g. `{ hunger = 87.5 }` — listen to it instead of calling `getNeed` in a loop (te_staff keeps both while on duty, te_hud shows them). A handler that answers with `setNeed` needs a margin and a rate limit: the framework reports the set back as a change | none (`export:`/`event:` only stand in for filling) | `esx_status`, `qb-smallresources` | none |
| `invincible` | client, `setInvincible(enabled)`, for medical scripts with their own injuries | `enabled` | — | none |
| `target` | client, `addTargetPoint(key, coords, options)`, `removeTargetPoint(key)`, `removeTargetPoints(prefix)`. `options = { { name, icon, label, distance, canInteract, onSelect } }`. The bridge puts an invisible object at the point and hands it to the target script; keys belong to your resource and its points go when it stops. Also `addTargetEntity(entity, options)`/`removeTargetEntity(entity)` for an entity of your own, `addTargetModels(key, models, options)`/`removeTargetModels(key)` for every ped, object or vehicle of these models and `addTargetVehicles(key, options)`/`removeTargetVehicles(key)` for every vehicle (option `bones`, e.g. `{ "boot" }`, for ox_target); there `canInteract(entity)` and `onSelect(entity)` get the entity | — (provider only: `addEntity(entity, options)`, `removeEntity(entity)`) | `ox_target`, `qb-target` | `prompt` (help text with E within `distance`) |
| `menu` | client, `showMenu({ id, title, options = { { title, description, icon, disabled, onSelect } } })`, `false` without a script | the cleaned-up menu | `te_hud`, `ox_lib`, `qb-menu` | none |
| `hud` | client, small permanent displays: `registerHudModule(id, { label, kind = "chip" \| "text", icon, text, color })`, `setHudModule(id, values)` (`false` = the HUD does not know the id, register again), `removeHudModule(id)`. Displays belong to your resource and go when it stops. `setHudHidden(hidden)` hides the whole HUD, `isHudHidden()` | — (provider only) | `te_hud` | `text` (text lines at the bottom of the screen; hiding switches off these lines and the minimap; the minimap is only shown again if te_bridge hid it, so a HUD script that hides it itself keeps control) |
| `progress` | client, `progress({ duration, label, canCancel, disable = { move, car, combat }, anim = { dict, clip, flag } \| { scenario } })` waits and returns `true` when the bar ran through; `cancelProgress()` ends a running bar from outside | the cleaned-up table, returns `true`/`false` | `te_hud`, `ox_lib`, `progressbar` | `native` (label with the seconds left, X cancels) |
| `minigame` | client, `playMinigame(round, { title, anchor, leash })` waits and returns `{ won, score, why }`; `stopMinigame(why)`. The caller deals the round on its server and checks the result there; without a script `why = "silent"` | — (provider only) | `te_hud` | none |
| `dispatch` | server, `dispatch({ title, text, coords, code, kind, priority, location, jobs, agency, fields })`; `registerWeapon({ serial, weapon, label, identifier, ownerName, issuer, note })` enters a weapon in the register of a police MDT (`false` without one; no built-in script has one) | the cleaned-up table | `cd_dispatch` (client event `cd_dispatch:AddNotification` to the jobs of the call) | `notify` (message and a blip for a minute to every player whose job is in `jobs`) |
| `licenses` | server, `hasLicense(owner, type)` (`nil` = unknown), `getLicenses(owner)` → `{ { type, issuedAt, expiresAt, issuedByName, soon } }`, `getLicenseHolders(type)` → `{ { identifier, name, expiresAt, soon } }`; `owner` = server id or character id | `owner, type` (has) | `qbcore` (metadata `licences` of QBCore/Qbox), `esx_license`; both online players only, no holders list | none |
| `duty` | server, `isOnDuty(src)`, `getOnDutySources(jobs)` | `job`, returns the character ids on duty in it (`nil` = ask the framework) | — | `framework` (the duty flag of the job) |
| `weather` | server, `getWeather(x, y)` (or a vector) → `{ weather, temperature, name, forecast, places, wind, heat, minute }` where the player is; `weather` is a GTA weather type in capitals, the rest is `nil` or empty when the script does not know it; `nil` without a weather script. The weather app of te_phone uses it | `x, y`, returns that table (only `weather` needed) | `te_weather`, `qb-weathersync` (`getWeatherState`; cd_easytime, vSync and Renewed-Weathersync document no read export: `export:`) | none |
| `anticheat` | server, `anticheatGrace(src, seconds)`: the anti-cheat looks away while your script gives or takes weapons itself | `src, seconds` | `WaveShield` | none |
| `textui` | client, `showTextUI(text)`, `hideTextUI()`: a hint that stays until hidden | — (provider only: `show(text)`, `hide()`) | `te_hud`, `ox_lib` | `native` (GTA help text) |
| `input` | client, `inputDialog(title, { { label, type = "input" \| "number" \| "textarea", default, min, max, required } })` returns the values in field order or `nil`; `confirmDialog({ title, text })` returns `true` when confirmed | — (provider only: `input(title, fields)`, `confirm(data)`) | `te_hud`, `ox_lib` | `native` (on-screen keyboard, E / Backspace) |
| `skillcheck` | client, `skillCheck({ "easy" \| "medium" \| "hard", … })`, one entry per round, `true` when every round was hit | — (provider only: `run(rounds)`) | `te_hud`, `ox_lib` | `native` (bar with a zone, E inside it hits) |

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
`onResourceStop`. The list is part of the health answer (`resources: [{ name, version, bridgeMin, compatible }]`, the last two only
for a resource with the manifest entry `te_bridge_min`, [Versions](#versions)) and, after a
change, goes to the panel through the event queue (`POST /api/fivem/server/resources`, bundled 15 seconds
after the last start or stop, also once after the bridge starts). The panel chooses the profiles of its
[game database mapping](game-database.md#which-profiles-apply) by this list.

### Messages to the player

`notify` shows a short message to a player, on the server as `notify(src, data)` and on the client as
`notify(data)`. `data = { title, text, kind, duration }`; `kind` is `success`, `error`, `warning` or
`info`, `duration` in milliseconds. The server sends the message to the client of the player, which
shows it with the provider of the area `notify`. te_staff sends all its messages this way.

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
| `framework` | `getCharacter`, `getSourceByCharacterId`, `getLoadedSources`, `getJob`, `setJob`, `jobExists`, `getJobs`, `accounts`, `getMoney`, `addMoney`, `removeMoney`, `setMoney`, `vehicles`, `vehicleOwnerValues` (see the adapters in `server/framework/`) | `inventory`, `registerItems`, `registeredItems`, `jobMembers`, `saveJob`, `deleteJob` |
| `inventory` | `addItem`, `removeItem`, `getItemCount` | `canCarryItem`, `getItemLabel`, `clearInventory`, `getItems`, `getInventory`, `addVehicleItem(vehicle, item, amount, metadata)`, `getVehicleItemCount(vehicle, item)`, `removeVehicleItem(vehicle, item, amount)`, `dropItems(coords, items, label)`, `setBusy(busy)` (client); stashes `registerStash(stash)`, `openStash(name)` (client), `clearStash(name)`, `openStashFor(src, stash, owner)` (inventories that open on the server); hooks `registerHook(event, fn)`, `removeHook(id)`, `getInventoryItems(inventory)`, `setItemMetadata(inventory, slot, metadata)`, `getItemDefinition(name)`, `unloadInventory(id)`; stash contents `addStashItem`, `removeStashItem`, `setStashSlots`, `createTemporaryStash`, `forceOpenStash(src, name)`, `close()` (client) |
| `notify` | `show(data)` | |
| `fuel` | `set(vehicle, level)` | |
| `repair` | `repair(vehicle)` | |
| `keys` | `give(vehicle, plate, model)` (client) | `secure(netId, owner)`, `removeKeys(netId, characterId)` (server) |
| `persistence` | `release(vehicle)` | |
| `garage` | `removeWorldVehicle(plate)` | `listGarages()` |
| `revive` | `revive(playerId, options)` | `downState(playerId)`, `holdsVoice(playerId)` |
| `announce` | `show(data)` | |
| `voice` | `setMuted(src, muted)`, `isMuted(src)` | `setListenTarget(serverId)`, `getListenTarget()`, `setRadio(src, channel, frequency, previous)`, `setActiveRadio(channel)` (client); radio device: `secureRange(secured, from, to)`, `permitRange(src, permitted, from, to)`, `permittedRanges(src)` (server), `enableRadio(on)`, `setFrequency(channel, frequency)`, `selectChannel(channel)`, `muteChannel(channel, muted)`, `isChannelMuted(channel)`, `setVolume(channel, volume)`, `getVolume(channel)`, `radioTalking(talking, channel)`, `state()` (client); phone calls: `phoneCall(a, b, on, oldEffect)`, `phoneSpeaker(src, on)`, `phoneMute(src, muted)` (server), `isTalking(serverId)` (client) |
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
| `licenses` | `has(owner, type)` | `list(owner)`, `holders(type)` |
| `duty` | `onDuty(job)` | |
| `weather` | `current(x, y)` | |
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
an allowed sender, [te_bridge](bridge.md#panel-in-docker-behind-nat-or-a-proxy)), `NOT_MAIN_SERVER` (`403`,
a valid request of a server that is not the main server), `TOO_MANY_REQUESTS` (`429`). The event queue of
te_bridge keeps a report on `401` and `FORBIDDEN` (setup questions) and drops it on `NOT_MAIN_SERVER`.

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
`grade`, `active`, `limit`) and `/v1/jobs/online` (`{ characters = [ { id, job, grade } ] }`: online characters with their
live job, for the member counts of the panel) are answered by the bridge; all others are handed to te_staff and answer `503` while it does not run. A business rejection (job slots full, inventory full)
comes as `409`, so the panel can tell it from an unreachable server.

## Layout of the resource

| Folder | Content |
|---|---|
| `config/` | `config.default.lua` and the operator's `config.lua` ([Settings](bridge.md#settings)) |
| `shared/` | the settings loader (export `loadConfig`) and the warning about replicated secrets |
| `integrations/` | `registry.lua` (the one registry) and one file per area in `areas/` |
| `custom/` | the operator's own providers |
| `server/core/` | convars, logging, HTTP with the signature, SHA-256/HMAC, database, own tables, mailbox, event queue |
| `server/framework/` | detection and the adapters for ESX, QBCore and Qbox, character key format |
| `server/api/` | the framework-neutral exports: players, vehicles, inventory |
| `server/panel/` | calls and reports to the panel, one file per area, each with its exports |
| `server/routes/` | the routes the panel calls: answered by the bridge (`bridge.lua`) or handed to te_staff (`staff.lua`) |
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
