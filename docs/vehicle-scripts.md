# Vehicle scripts

Five game resources from the [te-scripts](scripts.md) repository. te_mechanic needs te_garage, the others run on their own. They need no panel module (te_garage can be managed from the
panel, see [In the panel](#panel)) and talk to the framework only
through [te_bridge](bridge.md), so they run on ESX, QBCore and Qbox:

| Resource | What it does | Tables |
|---|---|---|
| **te_carwax** | car wax and paint sealant: a workshop job uses an item on a vehicle, walks round it point by point, and the vehicle stays clean (wax) or gathers less dirt (sealant) for a while | `te_vehicle_protection` |
| **te_transport** | cash transport for a security company: plan a route (`/transport`), pick up cases at stations, hand them over at a bank; the business account gets a share; other players can rob the van | none (in memory) |
| **te_carsteal** | car theft to order at a broker: order book, hints in stages, tracker with police alert, inspection and payout at a yard, reputation | `te_carsteal_reputation` |
| **te_garage** | garages: public, job and impound garages, keys with lock picking and hot-wiring, job fleets, garage halls (interiors with several floors), a React NUI | own columns on the framework's vehicle table (`owned_vehicles` or `player_vehicles`, plus `owner` on QBCore/Qbox), `impound_records`, `te_garage_favourites`, `te_garage_hall_*` |
| **te_mechanic** | workshops: lifts, dyno and paint booth, orders from a catalog of services, spare parts from the workshop stash, wear and damage, tuning, towing, police inspection, billing to the business account, a React NUI | own columns on the framework's vehicle table (`mileage`, `wear`, `service_log`, `inspection_until`, `inspection_fake`, `vin`), `te_mechanic_*`, `te_mechanic_tuning`, `te_vehicle_protection` |

Each folder has a `README.md` with the full description, items and settings:
[te_carwax](https://github.com/TopicElite/te-scripts/blob/main/te_carwax/README.md),
[te_transport](https://github.com/TopicElite/te-scripts/blob/main/te_transport/README.md),
[te_carsteal](https://github.com/TopicElite/te-scripts/blob/main/te_carsteal/README.md),
[te_garage](https://github.com/TopicElite/te-scripts/blob/main/te_garage/README.md),
[te_mechanic](https://github.com/TopicElite/te-scripts/blob/main/te_mechanic/README.md).

## Install

Unpack `te_carwax-<version>.zip`, `te_transport-<version>.zip`, `te_carsteal-<version>.zip`, `te_garage-<version>.zip` and `te_mechanic-<version>.zip`
from their [releases in te-scripts](scripts.md#install) next to `te_bridge`, the same way as
[te_bridge](bridge.md#get-te_bridge), and start the ones you want after it:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_transport
ensure te_garage
ensure te_carsteal
ensure te_mechanic
# ensure te_carwax  # only on servers without te_mechanic
```

**te_carwax is not needed with te_mechanic.** te_mechanic brings wax and sealant itself and does not start while
te_carwax runs; it then says so in the server console ("te_carwax is not needed with te_mechanic, remove it
from server.cfg"). Start te_carwax only on a server without te_mechanic.

**te_carwax had another name before.** The server does not recognise the old `ensure` line: change it to
`ensure te_carwax` and delete the old folder. Saved wax and sealant stay in `te_vehicle_protection`, the items stay
the same; garage scripts that fire the take-out events need the new event names. Step by step:
["Switching from the old name"](https://github.com/TopicElite/te-scripts/blob/main/te_carwax/README.md#switching-from-the-old-name).

Each needs te_bridge 1.2.0 or newer. Tables are created at the first start. Settings: copy the lines you change from `config.default.lua`
(te_carsteal, te_garage, te_mechanic: `config/config.default.lua`) into a `config.lua` next to it; te_bridge reads
and merges it (tables key by key, a list replaces the default list as a whole). Never change `config.default.lua`
itself, every update replaces it; your `config.lua` is not part of the release. Both are plain data: points are
`{ x = , y = , z = , w = heading }`, not `vector4`, and your file returns a table like the default one (te_carwax,
te_transport and te_carsteal write `Config.…` lines: keep `local Config = {}` above and `return Config` below them). A few maps you fill with your own keys are replaced as a whole
by your file: te_mechanic `Workshops` and `Pricing.vehicleValues`, te_garage `BlipCategoryLabels`,
`GaragePeds.overrides` and `Halls.assign`. The garages of te_garage are not settings but `config/garages.lua`
(written by the panel, see below, or by hand). That file is not part of the release, so an update keeps it; te_garage
ships the example garages as `config/garages.default.lua` and uses them only while there is no `config/garages.lua`.
Without the panel copy the example to `config/garages.lua` and edit the copy (same Lua format with `vector3`/`vector4`).
The optional `config/garages.local.lua` (not shipped either, never written by the panel) runs right after the garages,
so it can replace `Config.Garages` or add and drop single garages; example in the README of te_garage. Texts come in English and German (`Locale` = `en` or `de`).

## Installing on an existing server { #existing-server }

te_garage adds its own column `garage_id` to the vehicle table. On a server that ran another garage script, every
vehicle starts without it, and scripts that keep running (a vehicle shop, a coin shop) only fill the framework's own
column (QBCore/Qbox `garage`, ESX `parking`) or nothing. You do not have to migrate anything, every owned vehicle can
be taken out:

- **Stored, no te_garage garage**: if the old column names a te_garage garage id, or an entry in
  `ExistingVehicles.legacyGarages` maps the old name to one (`{ pillboxgarage = 'car_park' }`), that public garage is
  its home. Otherwise it is offered at every public garage of its type (car, boat, aircraft), or only at
  `ExistingVehicles.defaultGarage[<type>]` if you set one. "All locations" shows "Any public garage" and the waypoint
  leads to the nearest one. Once taken out, the vehicle has a normal `garage_id`. The same applies to a `garage_id`
  that names a garage you removed.
- **Out (stored 0)**: at the next start of te_garage it is parked again, with or without `garage_id`. A vehicle still
  standing in the world after `restart te_garage` can be stored as usual; its condition stays as last saved.
- **Impounded by another script** (QBCore/Qbox state 2, no te_garage impound record): released at any impound lot of
  its type, at once, for the amount the old script stored (`depotprice`) or else `ImpoundFee`. Vehicles te_garage
  impounded keep their deadline and lot. ESX knows no impounded state; with `ImportLegacyImpound` the impounds of
  jg-advancedgarages are adopted.
- **Not in public garages**: fleet vehicles (`owner = 'job:<name>'`, only in the job garages of their faction), ESX
  society vehicles (column `job` set; to use them in te_garage, set `owner` to `job:<name>`), and vehicles in house or
  workshop garages that are registered. A house or workshop garage whose resource no longer registers it counts as
  removed, so its vehicles come back to their owner in the public garages.
- **No colours stored** (an old row with only plate and model, a qb-vehicleshop purchase with `{}`): the game would roll
  colours, pearl, rims and plate style anew each time the vehicle appears. te_garage gives it metallic white, the same
  look as a new vehicle from te_bridge, in the preview and at the first take-out, and stores it then, vehicle by vehicle.
  Extras and livery only the game client knows: the first roll is kept for the preview and the take-out and stored at
  the next parking. Stored paint, tuning and damage are never changed.

## What they take from te_bridge

| Area | te_carwax | te_transport | te_carsteal |
|---|---|---|---|
| framework (player, job, money, items, plates) | ✓ | ✓ | ✓ (also police on duty) |
| `target` | ✓ | ✓ | ✓ |
| `progress` | ✓ | ✓ | |
| `textui` | ✓ | | ✓ |
| `menu` | ✓ | | |
| `keys` | | ✓ | ✓ securing the vehicle (lock picking with te_garage) |
| `society` (business account) | | ✓ payout | |
| `dispatch` (police alert) | | ✓ | ✓ |
| `minigame` | | | ✓ removing the tracker |
| `log` | | ✓ | ✓ |

Without a script for an optional area the resource keeps running without that part, for example te_transport pays
nothing without a banking script for `society` and tells the driver so, and te_carsteal's tracker cannot be removed
without a minigame. Areas and their providers: [te_bridge](bridge.md) and the [bridge interface](bridge-api.md).

## Next to scripts of your framework { #foreign-scripts }

A server built from a recipe already has scripts for the same jobs. te_garage and te_mechanic name each of these once in the
server console when it runs (also when it starts later); they never stop it, that is your decision. Installed but not
started is fine.

| Script | Next to | What goes wrong | What to do |
|---|---|---|---|
| `qb-vehiclekeys`, `qbx_vehiclekeys` | te_garage | locks vehicles it gave no key for and switches off their engine: vehicles of te_garage and the van of te_transport stay shut | remove it, te_garage has its own keys |
| `esx_vehiclelock` | te_garage | a second lock key past te_garage | remove it |
| `qb-garages`, `qbx_garages`, `esx_garage` | te_garage | same column for the parking state, another one for the garage: vehicles missing or taken out twice | remove it |
| `qb-mechanicjob`, `qbx_mechanicjob` | te_mechanic | both save tuning into the same column, repairs without orders and wear | remove it, or never use both on the same vehicle |
| `esx_mechanicjob` | te_mechanic | repairs with `fixkit` and its workshop past te_mechanic | as above |

`qb-crafting` next to te_crafting is fine: its benches are items players put down, with recipes of their own.

## In the panel { #panel }

te_garage has two optional script modules in the panel (switch them on under *Settings → Modules*):

- **Garages** (`garages`, right `canManageGarages`): garage locations, parking spots, halls and access, edited as drafts
  and written as `config/garages.lua` of te_garage (generate on the test server, then a deploy request). The path of
  the file is the property `config.garage.garages-relative-path`, default `[scripts]/te_garage/config/garages.lua`;
  set it to where te_garage really lies — a wrong path writes a file nobody loads, without an error. After generating,
  *Restart script* restarts te_garage on the test server; garages are only read when it starts. An update of te_garage
  keeps the generated `garages.lua` (an existing file keeps working). `config/garages.local.lua` is
  not touched by the panel and would change its garages after them, so leave it away when you use this module.
- **Fleet** (`fleet`, right `canManageFleet`): job vehicles (`owner = 'job:<name>'`), also as a tab on the job page.
  It writes the vehicle table of the main server **directly and at once** (no draft, no restart), with the names of
  the [game database mapping](game-database.md) (ESX `owned_vehicles`, QBCore/Qbox `player_vehicles`). It needs the
  columns te_garage adds when it starts (`owner`, `min_grade`, …); without them the page says so and adds nothing.
  The limits under *Settings → Operations* (`fleet.max-per-add`, `fleet.plate-prefix-max-length`,
  `fleet.plate-digits`) mirror `Config.FleetMaxPerAdd`, `Config.FleetPlatePrefixMaxLen` and `Config.FleetPlateDigits`
  of te_garage: change both together.

The game database mapping has a script profile `te_garage` (garage, impound details, plates in favourites and hall
slots); it is active when te_bridge reports te_garage running.

## Notes

- **Payout in te_transport**: the bank only takes a delivery while the van stands within `DeliveryVehicleRadius`. A tour
  whose stations were all empty pays the start value (`Levels[0]`); a tour without visiting the stations can be ended at the
  bank, but pays nothing.
- **te_transport** ships no map image. Without one, the route planner draws the places on a neutral grid and shows
  every station and bank as a blip on the pause menu map while it is open. Your own image goes into
  `html/assets/` and as its own line into `files` of `fxmanifest.lua`, set with `Config.Map` (see its README).
- **te_transport with te_banking**: where te_banking's employee stands at a delivery point (six of the seven default
  banks), te_transport puts its options on that employee instead of a second one; without te_banking it brings its own.
- **te_transport cases**: one case at a time is in somebody's hands. Getting into the van stores it, other vehicles are
  refused; after a death, a disconnect or more than `Config.CaseRange` (150 m) away from the van it is back where it was
  taken from. Every member with the rank can take cases out of the van and hand them over.
- **te_carsteal** pays black money by default (`Config.PayoutAccount`). Frameworks without black money (QBCore, Qbox)
  need `'cash'` or `'bank'`. Admin commands `/carsteal` and `/carstealpoint` need the ACE `command.<English name>`.
- **Commands** have a name per language (`Locale`); the English name always works, and an ACE is always
  `command.<English name>`. German names: te_garage `/impound` = `/beschlagnahmen`, `/givekey` = `/schluesselgeben`,
  `/removekey` = `/schluesselnehmen`; te_transport `/transport` = `/werttransport`; te_carsteal `/carsteal` =
  `/autodiebstahl`, `/carstealpoint` = `/autodiebstahlpunkt`; te_mechanic `/engine` = `/motor`, `/roadsiderepair` =
  `/notreparatur`, `/inspectionsticker` = `/pruefplakette`, `/uifix` = `/fensterfix` (full list in its README).
  Commands that only exist for a key (`+garage_togglelock`, `+tenitro`, `teneon` …) keep one fixed name, so a
  player's key binding survives a change of language. Your own names go into `Config.Commands` of each resource
  (keyed by the English name, `false` turns a command off): [Command names](bridge.md#command-names). The debug
  command `/mechanic_stock` of te_mechanic (only with `Config.Debug`) needs the ACE `command.mechanic_stock`.
- **te_garage** works on the vehicle table of the framework (names from te_bridge). On QBCore/Qbox it adds an `owner`
  column to `player_vehicles` and fills it from `citizenid`; job fleets use `job:<name>` there. Vehicles from before
  te_garage or bought elsewhere: see [Installing on an existing server](#existing-server). Garage halls use the interiors of
  `bob74_ipl` when it runs. Keys for other scripts: te_bridge area `keys` (te_garage is a built-in provider).
  Impound fees and hall prices come from its settings; with te_economy running from its price catalogue. Admins with
  the ACE `te_garage.halls` find the layout tool of the halls under `/teadmin` (te_bridge admin tools, also in te_staff
  when it runs); the fleet tab needs `te_garage.fleet`. Vehicles parked under the German garage keys of older example
  files move to the English keys by themselves at the first start, unless your `Config.Garages` still uses the old
  key (list in its README). Its debug lines (F8 console of the players near a vehicle, extra lines in its log file)
  only come with `Debug = true`, off by default.
- **te_mechanic** comes with one workshop on the plain GTA V map: `mechanic` ("Airfield Garage") on the apron of the
  Sandy Shores Airfield, with every station type (car, truck and bike lifts, paint booth, dyno, aircraft spot). Its job
  is `mechanic` (on ESX create it with `install/jobs/esx.sql`), its points are relative to one `anchor`, so moving the
  anchor moves the whole workshop. The former defaults `bennys`, `peters` and `deadframe` need a matching building map
  and are now examples in `config/workshops.example.lua`; whoever used one copies it into `config/config.lua` with the
  same key, and orders, stock and the business account stay (README → The default workshop).
- **Restart te_mechanic**, and te_bridge or te_garage which take it along, only while no player is connected, otherwise
  with the next server restart: a client that has loaded the streamed props still uses them while the resource unloads
  them, and the game can crash, also far away from a workshop. Chameleon paints look white after such a restart until the player reconnects.
- **te_mechanic** ships with its workshop props, 3D models by Inaarix
  ([forum.cfx.re/u/inaarix](https://forum.cfx.re/u/inaarix/summary)) published as open source with the author's
  permission; please keep this credit when you reuse them. The item images are not included. All model names
  are in `Models` of its settings, so you can use your own models. The data of the 16 chameleon paints is included; it comes
  from [BJDevelopes/esx-chameleonpaint](https://github.com/BJDevelopes/esx-chameleonpaint) and stays under the
  GPL-3.0 (details in its README and in [THIRD_PARTY_NOTICES.md](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md)). Billing charges the customer's bank account, else cash, and pays the business account
  (`society`) only what was really taken; the customer pays at most what he agreed to (his own order, an accepted
  estimate), an offline customer is billed later or at pickup. For orders from $10,000 a deposit (`Pricing.deposit`, by default the cost of the parts) is taken from the bank account when he orders or accepts; it counts towards the bill, and without cover there is no order. A car in custody goes back once the agreed work is paid; work the customer never agreed to holds it for at most 48 hours (`Custody.reclaimFreeAfterHours`). Once the customer agreed (own order, accepted estimate, tow), the workshop on duty has a key for his car until the order is over, so it can be parked in the workshop garage without a key handover; after billing it keeps the key for 15 more minutes or until the car is parked (`Custody.keyGraceMinutes`, 0 = not at all), and the customer can collect the parked car right away; an order the mechanic wrote up alone gives none. te_garage is required (listed in `dependencies` of the manifest; start it after te_garage); te_hud,
  te_economy and te_phone are optional (without te_hud there is no vehicle display and no progress bar), te_staff is
  never needed. `/admintuning` is listed as an admin tool in `/teadmin` (or on te_staff's Vehicles tab next to *Full tune* while te_staff runs;
  ACE `command.admintuning`, optionally a te_staff right through `AdminTuningStaffRight`). By default (`Config.Protection.enabled = true`) it does wax
  and sealant itself, so te_carwax is not needed and must not run next to it (remove it from `server.cfg`; only to
  keep te_carwax set `Protection.enabled = false`); it also refuses to start next to `rcore_tuning`. te_economy is
  optional: without it all prices come from the settings. Wax and sealant are the items of te_carwax (`car_wax`,
  `paint_sealant`), the nitrous bottle is `nos_bottle`; older versions used German names, which te_mechanic moves to
  the new ones in its workshop storages (README → Items).
- **te_carwax**: garage scripts that restore the dirt level after taking a vehicle out can trigger
  `te_carwax:client:onTakeOut` and `te_carwax:server:syncOnTakeOut` so the protection holds.
