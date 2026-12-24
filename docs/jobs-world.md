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
| `admin.staffRight` | te_jobs | `false` | te_staff right that opens the whole editor while te_staff runs, besides the ACE, through te_staff's bar or `/teadmin` (the command `/jobadmin` needs the ACE, see below) |
| `admin.staffEditRight` | te_jobs | `"editjobs"` | te_staff right that opens it for editing jobs only |
| `factionBan.enabled` | te_jobs | `true` | `false` = no faction bans at all (see below). *Panel* |
| `factionBan.maxDays` | te_jobs | `365` | longest ban in days (1–3650). *Panel* |
| `factionBan.defaultDays` | te_jobs | `5` | duration suggested when a ban is set. *Panel* |
| `factionBan.dismissOnSet` | te_jobs | `false` | `true` = setting a ban also takes away a faction job the character has right now. *Panel* |
| `stash.slots`, `stash.maxWeight` | te_jobs | `50` / `100000` | size of a new stash (slots 1–500, grams 1000–1000000000); existing stashes keep theirs. *Panel* |
| `markerDistance` | both | `15.0` / `12.0` | distance of the markers (stashes, cloakrooms, elevator stops) |
| `markerColour` | both | `{ 0, 182, 0, 160 }` / `{ 0, 182, 0, 140 }` | colour of those markers: red, green, blue, alpha |
| `npcSpawnDistance` | te_world | `120.0` | NPCs are spawned only within this distance |
| `commands` | both | `{}` | own names of the chat commands |
| `staffRight` | te_world | `false` | one more te_staff right that opens the editor in the game (see below) |
| `elevatorRide.baseMs`, `.perFloorMs`, `.passageMs` | te_world | `300` / `500` / `150` | how long the screen stays black on a ride: base + per floor, a passage on its own |
| `population.enabled` | te_world | `false` | `true` = te_world sets the population (see below); `false` = it leaves pedestrians, traffic and AI services alone. *Panel* (World), in the game `/worldpopulation` |

Settings marked *Panel* are **game rules**: owners and admins change them without touching the file — te_jobs on
**FiveM config → Jobs** (card "Game rules") or in the game with `/jobadmin`, te_world on **FiveM config → World → Population** (card "Control"). The
resources keep them in the tables `te_jobs_settings` / `te_world_settings` (value of the file and value of the panel);
a value set in the panel wins and reaches the running server within a few seconds. "Use the values from config.lua" drops
the panel values of te_jobs again.

## te_jobs

### Job editor in the game { #jobadmin }

`/jobadmin` (with `locale = "de"` also `/jobverwaltung`) does in the game what the page **Jobs** does in the panel, so
te_jobs works without the panel and without te_staff. The ACE `command.jobadmin` opens it:

```cfg
add_ace group.admin command.jobadmin allow
```

`/teadmin` of te_bridge lists it too, and while te_staff runs, the item **Jobs** of its bottom bar shows the same editor
inside te_staff's window (one item, whichever of the two levels below you have). Locations are placed where you stand or by coordinates; the input stays while the window is closed, so you can
walk to the place in between. The tab **Faction bans** sets and lifts bans, for characters offline as well.

While te_staff runs, two settings let one of its rights count besides the ACE. `admin.staffEditRight` (default
`"editjobs"`, the IC permission **Job creator**) allows jobs, grades, locations and the settings of a job.
`admin.staffRight` (default `false`) allows everything, also deleting jobs, game rules and faction bans. The duty rules of
te_staff apply. `false` = none, `"*"` = the group with all IC permissions.

| Only in the panel | Why |
|---|---|
| refuses to delete a job that a faction uses | factions exist only in the database of the panel |
| SQL backup before a job is deleted | the panel writes it; in the game you type the name of the job instead, and deleting is final |
| fleet, faction garages and other cards of further modules | they belong to those modules |

### Jobs, points, faction bans

**Jobs and grades.** A job saved in the panel or in the game is *managed* by te_jobs: te_jobs stores it in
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
A player sees the points of the current job from the minimum grade on and, whatever the job, every stash for everybody, over the target script te_bridge uses
(area `target`; without one a help text with E). A stash opens only at its point: the server checks place, job and grade
(a stash for everybody only the place) and that the player is neither down nor cuffed. Another script or an inventory
menu cannot open it by its name from the client; qb-inventory 1.x, lj-inventory, ps-inventory and qs-inventory do not
fully keep that ([`serverOnly`](bridge-api.md#inventory)).

**Faction ban.** Set on the character page, in `/jobadmin` or in te_staff, 1 to `factionBan.maxDays` days (suggested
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
blips }`) and from the card "Services app" of a job (job page in the panel or `/jobadmin` → Settings): its own entry is stored
with the job (`te_jobs.data.services`, written through `SaveJobSettings`). It always sets shown, call, message, place
and blips; name, picture link (https only), top, shop, menu and autoDuty each keep the config value unless the card
sets them ("Default from the config.lua"). A job without an own entry uses the config entry; a boss sets the picture, opens and closes a `shop` job and keeps its menu card in the app. Members see
their jobs (with a multijob script all of them), go on and off duty (te_bridge `setDuty`), switch the active job and
leave a job (`services.leaveBanDays` days of faction ban for faction types). Bosses (boss grades of the job, without
any the highest grade) manage the staff — list offline included (te_bridge `getJobEmployees`), grade (never above their
own), suspend (no duty), fire, hire somebody standing next to them who confirms (te_bridge `confirmDialog`), personnel
file, hire date, bonus and deposits/withdrawals with the business account (te_bridge `society`). Changing somebody
offline needs a multijob script. A boss manages only people of the same or a lower grade; a higher grade, the own
entry and people without the job are refused. A suspended boss has no boss menu. Bonus, deposit and withdrawal book
one after the other per company and only when the money is there (`services.bonusMax`, `services.moneyMax` per
booking). The other person has one open job offer at a time, the same company may ask again after 20 seconds. Pages of
the menu card load only from `services.imageHosts` (default `fivemanage.com`): whoever looks at a page contacts that
host. An employee who is online gets a message when a boss promotes, demotes, suspends, reinstates or fires them. Tables: `te_jobs_services`, `te_jobs_staff` (hire date in UTC, suspension, minutes on
duty), `te_jobs_staff_notes`. Exports: `ServiceList`, `GetManualOpenSocieties`, `GetOpenSocieties`, `GetPlayersWithJob`,
`JobState`, `JobAction`, `JobLeave`, `JobMembers`, `JobLogo`, `JobAdmin`.

## te_world

te_world needs neither the panel nor te_staff: everything below can be edited in the game.

| Part | What it does |
|---|---|
| Blips | title, sprite, colour, scale, short range, on/off |
| NPCs | model, position and heading (body height, the ped stands 1 m lower), optional scenario; decoration only |
| Elevators | 2–20 floors over te_bridge's target script, menu through the area `menu` (without a menu script the option rides to the next allowed floor); per floor a description, a job lock (`police:2, ambulance:0`) and "arrival only"; a passage has exactly two points and no menu |
| Population | pedestrians, traffic, parked cars and scenario peds in percent of the single-player game (0–150), boats, garbage trucks, random cops, dispatch services |

### Editor in the game { #world-editor }

*Since 1.2.0.*

| Command (`locale = "de"` adds) | ACE | What it opens |
|---|---|---|
| `/world` (`/welt`) | `command.world` | blips, NPCs and elevators: create, change, delete, teleport |
| `/worldpopulation` (`/weltbevoelkerung`) | `command.worldpopulation` | population values, AI services and the control switch |

```cfg
add_ace group.admin command.world allow
add_ace group.admin command.worldpopulation allow
```

`add_ace group.admin command allow` covers both. The population has a right of its own, as in the panel
(`canManagePopulation`). Both are [admin tools](bridge-api.md#admin-tools) of te_bridge, so `/teadmin` lists them for whoever may use them, and
te_staff shows each as an item of its bottom bar with the editor inside its window. *Walk there* hides te_staff's window
until you take the spot.

- **Set here** takes the position and heading you have right now. **Walk there** closes the editor until you confirm
  the spot with ENTER (BACKSPACE = back without a change), the form stays as it was. Coordinates can be typed as well,
  and a pasted `vector3(…)` or `vector4(…)` fills all fields.
- With te_staff, its IC permission **World** (`canEditworld`) opens the editor too, with the duty rules of te_staff.
  The setting `staffRight` lets one more IC right count (`"*"` = the group with all IC rights). Deleting needs the ACE
  `command.world` itself, the population its own ACE; no te_staff right replaces them.
- The population page says when `onesync_population` is `false` and when the control is off, because the values have no
  effect then.
- Every change is a team action of the category `world` ([log](bridge.md#discord-log-and-team-actions)). The log on the panel page
  **Population** lists only changes made in the panel.

### Population { #world-population }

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
writes only through the resources (panel → te_bridge → export; te_staff is not needed); a database write past them would stay
invisible until the next start. When the game server cannot be reached, the panel changes nothing.
The editor of te_world in the game needs neither the panel nor te_staff.
