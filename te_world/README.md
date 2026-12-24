# te_world

Map blips, standing NPCs, elevators and the population (pedestrians, traffic, AI services) from the
database, edited live in the game (`/world`, `/worldpopulation`) or in the TE Admin Panel (**FiveM → World**).
Every change reaches all players at once, without a restart. Neither the panel nor te_staff is needed, only te_bridge.

## Install

```cfg
ensure oxmysql
ensure ox_lib
ensure ox_target      # optional: any target script te_bridge knows, else help text + E
ensure te_bridge        # 1.2.0 or newer
ensure te_world

add_ace group.admin command.world allow             # blips, NPCs, elevators
add_ace group.admin command.worldpopulation allow   # population, a right of its own
```

A group with `add_ace group.admin command allow` (txAdmin's default) already has both.

The tables `te_world_blips`, `te_world_npcs`, `te_world_elevators`, `te_world_population` and
`te_world_settings` are created at the first start. Settings: copy lines from `config.default.lua` into a
`config.lua` next to it (language `locale` = `en` or `de`, NPC spawn distance, marker distance and colour, ride
time of the elevators, population control, command names, `staffRight`).

## Editor in the game

| Command (`locale = "de"` adds) | ACE | What it opens |
|---|---|---|
| `/world` (`/welt`) | `command.world` | blips, NPCs and elevators: create, change, delete, teleport |
| `/worldpopulation` (`/weltbevoelkerung`) | `command.worldpopulation` | population values, AI services and the control switch |

Both are also admin tools of te_bridge: `/teadmin` lists them, and while te_staff runs, each is an item of
te_staff's bottom bar, shown inside te_staff's window. The server checks the right in every request.

- **Set here** takes the position and heading you have right now. **Walk there** closes the editor until you confirm
  the spot with ENTER (BACKSPACE = back without a change); the form stays as it was. Coordinates can also be typed, and
  a pasted `vector3(…)`/`vector4(…)` fills all fields.
- **Rights through te_staff:** its IC right "World" (`canEditworld`) opens the editor as well while te_staff runs, with
  its duty rules. `staffRight` in `config.lua` can let one more right count. Deleting always needs the ACE
  `command.world`, the population always its own ACE.
- Every change is a team action (te_bridge log, category `world`). The log on the panel page "Population" lists only
  changes made there.
- Only in the panel: sorting floors by dragging (in the game with the arrow buttons).

## Population control

`population.enabled` decides whether te_world touches the population at all. Off (default of a new installation),
te_world sets nothing: no density per frame, no boats, garbage trucks or random cops, the dispatch services stay as
GTA or the framework left them. On, every player gets the stored values. The first values
are 100 % (the single-player game). Switch it with `population.enabled` in `config.lua`, in the game under
`/worldpopulation` or in the panel (**FiveM → World → Population**, card "Control", owners and admins). A switch made in
the game or in the panel wins over the file; te_world keeps the file value and the panel value in `te_world_settings` and reads the panel value
within a few seconds. Switched back to the value of the file, the file counts again. An installation that ran te_world before this switch existed keeps control on: at the first
start with it te_world stores "on" once as a panel value.

## What it does

| Part | Behaviour |
|---|---|
| Blips | title, sprite, colour, scale, short range, on/off |
| NPCs | model, position and heading (body height, the ped stands 1 m lower), optional scenario; spawned only within `npcSpawnDistance`; decoration only (frozen, invincible) |
| Elevators | 2–20 floors over te_bridge's target script and menu (without a menu script the option rides to the next allowed floor); per floor a description, a job lock (`police:2, ambulance:0` = job and minimum grade) and "arrival only"; "passage" = exactly two points, no menu |
| Population | pedestrians, traffic, parked cars and scenario peds in percent of the single-player game (0–150), boats, garbage trucks, random cops and the dispatch services on or off |

Population needs `set onesync_population true` in `server.cfg`; with `false` OneSync spawns nothing,
whatever the percentages say. The convar only counts at the server start.

## Exports (server)

`GetAll()` → `{ blips, npcs, elevators, population }` · `GetPopulation()` (values plus `enabled`) ·
`GetSettings()` → `{ population = { enabled } }` · `SetPopulation(data, actor)` · `UpsertBlip/UpsertNpc/UpsertElevator(data, actor)` (with `id` = change) ·
`DeleteBlip/DeleteNpc/DeleteElevator(id, actor)`. A refusal comes back as `{ error = reason }`,
`actor` is `{ name, id }` or text and lands in `updated_by`. The caller checks permissions.

Write only through these exports: te_world keeps everything in memory, a database write past it stays
invisible until the next start.
