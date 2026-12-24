# Script module folder: garages and fleet

Two panel modules for the game resource `te_garage` (`te_garage/` in this repository):

- `garages` — garage locations, parking spots, halls and access, generated into `te_garage/config/garages.lua` through
  draft → test server → deploy request (right `canManageGarages`).
- `fleet` — job vehicles in the vehicle table of the framework (ESX `owned_vehicles`, QBCore/Qbox `player_vehicles`,
  names from the game database mapping), effective immediately, also as a tab on the job page (right
  `canManageFleet`); limits under Settings → Operations.

Both are off on a new installation. The path of the generated file is the property
`config.garage.garages-relative-path` (default `[scripts]/te_garage/config/garages.lua`). Panel database:
`garage_definitions` (`src/main/resources/db/changelog/modules/garages.yaml`). Schema profile:
`src/main/resources/game-schema/te_garage.yml`. User guide: `docs/handbook/garages.md`; operators:
`docs/vehicle-scripts.md`.
