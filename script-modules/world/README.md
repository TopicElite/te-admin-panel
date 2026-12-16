# Script module: world

Panel module `world` for the game resource `te_world` (folder `te_world/` of this repository): map blips, NPCs,
elevators and the population (pedestrians, traffic, AI services) under `/fivem/world`, live through the running server;
while te_world does not run, the page shows a notice.

- **Needs:** no other module. Off on a new installation.
- **Rights:** `canViewWorld`, `canManageWorld`, `canManagePopulation`.
- **Panel database:** `world_action_log` (`src/main/resources/db/changelog/modules/world.yaml`).
- **User guide:** page `jobs-world` of the jobs module; resources: `docs/jobs-world.md`.
