# te_jobs

Job creator for ESX, QBCore and Qbox: jobs and grades, stashes and cloakrooms per job, faction bans.
Edited in the TE Admin Panel (**FiveM → Jobs**) and in te_staff (tab "Jobs"). The framework is reached
only through te_bridge.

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

## Game rules

The settings marked "(panel)" in `config.default.lua` (`defaultJob`, `factionBanTypes`, `factionBan.*`, `stash.*`) can also be
changed by owners and admins in the panel (**FiveM config → Jobs**, card "Game rules"). te_jobs writes the values of
its files into `te_jobs_settings` at every start; the panel stores its own value next to them. A value from the panel
wins, te_jobs reads it within 10 seconds and checks it again (an invalid one is reported in the console, the file value
counts).

## How jobs are stored

- A job saved through te_jobs is **managed**: te_jobs is its source and writes it into the framework
  through te_bridge (`saveJob`) when it is saved and at every start. ESX keeps it in `jobs`/`job_grades`;
  QBCore and Qbox only know jobs added at run time until they restart, which is why te_jobs adds them
  again at its start. Start te_jobs before players join, or they lose a job the core does not know yet.
- Jobs that only the framework knows (ESX tables, QBCore/Qbox shared files) are **mirrored** into
  `te_jobs` at every start, so the panel lists them. Saving one in the panel makes it managed.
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

The entries in `services.directory` are the default. In the TE Admin Panel (job page → Settings → card "Services
app") a job can get its own entry instead: shown or not, call, message, place and the locations on the map, plus
`label`, `logo` (an `https://` link), `top`, `shop`, `menu` and `autoDuty`. It is stored with the job (column `data`
of `te_jobs`). Shown, call, message, place and locations always replace the config entry; the other six fields only
when the panel sets them, otherwise the value from `config.lua` stays (field by field). "Default" in the panel
removes the own entry again.
