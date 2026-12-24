# Scripts

Besides the panel and the resources that come with it (te_bridge, te_staff, te_jobs, te_world), there are more game
resources of the project in their own repository, **[te-scripts](https://github.com/TopicElite/te-scripts)**. They
need te_bridge, but not the panel. Some need another one of them: te_mechanic needs te_garage, te_arena the map
te_paintball_arena, te_apps needs te_phone or te_tablet. A few have an optional panel module. They talk to the
framework, the inventory, target, voice and the other scripts of your server only through
[te_bridge](bridge.md), so they run on ESX, QBCore and Qbox.

| Package | Resources | Page |
|---|---|---|
| Vehicles | `te_garage`, `te_mechanic`, `te_carsteal`, `te_carwax`, `te_transport` | [Vehicle scripts](vehicle-scripts.md) |
| HUD and radio | `te_hud`, `te_radio` | [HUD and radio](hud-radio.md) |
| Housing | `te_housing` | [Housing](housing.md) |
| Leisure | `te_arena`, `te_paintball_arena`, `te_humanelabs`, `te_wildlife` | [Leisure](leisure.md) |
| Phone | `te_phone`, `te_apps`, `te_tablet` | [Phone](phone.md) |
| Economy | `te_economy`, `te_coinshop`, `te_creatorcode`, `te_banking`, `te_sellshop`, `te_crafting` | [Economy](economy.md) |

Every resource folder has a `README.md` with the full description, items, exports and settings; the pages here are
the overview for operators.

## Install { #install }

Each resource has its own version and its own release on the
[releases page of te-scripts](https://github.com/TopicElite/te-scripts/releases): the tag is
`<resource>-v<version>` (for example `te_garage-v0.1.0`), the asset `<resource>-<version>.zip` with its `.sha256`.
Before a resource has a release, take its folder from the repository.

1. Unpack the archive into the `resources/` folder of the game server, next to `te_bridge` (any subfolder such as
   `resources/[te]/` works). Keep the folder name, other resources call it by that name.
2. Start it after `oxmysql` and `te_bridge`:

   ```cfg
   ensure oxmysql
   ensure te_bridge
   ensure te_garage
   ```

3. Tables are created at the first start.
4. Settings: copy the lines you change from `config.default.lua` (some resources keep it in `config/`) into a
   `config.lua` next to it. te_bridge reads and merges it (tables key by key, a list replaces the default list as a
   whole). Never change `config.default.lua` itself, every update replaces it; your `config.lua` is not part of the
   release.
5. Texts come in English and German (setting `Locale` or `locale`: `en` or `de`). Commands answer to their English
   name in every language; your own names: [Command names](bridge.md#command-names).

To update, replace the folder and keep your `config.lua`.

**te_bridge:** take the newest te_bridge from the [panel releases](https://github.com/TopicElite/te-admin-panel/releases).
A script that uses an area or export of te_bridge needs a bridge that has it; the
[bridge interface](bridge-api.md) describes what each script may call.

## Optional parts

Areas a script uses but your server has no script for (a dispatch, a minigame, a HUD, a license script …) are
simply left out: the feature does nothing, the rest keeps running. Which areas exist and which scripts te_bridge
knows for them: [te_bridge](bridge.md).

## Bugs and questions

Problems with one of these scripts go to the
[issues of te-scripts](https://github.com/TopicElite/te-scripts/issues), problems with te_bridge or the panel to the
[issues of te-admin-panel](https://github.com/TopicElite/te-admin-panel/issues). Security issues: the security policy
of the repository the problem is in. te-scripts is licensed like the panel under the AGPL-3.0-or-later; parts from
others and their licenses are listed in its
[THIRD_PARTY_NOTICES.md](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md).
