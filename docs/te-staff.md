# te_staff

`te_staff` is the staff menu in the game: duty, spectate, bans and warns from the game, `/report`, the queue and
connect window, and handing the panel's groups and ACEs to players. It ships with every release and talks to the
panel and the framework only through [te_bridge](bridge.md), so it runs on ESX, QBCore and Qbox. What the team does
with it is described in the user guide under [In-game menu](handbook/ic-menu.md).

te_staff is optional. The bridge, the panel and all its pages work without it. Without it there is no staff menu,
queue or connect window in the game, and nobody gets the panel's groups and ACEs. Routes the bridge hands to
te_staff answer `503` while it does not run, and **Test connection** says `te_staff: not installed`. Then also switch
off the modules *IC menu & FiveM rights*, *Queue* and *In-game reports* ([modules](modules.md)): they configure
te_staff and have no effect without it.

## Install

| Panel version | Where te_staff comes from |
|---|---|
| a release | the asset **`te_staff-<version>.zip`** on the [releases page](https://github.com/TopicElite/te-admin-panel/releases), with its `.sha256`. Take the one of the version your panel and te_bridge run: they belong together |
| before the first release, or a build from a checkout | the folder **`te_staff/`** of the repository, from the same checkout as the panel |

Unpack the archive next to `te_bridge` (it holds the folder `te_staff/` itself) and keep the folder name. te_staff
needs `ox_lib` and starts **after** te_bridge; `screenshot-basic` is optional and adds the screenshots to `/report`.

te_staff hands out the FiveM groups and ACEs from the panel with `add_principal`/`add_ace` and takes them away with
`remove_…`. A resource may run these commands only when allowed to, so `server.cfg` gets:

```cfg
ensure oxmysql
ensure ox_lib
ensure screenshot-basic   # optional
ensure te_bridge

add_ace resource.te_staff command.add_ace allow
add_ace resource.te_staff command.remove_ace allow
add_ace resource.te_staff command.add_principal allow
add_ace resource.te_staff command.remove_principal allow
ensure te_staff
```

Without these lines the console shows `Access denied for command add_principal`, and nobody gets their rights. A
group ACE saves nothing here: the resource would need a group of its own, and the group the same four permissions.
`command allow` for the whole resource is shorter, but lets it run any console command.

After a restart, **Test connection** on the server page ([servers](servers.md)) says `te_staff: running`.
`restart te_staff` (or `restart te_bridge`, which starts te_staff again) works while players are in the game: within
about ten seconds every admin with a loaded character has their menu rights again. Duty is off after the restart and
can be switched on again.

To update, replace the folder and keep your own `config/config.lua` ([settings](#settings)); it is not in the
archive.

### Bundle item

Refunds as a bundle (one item that holds the refunded items) need the item `te_bundle` in ox_inventory. The entry
is in `te_staff/install/items/ox_inventory.lua`; add it to `ox_inventory/data/items.lua` or create it on the items
page of the panel. Bundles work with ox_inventory only.

## Who can open the menu

The game finds a team member by the Discord identifier FiveM reports for the player, so Discord must run on the
player's computer while they join. The menu opens when that Discord account belongs to an active, not blocked team
member of the panel who has at least one IC permission, and the player is logged in with a character. The IC
permissions are set in the panel: IC groups and a member's own IC permissions, also per character
([permissions reference](handbook/permissions.md#ic-rights)). Members of the FiveM group named in the setting
`ic-menu.all-rights-group` ([configuration](configuration.md)) pass every check, also off duty.

| Key | Opens |
|---|---|
| `F9` | the **Quick Menu**, operated with the arrow keys |
| `Tab` in the Quick Menu, `/te_fullpanel` | the **full panel** with all areas (no default key: `F10` is taken by many admin menus such as esx_adminmenu; each player can bind one) |

Every player can change these keys in FiveM under **Settings → Key Bindings → FiveM**. All keys and commands:
[In-game menu → Keys and commands](handbook/ic-menu.md#keys).

Every command answers to its English name and, with `language = "de"`, to a German name as well: `/report`
(`/melden`), `/te_quickmenu` (`/te_schnellmenue`), `/te_fullpanel` (`/te_adminmenue`), `/te_duty_toggle`
(`/te_dienst`), `/te_noclip_toggle` (`/te_noclip`), `/te_toggle_playerids` (`/te_spielerids`), `te_pe_debug`
(`te_pe_diagnose`), and in the server console `resetqueue` (`warteschlange_leeren`) and `te_waveshield_watermark`
(`te_waveshield_wasserzeichen`). An ACE always names the English command (`command.resetqueue`), it covers both
spellings; key bindings stay on the English name. The commands of the team chats (`teamChats`, by default `/htc`,
`/tmc`, `/gdc`) are named by you and have only that spelling. The names follow the language at the start of
te_staff: after changing `language`, restart te_staff. Your own names go into the setting `commands`, keyed by the
English name (`commands = { report = "ticket" }`, per language `{ report = { de = "meldung" } }`, `false` = off);
see [Command names](bridge.md#command-names).

## Settings { #settings }

The settings with their defaults are in `te_staff/config/config.default.lua`. Do not change that file: put what you
change into `config/config.lua` next to it, same layout, only the lines that differ (te_bridge reads both, like its
own [settings](bridge.md#settings)). Lists such as `teamChats` or `dutyOutfits` replace the whole list.

| Setting | Default | Meaning |
|---|---|---|
| `language` | `"en"` | language of the menu and every message of te_staff: `de` or `en`. The former convar `te_staff_language` is ignored; a server.cfg that still sets it gets a warning at the start, remove the line |
| `discordInvite`, `unbanUrl`, `cardLogo` | empty | buttons and logo of the cards in the connect window; the texts come from the panel (Settings → Discord → Templates) |
| `queue.enabled`, `queue.maxConnecting` | `true`, `20` | queue while connecting; off = players connect directly |
| `fallbackMinAccountAgeDays` | `14` | minimum Discord account age while the panel gives no verdict (0 = no check) |
| `dutyOutfit`, `dutyOutfits`, `dutyEndsWhenOutfitLost`, `dutyFreezeNeeds` | off, empty, on, on | duty outfit and what duty changes |
| `commands` | empty | your own command names, keyed by the English name ([Command names](bridge.md#command-names)) |
| `teamChats`, `teamchatRetentionDays` | three chats, `7` | team chats of the menu and how long their messages are kept |
| `defaultGarage` | empty | garage of a vehicle added to the database from the menu |
| `customPeds` | empty | your own ped models for the ped spawner |
| `updateNoticeAce` | `"command"` | players with this ACE get one notice when they join if te_ resources have newer releases ([Updates](bridge.md#updates)); `command` is the ACE of the usual admin group (`add_ace group.admin command allow`), `false` = no notice |

`config.default.lua` explains each setting in a comment. Only secrets such as webhook URLs stay convars.
