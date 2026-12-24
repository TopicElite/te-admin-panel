# Modules

Every feature of the panel is a module that administrators can switch on and off under
**Settings → Modules** (`/settings/modules`).

## What switching off does

When a module is off:

- its entries disappear from the sidebar;
- its pages and API routes answer **404 Not Found**, including `/api/v1/…`;
- its permissions disappear from the permissions pages (team members and tool groups). A permission that belongs to
  several modules stays visible as long as one of them is on;
- its API token scopes can no longer be chosen. Tokens keep the scopes they already have;
- its scheduled jobs stop. Clean-ups that delete data after its retention period (cached Discord
  messages, report screenshots, API usage, deploy backups) keep running, so switching a module off
  never keeps data longer;
- its Discord listeners ignore every event, and its slash commands and context menus are removed
  from your Discord server. Switching it on registers them again — no restart needed;
- the routes the game server calls for it (`/api/fivem/…`, `/api/internal/…`) answer
  **204 No Content**: the bridge counts the event as delivered and the panel stores nothing.

Granted permissions and token scopes are **kept** while a module is off and apply again when it is
switched back on. Work that was interrupted (an open mass unban, Discord start-up tasks of the
module) continues when the module is switched on again.

After installation the core functions are on. Off are the integrations (Grafana, Twitch, Plane,
CheaterStats) and every module that needs a script of its own on the game server besides `te_bridge`
and `te_staff`; switch those on only when the script runs:

| Module | Needs |
|---|---|
| Immigration (`immigration`) | an immigration script, connected through te_bridge ([Immigration](bridge-api.md#immigration)) |
| Phone apps (`phone-apps`) | `lb-phone` |
| Multijob (`multijob`) | a multijob script, connected through te_bridge ([area `multijob`](bridge-api.md#areas)), and its table mapped as `employment` ([Multijob](game-database.md#multijob)) |
| Jobs (`jobs`) — script module | `te_jobs` (ships with the panel, [Jobs and world](jobs-world.md)) |
| World (`world`) — script module | `te_world` (ships with the panel, [Jobs and world](jobs-world.md)) |
| Garages (`garages`), Fleet (`fleet`) — script modules | `te_garage` (from te-scripts, [Vehicle scripts](vehicle-scripts.md#panel)) |
| Coin shop (`coinshop`) — script module | `te_coinshop` (from te-scripts, [Economy](economy.md)) |
| Creator codes (`creator-codes`) — script module | `te_creatorcode` (from te-scripts, [Economy](economy.md)) and the module Twitch; the money of the rewards comes from `te_economy` when it runs |
| Price catalogue (`economy`) — script module | `te_economy` (from te-scripts, [Economy](economy.md)); it edits the same tables as the in-game menu of te_economy |

How a script module is built: [Script modules](#script-modules).

The setup guide lists the same in its step *Modules*. An installation that ran before this default kept
these modules on (the update writes their state down once).

If an active module asks the game database for a table or column that is not there, the panel logs it
once as a warning and stays quiet until a server or a module changes.

## Which modules for my server { #recommendation }

The framework makes no difference: ESX, QBCore and Qbox reach the panel through `te_bridge` and the
[game database mapping](game-database.md), and the defaults fit all three. What decides is which scripts
run on the server:

| Your server | Modules |
|---|---|
| Every server with `te_bridge` (ESX, QBCore, Qbox) | keep the defaults: characters, vehicles, stashes, phone numbers, live map, factions, inventory (items, shops, crafting) work through the bridge and the mapping |
| **without `te_staff`** (optional, [te_staff](te-staff.md)) | switch off *IC menu & FiveM rights* (`ic-menu`), *Queue* (`queue`) and *In-game reports* (`ingame-reports`): they configure te_staff and have no effect without it |
| `lb-phone`, a multijob script, an immigration script | switch on *Phone apps*, *Multijob*, *Immigration* ([table above](#what-switching-off-does)) |
| `te_jobs`, `te_world` | switch on *Jobs*, *World* |
| `te_garage` | switch on *Garages* and, for job fleets, *Fleet* |
| `te_coinshop`, `te_creatorcode` | switch on *Coin shop*, *Creator codes* (needs *Twitch*) |
| `te_economy`, and prices should be changed in the panel too | switch on *Price catalogue* |
| no Discord support (tickets, voice support) | switch off the Discord group you do not use; *Tickets* last, after *Ticket form* and *In-game reports* |
| no deploys between servers, no txAdmin | switch off *Deploy requests*, *txAdmin* (and with it *txAdmin configs*, *Maintenance mode*) |

Nothing is lost by trying: a switched-off module keeps its data and rights and comes back as it was.

## Dependencies

Some modules need others. The switch refuses and names the reason:

- a module cannot be switched **off** while an active module needs it
  (e.g. *Tickets* while *Ticket form* or *In-game reports* is on);
- a module cannot be switched **on** while a module it needs is off;
- **core modules** (panel core, users and permissions, dashboard, manual) cannot be switched off.

Every switch is recorded in the audit log (**Settings → Log**).

## Module list

| Group | Modules (key) |
|---|---|
| Core | Panel core (`panel`, core: sign-in, setup, settings, profile, the game server's connect check and join/leave), Users & permissions (`users`, core), Dashboard (`dashboard`, core), Manual (`docs`, core), Sanctions (`sanctions`), Notes (`notes`), Quick links (`quicklinks`), API tokens (`api-tokens`) |
| Discord | Tickets (`tickets`), Ticket form (`ticket-form`, needs Tickets), Support ratings (`support-ratings`), Voice support (`voice-support`), Discord sanctions (`discord-sanctions`), Community (`discord-community`), Logs (`discord-logs`), Embed builder (`embed-builder`), Changelog & roadmap (`changelog`) |
| FiveM game data | Characters (`characters`), Vehicles & plates (`vehicles`, needs Characters), Stashes (`stashes`), Phone numbers (`phone-numbers`, needs Characters), Live map (`livemap`), In-game reports (`ingame-reports`, needs Tickets), Multijob (`multijob`, needs Characters), Factions (`factions`), IC menu & FiveM permissions (`ic-menu`), Queue (`queue`) |
| Scripts | Phone apps (`phone-apps`, needs Characters), Inventory (`inventory`), and every script module that is installed (Jobs `jobs`, World `world`, …) |
| Operations | Deploy (`deploy`), txAdmin (`txadmin`), txAdmin configs (`txadmin-configs`, needs txAdmin), Grafana (`grafana`), Twitch (`twitch`), Plane (`plane`), CheaterStats (`cheaterstats`, needs Security check), Security check (`security`), Mass unban (`mass-unban`, needs Sanctions), Import (`import`, needs Sanctions; see [import.md](import.md)), Maintenance mode (`maintenance`, needs txAdmin), Support activity (`support-activity`), Immigration (`immigration`) |

Switching off **API tokens** closes the whole `/api/v1` API.

## Script modules { #script-modules }

A **script module** belongs to a game script of its own and lives completely in one folder,
`script-modules/<module>/`: code, pages, texts, database changes and its user guide page. The panel finds every module
folder that is present when it starts; without the folder the module simply does not exist. This release contains
**jobs**, **world**, **garages** (with fleet), **coinshop**, **creator-codes** and **economy**.

A script module

- registers itself with an object that implements `ScriptModule` (modules, permissions, settings, user guide pages, page
  slots);
- keeps its permissions in the table `module_permission` instead of columns; they appear on the rights pages and in tool
  groups like every other permission;
- brings its texts in `src/main/resources/i18n/<module>.properties` (English) and `<module>_de.properties`;
- brings its database changes in `src/main/resources/db/changelog/modules/<module>.yaml`; the master changelog includes
  that folder last, so a module added to an existing installation creates its tables on the next start;
- adds to pages of the core through **page slots** (for example buttons on the character page or tabs on the faction
  page) and to core functions through core interfaces (garages offered on the vehicle page, prices of sell shops).

**Is the resource running?** te_bridge reports the started resources of its server to the panel (in the answer to
"Test connection" and after every start or stop of a resource), the same list the game database mapping uses. While the
resource of **jobs** or **world** does not run on the main server, their pages show a notice instead of data and change
nothing. Without a report yet (older bridge, server not reached yet) the notice says so; "Test connection" on the
server page fetches the list.

## For developers

Core modules, their routes, sidebar entries and dependencies are declared in
`src/main/kotlin/de/topicelite/admin_panel/modules/PanelModules.kt`; the permissions and the modules they
belong to in `PanelPermissions.kt`. Script modules declare the same in their `ScriptModule` object; `ModuleRegistry`
lists both. A new page must list its route at its module, otherwise it stays reachable when the module is off.

A script module folder has `src/main/kotlin/de/topicelite/admin_panel/scriptmodules/<module>/`, `src/main/resources/`,
`src/test/kotlin/` and `docs/handbook/`; Gradle adds every folder present to the one panel build. The core never names a
script module: it reads permissions with `WebUserPermissions.has("…")`, renders page slots with `@pageSlots.of('<slot>', webUser)`
and asks core interfaces (`GarageDirectory`, `SellPriceSource`, `DefaultJobSource`, `SearchSource`, `FilesPublishedEvent`).
`ScriptModuleBoundaryTest` fails the build when the core names a module, or a module uses another module it does not
`require`. A schema profile for a module's resource (`game-schema/*.yml`) lives in the module folder, not in the core.

Background functions name their module with `@BelongsToModule("<key>")` on the class or method:

- `@Scheduled` jobs are skipped while the module is off (`ModuleJobGuard`); a clean-up that deletes
  data after its retention period sets `runsWhenOff = true`;
- JDA listeners get no events and JDA ready callbacks do not run while it is off; a callback runs
  when its module is switched on;
- a class that serves several modules belongs to the core module `panel` and checks
  `ModuleService.isEnabled(...)` in each branch;
- slash commands are listed per module in `SlashCommands`.

`ModuleOwnershipTest` fails the build for a scheduled job, listener, ready callback or controller
route without a module. Other code that should only run with a module on asks
`ModuleService.isEnabled("<key>")` or listens to `ModuleToggledEvent`.
