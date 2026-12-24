# Leisure

Four stand-alone game resources from the [te-scripts](scripts.md) repository for things to do besides work: paintball,
a heist and hunting. They need no panel module and talk to the framework and every other script only through
[te_bridge](bridge.md), so they run on ESX, QBCore and Qbox:

| Resource | What it does | Tables |
|---|---|---|
| **te_arena** | paintball: open or private lobbies, two teams, rounds with a timer, hits until out, spectating, a live scoreboard in the arena and a top list; practice targets in a test mode | `te_arena_stats`, `te_arena_matches` |
| **te_paintball_arena** | the map for te_arena: an indoor arena under the Kortz Center with cover (barrels, pallets, plywood walls, sandbags, a shack, a tower) | none |
| **te_humanelabs** | a heist on the Humane Labs research lab: a contact sells access, three ways in (keycard, vent, roller door), an alarm level with security teams in waves, loot carried to a vehicle, a buyer; afterwards the lab stays closed for 72 hours | `te_humanelabs_state`, `te_humanelabs_cases` |
| **te_wildlife** | wild animals in hunting areas, hunting with the musket and gutting, a game dealer, hunting licenses, a fence, rangers with poaching and roadkill alerts, a ranger station with the license register and species protection | none (species protection in the server's KVP) |

The full description, items and settings are in the README of each folder:
[te_arena](https://github.com/TopicElite/te-scripts/blob/main/te_arena/README.md),
[te_paintball_arena](https://github.com/TopicElite/te-scripts/blob/main/te_paintball_arena/README.md),
[te_humanelabs](https://github.com/TopicElite/te-scripts/blob/main/te_humanelabs/README.md),
[te_wildlife](https://github.com/TopicElite/te-scripts/blob/main/te_wildlife/README.md).

## Install

Unpack the archives from their [releases in te-scripts](scripts.md#install) next to `te_bridge` and start the ones
you want after it. te_arena needs its map and starts after it:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_paintball_arena
ensure te_arena
ensure te_humanelabs
ensure te_wildlife
```

Each needs te_bridge 1.2.0 or newer (te_paintball_arena is only a map). Tables are created at the first start. Settings: copy the lines you change from `config.default.lua` into a
`config.lua` next to it; it is plain data (points are tables such as `{ x = , y = , z = , w = }`, not `vector4`).
Texts come in English and German (`Locale = "en"` or `"de"`).

## What they take from te_bridge

| Area | te_arena | te_humanelabs | te_wildlife |
|---|---|---|---|
| framework (player, job, money, items) | ✓ | ✓ (also units on duty) | ✓ (also rangers on duty) |
| `target` | ✓ entrance and terminal | ✓ | ✓ carcasses and dealers |
| `hud`, needs | ✓ HUD off and hunger/thirst kept in the arena | | |
| inventory lock | ✓ during a round | | |
| `voice` (radio) | ✓ team radio (with pma-voice or mumble-voip it replaces the player's radio channel for the match) | | |
| `anticheat` | ✓ grace period for teleports | | |
| `notify` | ✓ | ✓ | ✓ |
| `progress` | | ✓ | ✓ |
| `minigame` | | ✓ vent, cameras, cold room | |
| `dispatch` | | ✓ silent alarm | ✓ poaching and roadkill alerts |
| `duty` | | ✓ | ✓ |
| `licenses` | | | ✓ hunting and fishing licenses, register |
| `log` | | ✓ | ✓ |

Without a script for an optional area the resource keeps running without that part: without a voice script there is
no team radio, without a minigame script the vent, cameras and cold room of the lab cannot be done, without a license
script everybody can sell game, weapons need the license item (see [Hunting license](#hunting-license)). Areas and their providers: [te_bridge](bridge.md) and the [bridge interface](bridge-api.md).

## Items

te_humanelabs and te_wildlife bring their items in `install/items/`: `ox_inventory.lua` for ox_inventory (also Qbox
and ESX with ox_inventory), `esx.sql` for the own inventory of ESX and `qbcore.lua` for `qb-core/shared/items.lua`.
Add the ones your server does not have yet; missing items are listed in the console at the start. Item images are not
included. With the panel you can create them instead under **FiveM Config → Items**
([items from the database](items.md)). te_humanelabs needs an inventory with trunks (ox_inventory, qb-inventory 2.x) for loading the
loot into a vehicle. te_arena brings its paintball gun as a streamed weapon (`WEAPON_PAINTBALL`).

## Hunting license

The block `LicenseRule` in the config of te_wildlife decides who needs a hunting license and what counts as one. The game
dealer and the poaching alert use the same rule. The defaults:

| What | Setting | Server with a license script (QBCore, Qbox, ESX with esx_license) | Server without one |
|---|---|---|---|
| Buy ammunition and other equipment | `needs.buy = 'script'` | with a license | everybody |
| Sell game to the dealer | `needs.sell = 'script'` | with a license | everybody |
| Buy weapons (`WEAPON_…`, the knife too) | `needs.weapons = 'always'` | with a license | with a license (the item) |
| Hunt without a poaching alert | `needs.hunting = 'always'` | with a license | with a license (the item) |

- `needs.*`: `'always'`, `'never'` or `'script'` (only on a server with a license script). `required = false` turns
  licenses off altogether.
- `source`: `'license'` = the license of the license script, `'item'` = an item in the inventory, `'any'` (default) = one of
  the two. `name` is the license in the script (`hunting`), `item` the item (`hunting_license`).
- `borrowed = false`: an item issued to another character does not count. An item without a name on it (sold by another
  shop, or an inventory without metadata such as the own one of ESX) always counts.
- One entry of `Shop.equipment` can differ: `license = false` never needs one, `license = 'hunting'` or `'fishing'` always
  needs this one.
- `instead` in an entry lists other item names for the same thing; the dealer sells the first one your inventory knows
  (`ammo-musket`, on QBCore `shotgun_ammo`). What the inventory does not know is not offered, the console names it.
- The dealer opens as soon as a player may trade anything with him; what is locked says what is missing.
- `Shop.access = 'ranger'` serves only the jobs of `Ranger.jobs` and asks for no license.

Older settings keep working: `Shop.withoutLicenseScript` (`'everybody'`, `'nobody'`) wins at the dealer on a server without a
license script, `Hunting.requireLicense = false` allows hunting without a license.

**Handing it out:** `/huntinglicense <server id>` issues the license, `/huntinglicense <server id> remove` takes it away (German
name `/jagdschein`, also in the console, ACE `command.huntinglicense`). The player has to be online. With a license
script the license goes there, otherwise the player gets the item with their name on it. `remove` also takes the player's
own items; an item somebody else carries stays there. The license register of the ranger station only knows what a license
script lists, never items.

| Server | What to prepare |
|---|---|
| QBCore, Qbox | nothing: the license is `licences.hunting` in the character metadata. On Qbox the police can issue it as well: `hunting = true` in `validLicenses` of qbx_police, then `/grantlicense <id> hunting` |
| ESX with esx_license | the license type once: `INSERT INTO licenses (type, label) VALUES ('hunting', 'Hunting license');`, then restart `esx_license` |
| ESX without esx_license | the item from `install/items/esx.sql` (with ox_inventory from `ox_inventory.lua`) |
| another license script | name it in te_bridge's `integrations.licenses` (`export:<resource>:<function>`). te_bridge can then only ask it, so the command hands out the item; issuing needs a provider with `grant` and `revoke` in te_bridge's `custom/` |

Examples for `te_wildlife/config.lua`:

```lua
-- QBCore/Qbox: the license is a card in the pocket, everybody may sell
return { LicenseRule = { source = 'item', needs = { buy = 'never', sell = 'never' } } }
```

```lua
-- ESX with esx_license: only the license of the script counts, for everything
return { LicenseRule = { source = 'license', needs = { buy = 'always', sell = 'always' } } }
```

```lua
-- no licenses at all, on any framework
return { LicenseRule = { required = false } }
```

## Commands

| Resource | Command (German name) | Who |
|---|---|---|
| te_arena | `/paintball` (`/paintballmenue`): opens the lobby menu again | everyone in the lobby |
| te_arena | test mode with practice targets | ACE `te_arena.test` |
| te_humanelabs | `/humanelabs` (`/laborstatus`), `/humanelabsreset` (`/laborzuruecksetzen`), `/humanelabsstop` (`/laborstopp`), `/humanelabspoint` (`/laborpunkt`) | ACE `command.<English name>` |
| te_wildlife | `/wildlife` (`/wildtiere`), `/wildlifezones` (`/wildzonen`), `/wildlifepoint` (`/wildpunkt`); `/huntinglicense <server id> [remove]` (`/jagdschein`); console `wildlife_logtest` (`wildtiere_logtest`) | ACE `command.<English name>` |

The English name always works, the German one with `Locale = "de"`; the ACE of the English name covers both. Your own
names go into `Commands` of each resource: [Command names](bridge.md#command-names).

## Notes

- **Restarting te_arena or te_paintball_arena**: only while no player is in the arena, better with the next server
  restart. The clients still use the streamed models and the game can crash.

- **Dirty money**: the fence of te_wildlife (`Fence.account`) and contact and buyer of te_humanelabs
  (`Contract.account`, `Buyer.account`) use `black`. QBCore and Qbox have no such account: set `cash` or `bank` there. Until
  then the goods stay with the player, a message says so and the console names the setting.
- **te_arena** lets players open or join a lobby only at the entrance (`EntranceReach`). Whoever leaves the arena another
  way (an admin, a hospital) leaves the lobby after `OutsideSeconds`.
- **Maps**: only te_arena needs an extra map, te_paintball_arena. te_humanelabs uses the lab of the game itself and
  te_wildlife stands at the sheriff's office in Paleto Bay and outdoors. On a server whose own map changes the lab or
  that office, set the points in the config anew (`/humanelabspoint`, `/wildlifepoint` print your position).
- **te_paintball_arena**: the streamed files reference each other by name and hash inside the binary files. Rename
  them only together, and keep the setting `Assets` of te_arena in step.
- **te_wildlife** exports `HasLicense(source | characterId, type)` (`hunting` follows `LicenseRule`) and `IsProtected(speciesId)` for other scripts.
  Weapons bought from the game dealer get a serial and go into a weapon register when one is known to te_bridge.
- **te_humanelabs** checks the results of its minigames on the server. Its contact only sells when enough police are
  on duty (setting in its config).
