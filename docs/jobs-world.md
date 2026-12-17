# Jobs and world

Two game resources ship with the panel: **te_jobs** (job creator) and **te_world** (map blips, NPCs, elevators,
population). They belong to the panel modules **Jobs** and **World** and talk to the framework only through
[te_bridge](bridge.md), so they run on ESX, QBCore and Qbox. Without them the two modules show a notice instead of
data; job lists elsewhere in the panel still come from the game database ([game database mapping](game-database.md)).

## Install

Unpack `te_jobs-<version>.zip` and `te_world-<version>.zip` from the release (before the first release: the
folders `te_jobs/` and `te_world/` of the repository) next to `te_bridge`, the same way as
[te_bridge](bridge.md#get-te_bridge), and start them after it:

```cfg
ensure oxmysql
ensure ox_lib
ensure ox_target      # optional: any target script te_bridge knows (ox_target, qb-target), else help text + E
ensure ox_inventory   # optional: stashes need an inventory with stashes (ox_inventory, qb-inventory, qs-inventory)
ensure te_bridge
ensure te_jobs        # before players can join
ensure te_world
```

Both create their tables at the first start. Settings: copy lines from `config.default.lua` into a `config.lua` next to
it (only what differs, read through te_bridge like te_staff). Then switch the modules on under **Settings → Modules**
and give the permissions (`canViewJobs`, `canManageJobs`, `canViewWorld`, `canManageWorld`, `canManagePopulation`).

| Setting | Resource | Default | Meaning |
|---|---|---|---|
| `locale` | both | `"en"` | language of the texts in the game (`en`, `de`) |
| `defaultJob` | te_jobs | `"unemployed"` | job a character falls back to (faction ban, job taken away); can never be deleted. *Panel* |
| `protectedJobs` | te_jobs | `{ "unemployed" }` | further jobs that cannot be deleted |
| `factionBanTypes` | te_jobs | `{ "state", "crime" }` | job types a faction ban keeps a character out of. *Panel* |
| `factionBan.enabled` | te_jobs | `true` | `false` = no faction bans at all (see below). *Panel* |
| `factionBan.maxDays` | te_jobs | `365` | longest ban in days (1–3650). *Panel* |
| `factionBan.defaultDays` | te_jobs | `5` | duration suggested in the panel and in te_staff. *Panel* |
| `factionBan.dismissOnSet` | te_jobs | `false` | `true` = setting a ban also takes away a faction job the character has right now. *Panel* |
| `stash.slots`, `stash.maxWeight` | te_jobs | `50` / `100000` | size of a new stash (slots 1–500, grams 1000–1000000000); existing stashes keep theirs. *Panel* |
| `markerDistance` | both | `15.0` / `12.0` | distance of the markers (stashes, cloakrooms, elevator stops) |
| `markerColour` | both | `{ 0, 182, 0, 160 }` / `{ 0, 182, 0, 140 }` | colour of those markers: red, green, blue, alpha |
| `npcSpawnDistance` | te_world | `120.0` | NPCs are spawned only within this distance |
| `elevatorRide.baseMs`, `.perFloorMs`, `.passageMs` | te_world | `300` / `500` / `150` | how long the screen stays black on a ride: base + per floor, a passage on its own |
| `population.enabled` | te_world | `false` | `true` = te_world sets the population (see below); `false` = it leaves pedestrians, traffic and AI services alone. *Panel* (World) |

Settings marked *Panel* are **game rules**: owners and admins change them without touching the file — te_jobs on
**FiveM config → Jobs** (card "Game rules"), te_world on **FiveM config → World → Population** (card "Control"). The
resources keep them in the tables `te_jobs_settings` / `te_world_settings` (value of the file and value of the panel);
a value set in the panel wins and reaches the running server within 10 seconds. "Use the values from config.lua" drops
the panel values of te_jobs again.

## te_jobs

**Jobs and grades.** A job saved in the panel (or in te_staff) is *managed* by te_jobs: te_jobs stores it in
`te_jobs`/`te_jobs_grades` and writes it into the framework through te_bridge — ESX tables `jobs`/`job_grades`
(then `ESX.RefreshJobs()`), on QBCore `AddJob`/`UpdateJob`, on Qbox `CreateJobs`. QBCore and Qbox forget jobs added at
run time when the core restarts, so te_jobs writes every managed job again at its own start; start it before players
join. Jobs that only the framework knows (SQL on ESX, `shared/jobs.lua` on QBCore/Qbox) are mirrored into the tables
at every start, so the panel lists them; saving one makes it managed.

- Names: `a-z`, `0-9` and `_`. Grade names follow the same rule, except names that already exist.
- Moving grades renumbers the members in the same step, online and in the database (ESX `users`, QBCore
  `players.job`, Qbox also `player_groups`), and the minimum grades of the points follow. A grade that still has
  members cannot be removed, a job that anybody has cannot be deleted.
- **Members** count every character with the job as active job. Players online count with their live job (ESX and
  QBCore save it late), the database only for the others, so nobody counts twice. Without the game server the panel
  counts the database only and says so above the list.
- **Type**: legal, state or crime. QBCore/Qbox get "state" as job type `leo`. **Boss grades** become `isboss` there.

**Points.** *Stash* (needs an inventory with stashes through te_bridge: ox_inventory, qb-inventory or qs-inventory; without one the
point stays and the panel shows it as not available): starts with the size from `stash.slots`/`stash.maxWeight`; shared or personal, for the job from a minimum grade or for everybody;
"cooled" stops the decay of items with `degrade` while they lie in it (needs item hooks, today ox_inventory). The stash name is fixed when the point is
created. *Cloakroom*: opens the clothes-only menu of the clothing script set up in te_bridge (`integrations.clothing`, export
`openOutfitMenu`): with esx_skin only the clothing parts (no sex, face, hair or skin), with qb-clothing the saved outfits.
A player sees the points of the current job from the minimum grade on, over the target script te_bridge uses
(area `target`; without one a help text with E).

**Faction ban.** Set on the character page or in te_staff, 1 to `factionBan.maxDays` days (suggested
`factionBan.defaultDays`), stored in UTC. A banned character who gets a job of a type in `factionBanTypes` is set back
to `defaultJob`. With `factionBan.dismissOnSet` a faction job the character already has is taken away as well (online at
once, otherwise at the next login). `/factionban` (with `locale = "de"` also `/fraktionssperre`; the English name
always works) shows a player the own ban. With `factionBan.enabled = false` there
are no faction bans: nothing is enforced, `/factionban` only says so, the panel and te_staff hide the ban; stored bans
stay and count again once it is switched back on.

**Exports** (server): `GetJobList`, `GetJob`, `GetJobType`, `IsBoss`, `SaveJob`, `SaveJobSettings`, `DeleteJob`,
`GetPoints`, `UpsertPoint`, `DeletePoint`, `GetFactionBan`, `SetFactionBan`, `RemoveFactionBan`, `GetSettings` (game
rules: `defaultJob`, `stash = { slots, maxWeight }`, `factionBan = { enabled, types, maxDays, defaultDays, dismissOnSet, hint }`), `GetJobTypes`
(`{ name, label, groupLabel }` in the language of te_jobs), `GetDefaultJob`. A refusal comes back as
`{ error = reason }` (an export across resources returns only its first value); `SetFactionBan` refuses with
`bad_days` or `faction_ban_off`. Events: `te_jobs:ready`, `te_jobs:jobChanged(name)`,
`te_jobs:factionBanChanged(characterId, ban)`, `te_jobs:settingsChanged(settings)`.

**App "Dienste" (te_apps).** te_jobs answers the company directory and the boss menu of the phone/tablet app
"Dienste" (te_apps setting `Services.resource = "te_jobs"`, the default). Which jobs are listed comes from
`services.directory` in `config.lua` (job name → `{ label, place, call, message, top, shop, menu, autoDuty, logo,
blips }`) and from the card "Services app" of a job in the panel (job page → Settings): its own entry is stored
with the job (`te_jobs.data.services`, written through `SaveJobSettings`). It always sets shown, call, message, place
and blips; name, picture link (https only), top, shop, menu and autoDuty each keep the config value unless the card
sets them ("Default from the config.lua"). A job without an own entry uses the config entry; a boss sets the picture, opens and closes a `shop` job and keeps its menu card in the app. Members see
their jobs (with a multijob script all of them), go on and off duty (te_bridge `setDuty`), switch the active job and
leave a job (`services.leaveBanDays` days of faction ban for faction types). Bosses (boss grades of the job, without
any the highest grade) manage the staff — list offline included (te_bridge `getJobEmployees`), grade (never above their
own), suspend (no duty), fire, hire somebody standing next to them who confirms (te_bridge `confirmDialog`), personnel
file, hire date, bonus and deposits/withdrawals with the business account (te_bridge `society`). Changing somebody
offline needs a multijob script. Tables: `te_jobs_services`, `te_jobs_staff` (hire date in UTC, suspension, minutes on
duty), `te_jobs_staff_notes`. Exports: `ServiceList`, `GetManualOpenSocieties`, `GetOpenSocieties`, `GetPlayersWithJob`,
`JobState`, `JobAction`, `JobLeave`, `JobMembers`, `JobLogo`, `JobAdmin`.

## te_world

| Part | What it does |
|---|---|
| Blips | title, sprite, colour, scale, short range, on/off |
| NPCs | model, position and heading (body height, the ped stands 1 m lower), optional scenario; decoration only |
| Elevators | 2–20 floors over te_bridge's target script, menu through the area `menu` (without a menu script the option rides to the next allowed floor); per floor a description, a job lock (`police:2, ambulance:0`) and "arrival only"; a passage has exactly two points and no menu |
| Population | pedestrians, traffic, parked cars and scenario peds in percent of the single-player game (0–150), boats, garbage trucks, random cops, dispatch services |

**Population control** is a switch (`population.enabled`). Off, te_world sets nothing at all: no density per frame,
no boats, garbage trucks or random cops, the dispatch services stay as GTA or the framework left them. On, it sets the
values of the tab "Population" for every player. A new installation starts with control off and the values at 100 %
(the single-player game), so switching it on changes nothing at first. An installation that ran te_world before the
switch existed keeps control on: at the first start with the switch te_world stores "on" once as a panel value.
Switched off while running, the densities fall back to GTA at once; boats, garbage trucks, cops and dispatch keep the
last value until the player reconnects.

The population needs `set onesync_population true` in the server configuration; with `false` OneSync spawns nothing.
The convar only counts at the server start.

**Exports** (server): `GetAll`, `GetPopulation` (values plus `enabled`), `SetPopulation`, `GetSettings`
(`population = { enabled }`), `UpsertBlip`, `UpsertNpc`, `UpsertElevator`, `DeleteBlip`, `DeleteNpc`,
`DeleteElevator`; refusals as `{ error = reason }`. Event (server): `te_world:settingsChanged(settings)`.

## Writing only through the resources

Both keep their data in memory and send every change to the players at once. The panel therefore reads the tables but
writes only through the resources (panel → te_bridge → te_staff → export); a database write past them would stay
invisible until the next start. When the game server cannot be reached, the panel changes nothing.
