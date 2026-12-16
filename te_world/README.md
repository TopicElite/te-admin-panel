# te_world

Map blips, standing NPCs, elevators and the population (pedestrians, traffic, AI services) from the
database, edited live in the TE Admin Panel (**FiveM → World**) and in te_staff (tab "World").
Every change reaches all players at once, without a restart.

## Install

```cfg
ensure oxmysql
ensure ox_lib
ensure ox_target      # optional: any target script te_bridge knows, else help text + E
ensure te_bridge
ensure te_world
```

The tables `te_world_blips`, `te_world_npcs`, `te_world_elevators`, `te_world_population` and
`te_world_settings` are created at the first start. Settings: copy lines from `config.default.lua` into a
`config.lua` next to it (language `locale` = `en` or `de`, NPC spawn distance, marker distance and colour, ride
time of the elevators, population control).

## Population control

`population.enabled` decides whether te_world touches the population at all. Off (default of a new installation),
te_world sets nothing: no density per frame, no boats, garbage trucks or random cops, the dispatch services stay as
GTA or the framework left them. On, every player gets the values of the panel tab "Population". The first values
are 100 % (the single-player game). Owners and admins switch it in the panel (**FiveM → World → Population**, card
"Control"); te_world keeps the file value and the panel value in `te_world_settings` and reads the panel value
within 10 seconds. An installation that ran te_world before this switch existed keeps control on: at the first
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
