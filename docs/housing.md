# Housing

`te_housing` is a stand-alone game resource for houses from the [te-scripts](scripts.md) repository
([README](https://github.com/TopicElite/te-scripts/blob/main/te_housing/README.md)). It needs no panel module and talks to the framework only
through [te_bridge](bridge.md), so it runs on ESX, QBCore and Qbox.

What it does: buying and renting through a real estate office (agents, viewings, contracts, rent to the business
account), keys with single rights, one or two house stashes, furnishing inside and on a drawn plot, surveillance
cameras, upkeep (house plant, power on credit, defects), house garages with `te_garage`, a mailbox, a doorbell and
burglaries with traces for the police. Its tables (`te_housing_*`) are created at the first start.

## Install

Unpack `te_housing-<version>.zip` from its [releases in te-scripts](scripts.md#install) next to
`te_bridge`, the same way as [te_bridge](bridge.md#get-te_bridge), and start it after it:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_housing
```

Optional, started before `te_housing`: `te_garage` (house garages, [vehicle scripts](vehicle-scripts.md)),
`te_economy` (prices), `te_hud` ([HUD and radio](hud-radio.md): radial menu entries and the skill games of burglaries and repairs).

Admins of housing get the ACE right `te_housing.admin`:

```cfg
add_ace group.admin te_housing.admin allow
```

## Settings

Copy the lines you change from `config/config.default.lua` into a `config/config.lua` next to it; te_bridge reads
and merges it. Never change `config.default.lua` itself, every update replaces it. A list (interiors, shells,
furniture catalogue …) replaces the default list as a whole. Change at least the job of the real estate office
(`Agents.job`, its business account gets rent, deposits and commission), the office location, the authority jobs and
the prices. Texts come in English and German (`Locale` = `en` or `de`).

## Burglary loot

A burglar finds loot in two places: at the loot spots (safe, drawer, closet), which always give random things from
`Robbery.items`, and in the stash of the house. `Robbery` in the config decides what lies in that stash. The defaults
keep the behaviour of earlier versions.

| Setting in `Robbery` | Default | Meaning |
|---|---|---|
| `cooldown` | `2880` | minutes a house is left alone after a burglary (per house: `robCooldown` in `HouseOverrides`) |
| `residents` | `'any'` | who has to be on the server for a burglary: `'any'`, `'online'` (at least one resident) or `'offline'` (none). Residents are the owner and everybody with a key, never the burglar |
| `lootSpots` | `true` | `false`: no loot spots, only the stash |
| `stash.source` | `'mixed'` | `'real'` = things of the residents, `'virtual'` = random loot, the residents lose nothing, `'mixed'` = both |
| `stash.realChance`, `stash.virtualChance` | `100`, `100` | only for `'mixed'`: percent per burglary that this part is among it |
| `realLootChance` | `15` | percent per stack of the residents that the burglar finds it |
| `stash.real.stashes` | `{ 1 }` | which house stashes count: `{ 1 }`, `{ 2 }` or `{ 1, 2 }` |
| `stash.real.residents` | `'any'` | like `residents`, but only protects the things of the residents; the random loot stays |
| `stash.real.order` | `'random'` | which stacks come first when a limit is reached: `'random'` or `'first'` (from the first slot on) |
| `stash.real.minStacks`, `maxStacks` | `0`, `0` | at least / at most this many stacks, `0` = no limit |
| `stash.real.maxPieces` | `0` | at most this many pieces of one stack, `0` = the whole stack |
| `stash.real.maxWeight` | `0` | weight of all of it together in the unit of the inventory, `0` = no limit |
| `stash.real.allow`, `block` | empty | only these items / never these items (`block` wins); `*` stands for any text, upper and lower case do not matter |
| `warehousePart` | `30` | random loot without a fitting table: percent of the lines of `items`, each once; a `cash` line becomes the item `cash`, or `money` where the inventory calls it that |
| `stash.virtual.tables` | empty | your own random loot: `items` with `name`, `min`, `max`, `weight`, `drawsMin` and `drawsMax` draws, optionally only for an `interior` or a `risk` (`'low'`, `'medium'`, `'high'`) of the house. The first table that fits counts |

Things of the residents really move into the loot stash. What the burglar leaves there goes back into the stash it came
from when the burglary ends. At the start the server checks these settings and writes one line per mistake to the console
(`config, Robbery: …`), for example an item the inventory does not know, an empty table or a chance above 100, and says
what it uses instead.

**Realistic:** only what the residents really own, from both stashes, and only while one of them is there to react.

```lua
return {
    Robbery = {
        realLootChance = 25,
        residents = 'online',
        lootSpots = false,
        stash = {
            source = 'real',
            real = { stashes = { 1, 2 }, maxStacks = 6, maxPieces = 20,
                block = { 'weapon_*', '*key*', 'phone', 'id_card' } },
        },
    },
}
```

**Casual:** random loot every time, in half of the burglaries also a few small things of the residents, and nothing of
theirs while they are offline.

```lua
return {
    Robbery = {
        realLootChance = 30,
        stash = {
            source = 'mixed',
            realChance = 50,
            real = { residents = 'online', maxStacks = 2, maxPieces = 5, block = { 'weapon_*', '*key*', 'phone' } },
        },
    },
}
```

**Only random:** the residents never lose anything; houses with a high risk are worth more.

```lua
return {
    Robbery = {
        stash = {
            source = 'virtual',
            virtual = { tables = {
                { risk = 'high', drawsMin = 4, drawsMax = 6, items = {
                    { name = 'goldbull',        min = 1, max = 2, weight = 20 },
                    { name = 'md_goldnecklace', min = 1, max = 3, weight = 80 },
                } },
                { drawsMin = 1, drawsMax = 3, items = {
                    { name = 'md_goldring',     min = 1, max = 2, weight = 70 },
                    { name = 'md_goldearings',  min = 1, max = 2, weight = 30 },
                } },
            } },
        },
    },
}
```

## What you bring yourself

- **Interiors.** The default interiors belong to the game, no extra map is needed. The offices and the Eclipse
  penthouses (`modern_1` to `modern_3`, `eclipse_penthouse`, `eclipse_suite`) are only there while
  [bob74_ipl](https://github.com/Bob74/bob74_ipl) or a similar resource loads them (the QBCore and Qbox recipes bring
  it). On a server without it take these lines out of `Interiors`. A house keeps the points it was created with, so a
  corrected template only counts for new houses.
- **Shells.** The default list names the K4MB1 Starter Shells, which do not ship with this resource. Install a shell
  pack of your choice or replace `Shells.list`. A shell whose model is not streamed drops out of the agent lists by
  itself and the server console names it once; a house standing in such a shell cannot be entered or burgled, the
  player gets the message "Interior not available". MLO houses need no shell.
- **Inventory.** Stashes are opened only by your inventory resource through te_bridge, at the spot where the
  residents placed them in the house; the house menu shows weight, slots and upgrades, but no items. Every inventory
  with stashes works ([list](bridge-api.md#inventory)); stash logs need ox_inventory or qb-inventory 2.1 and newer, and
  only ox_inventory changes the slot count while the stash is open. House stashes are server-only: nobody opens one
  from the client by its name, only the server after its checks at the storage spot. That holds
  with ox_inventory and qb-inventory 2.x. qb-inventory 1.x, lj-inventory and ps-inventory open any stash a client names;
  te_bridge can only close it again at once. qs-inventory has client events of its own that te_bridge cannot see. With
  these four te_housing writes one warning to the console at the start.
- **Build-mode music.** Without a file the build mode plays its own calm soundscape. To play your own track, put an
  `.ogg` into `html/dist` and set `Props.music.file`.

## Commands

Every command answers to its English name and, with `Locale = 'de'`, also to the German one in brackets. The English
name always works. The script checks the permission itself (`te_housing.admin`, agents), there is no command ACE.

| Command | Who | What |
|---|---|---|
| `/furnish` (de `/einrichten`) | residents | build mode in the house or on the own plot |
| `/leavehouse` (de `/hausverlassen`) | everybody inside a house | the way out when the option at the exit is missing (a target script that fails); within 10 m of the exit |
| `/createhouse` (de `/hauserstellen`) | admins, agents | house creator |
| `/evicthouse <house>` (de `/hausraeumen`) | admins, agents | ends the tenancy or ownership after a question; the house stays and can be given away again |
| `/deletehouse <house>` (de `/hausloeschen`) | admins, agents | removes the house from the catalogue after a question; a resident loses it |
| `/housebuild` (de `/hausbau`), `/housetools` (de `/hauswerkzeug`) | agents | furnishing mode of the agent, agent tools |
| `/houseplot [house]` (de `/grundstueck`), `/showhouseplots` (de `/grundstueckezeigen`) | admins, agents | draw a plot, show the borders nearby |
| `/gethousepoint <point>` (de `/hauspunktlesen`), `/showhousepoints [interior]` (de `/hauspunktezeigen`), `/shellpoints` (de `/shellpunkte`) | admins, agents | read a point for the config, show the points of an interior, walk the points of a shell |
| `/fixhousepoints` (de `/hauspunktereparieren`) | admins, agents | add missing points to every house |
| `/givehouseprop <house> <model> [amount]` (de `/hausmoebelgeben`), `/houserobreset [house]` (de `/einbruchzuruecksetzen`) | admins, console | give furniture, lift the lock after a burglary |

`/evicthouse` and `/deletehouse` save the stash to the table `te_housing_stash_backup` before it is cleared and pay the deposit of a rental
back from the business account. If a stash cannot be read, nothing happens.

Agents work at the counter of the office. Price, deposit and rent have to be within `Agents.limits`; the customer sees
every amount and what is due now, and signs exactly that. Before every payment at a house the script asks with the price.

The names in `Commands`, `Plot` and `Props` of the config are the English names.

## Exports (server)

`GetOwnedHouses(identifier)` lists the houses of a character, `GrantHouseProp(houseId, model, amount)` gives a
furniture piece into the stock of a house (for example as a reward). The garage exports are used by `te_garage`.
