# te_jobs

Job creator for ESX, QBCore and Qbox: jobs and grades, stashes and cloakrooms per job, faction bans.
Edited in the game with `/jobadmin`, or in the TE Admin Panel (**FiveM config → Jobs**); neither the panel nor te_staff
is needed. The framework is reached only through te_bridge.

## Install

```cfg
ensure oxmysql
ensure ox_lib
ensure ox_target      # optional: any target script te_bridge knows, else help text + E
ensure ox_inventory   # optional: stashes need an inventory with stashes (ox_inventory, qb-inventory, qs-inventory)
ensure te_bridge
ensure te_jobs        # right after te_bridge, before players can join
```

Tables (created at the first start): `te_jobs`, `te_jobs_grades`, `te_jobs_points`,
`te_jobs_faction_bans`, `te_jobs_settings`, and for the app "Dienste" of te_apps `te_jobs_services`, `te_jobs_staff`,
`te_jobs_staff_notes`. Settings: copy lines from `config.default.lua` into a `config.lua` next to
it (only what differs).

## Job editor in the game

`/jobadmin` (with `locale = "de"` also `/jobverwaltung`) opens it. It needs the ACE `command.jobadmin`:

```cfg
add_ace group.admin command.jobadmin allow
```

It is an admin tool of te_bridge as well: `/teadmin` lists it, and while te_staff runs, it is the item **Jobs** of te_staff's bottom bar, shown inside te_staff's window.

- **Jobs:** create, change and delete jobs; grades with name, salary, boss flag, order (members keep their grade and get
  its new number); type; entry of the services app.
- **Locations:** stashes and cloakrooms, placed where you stand or by coordinates, moved with **Move here**, visited with
  **Go to**. Your input stays while the window is closed, so close it, walk to the place and open it again. The markers of
  the selected job stay visible for ten minutes.
- **Game rules** and **Faction bans:** the settings below, and setting or lifting bans, also for characters offline.

Everything is checked on the server for each call and applies at once. Two settings let a right of te_staff count as
well, only while te_staff runs:

| Setting | Default | Allows |
|---|---|---|
| `admin.staffRight` | `false` | everything, like the ACE |
| `admin.staffEditRight` | `"editjobs"` | jobs, grades, locations and the settings of a job; not deleting a job, game rules or faction bans |

A value is the name of an IC right of the panel, `"*"` for its group with all IC rights, or `false` for none.

Only the panel can do two things, because only it has the data: refuse to delete a job that one of its factions uses, and
write an SQL backup before it deletes one. In the game, deleting asks for the name of the job instead and is final.

## Game rules

The settings marked "(panel)" in `config.default.lua` (`defaultJob`, `factionBanTypes`, `factionBan.*`, `stash.*`) can also be
changed in the game (`/jobadmin`, **Game rules**) and by owners and admins in the panel (**FiveM config → Jobs**, card
"Game rules"); both change the same values. te_jobs writes the values of its files into `te_jobs_settings` at every
start; a changed value is stored next to them and wins. te_jobs reads one from the panel within a few seconds and checks it again (an invalid one is reported in the console, the file value
counts).

## How jobs are stored

- A job saved through te_jobs is **managed**: te_jobs is its source and writes it into the framework
  through te_bridge (`saveJob`) when it is saved and at every start. ESX keeps it in `jobs`/`job_grades`;
  QBCore and Qbox only know jobs added at run time until they restart, which is why te_jobs adds them
  again at its start. Start te_jobs before players join, or they lose a job the core does not know yet.
- Jobs that only the framework knows (ESX tables, QBCore/Qbox shared files) are **mirrored** into
  `te_jobs` at every start, so the editor lists them. Saving one makes it managed.
- Job names: `a-z`, `0-9` and `_` only. Grade names follow the same rule, except names that already
  exist.
- Moving grades (`from` in `SaveJob`) renumbers the members in the same step: in the database
  (ESX `users`, QBCore `players.job`, Qbox also `player_groups`) and online. A grade that still has
  members cannot be removed.

## Points

| Kind | Needs | Behaviour |
|---|---|---|
| `stash` | an inventory with stashes through te_bridge (ox_inventory, qb-inventory, qs-inventory); without one the point is kept and not available | shared or personal, open to the job from a minimum grade or to everybody; "cooled" stops the decay of items with `degrade` while they lie in it (needs item hooks, today ox_inventory). The stash name is fixed when the point is created |
| `cloakroom` | a clothing script set up in te_bridge (`integrations.clothing`) | opens a clothes-only menu (te_bridge `openOutfitMenu`: esx_skin clothing parts, qb-clothing saved outfits) |

A player sees the points of the current job from the minimum grade on, with a green marker, over the target
script te_bridge uses (area `target`: ox_target, qb-target; without one a help text with E).

## Faction bans

`SetFactionBan(characterId, days, reason, actor)` (1 to `factionBan.maxDays`, default 365),
`RemoveFactionBan(characterId, actor)`, `GetFactionBan(characterId)` → `{ active, until }` (UTC). A banned character
who gets a job of a type in `factionBanTypes` (default: state and crime) is set back to `defaultJob`. With
`factionBan.dismissOnSet` a faction job the character already has is taken away too (online at once, otherwise at the
next login). `/factionban` shows a player the own ban; with `locale = "de"` it is also `/fraktionssperre`. The
English name always works (commands go through `TE.command` of te_bridge, the language name comes from
`command.factionban` in `shared/locale.lua`). Your own names go into `commands` of the config, keyed by the English name (per language `{ de = '…' }`, `false` turns a command off, `_english = false` drops the English names); see Command names in the te_bridge documentation.

`factionBan.enabled = false` switches faction bans off: nothing is enforced, `SetFactionBan` refuses with
`faction_ban_off`, `/factionban` only says that there are none, the panel and te_staff hide the ban. Stored bans stay
and count again once it is switched back on.

## Exports (server)

`GetJobList()`, `GetJob(name)`, `GetJobType(name)`, `IsBoss(source)`, `SaveJob(def, actor)`,
`SaveJobSettings(name, { type, bossGrades, whitelisted }, actor)`, `DeleteJob(name, actor)`,
`GetPoints(job?)`, `UpsertPoint(point, actor)`, `DeletePoint(id, actor)`, plus the faction ban exports,
`GetSettings()` (game rules: `defaultJob`, `protectedJobs`, `factionBan = { enabled, types, maxDays, defaultDays,
dismissOnSet, hint }`), `GetJobTypes()` (`{ name, label, groupLabel }`, translated) and `GetDefaultJob()`.
A refusal comes back as `{ error = reason }`. The caller checks permissions. Events (server):
`te_jobs:ready`, `te_jobs:jobChanged(name)`, `te_jobs:factionBanChanged(characterId, ban)`,
`te_jobs:settingsChanged(settings)`.

Write only through these exports: te_jobs keeps jobs and points in memory.

## App "Dienste" (te_apps)

te_jobs serves the company directory and the boss menu of the app "Dienste" in te_apps (its setting
`Services.resource = "te_jobs"` is the default). List the companies in `services.directory` of your `config.lua`:

```lua
services = {
    directory = {
        police = { place = "Mission Row", top = true, blips = { { x = 428.0, y = -981.0, title = "Mission Row" } } },
        burgershot = { shop = true, menu = true },
    },
    leaveBanDays = 0,
},
```

`shop = true`: the company is opened and closed by hand (otherwise it counts as open while somebody is on duty);
`menu = true`: a menu card in the boss menu; `autoDuty = true`: always on duty in this job. Bosses (the boss grades of
the job, or its highest grade) manage staff, personnel files, bonuses and the business account from the tablet;
changing an offline member needs a multijob script in te_bridge.

A boss manages only people of the same or a lower grade; a higher grade, the own entry and people without the job are
refused. A suspended boss has no boss menu. Bonus, deposit and withdrawal book one after the other per company and only
when the money is there (`services.bonusMax`, `services.moneyMax` per booking). The other person has one open job offer at
a time, the same company may ask again after 20 seconds. Pages of the menu card load only from `services.imageHosts`
(default `fivemanage.com`): whoever looks at a page contacts that host. An employee who is online gets a message when a
boss promotes, demotes, suspends, reinstates or fires them.

The entries in `services.directory` are the default. In `/jobadmin` (job → Settings) or the TE Admin Panel (job page →
Settings → card "Services app") a job can get its own entry instead: shown or not, call, message, place and the locations on the map, plus
`label`, `logo` (an `https://` link), `top`, `shop`, `menu` and `autoDuty`. It is stored with the job (column `data`
of `te_jobs`). Shown, call, message, place and locations always replace the config entry; the other six fields only
when they are set, otherwise the value from `config.lua` stays (field by field). "Default" removes the own entry again.
