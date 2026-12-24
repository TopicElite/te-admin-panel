# HUD and radio

Two stand-alone game resources from the [te-scripts](scripts.md) repository. They need no panel module and talk to the framework and the
voice script only through [te_bridge](bridge.md), so they run on ESX, QBCore and Qbox:

| Resource | What it does | Tables |
|---|---|---|
| **te_hud** | HUD: status, vehicle, voice, money and location displays every player can move and colour, messages, announcements, help text, progress bars, timers, dialogs (input, confirmation, skill check, list menu), a radial menu and skill games; a React NUI | none (player layouts in the client's KVP) |
| **te_radio** | radio: a window with four channels received at the same time, secured frequency ranges per faction, frequencies a faction locks for itself until the next restart, short-wave radio within a radius, saved frequencies, radio name, an animation while talking | `te_radio_profiles` |

Each folder has a `README.md` with the full description, exports and settings
([te_hud](https://github.com/TopicElite/te-scripts/blob/main/te_hud/README.md),
[te_radio](https://github.com/TopicElite/te-scripts/blob/main/te_radio/README.md)). Both run on their own; when te_radio
runs, te_hud's radial menu has an entry that opens it.

## Install

Unpack `te_hud-<version>.zip` and `te_radio-<version>.zip` from their [releases in te-scripts](scripts.md#install)
next to `te_bridge`, the same way as [te_bridge](bridge.md#get-te_bridge), and start the ones you
want after it (te_radio also after the voice script):

```cfg
ensure oxmysql
ensure te_bridge
ensure te_hud
ensure te_radio
```

Settings: copy the lines you change from `config.default.lua` (te_hud: `config/config.default.lua`) into a
`config.lua` next to it; te_bridge reads and merges it (tables key by key, a list replaces the default list as a
whole). Never change `config.default.lua` itself, every update replaces it; your `config.lua` is not part of the
release. Texts come in English and German (te_hud `Locale`, te_radio `locale`: `en` or `de`).

## te_hud

te_hud is a built-in provider of te_bridge for the areas `hud`, `notify`, `announce`, `textui`, `progress`, `input`,
`skillcheck`, `menu` and `minigame` (priority before ox_lib). As soon as it runs, every script that uses these
areas of te_bridge draws in te_hud, with no setting. To keep another script for an area, name it in the te_bridge
settings ([te_bridge → Settings](bridge.md#settings)).

It reads from te_bridge: character and job, money (the server asks every 2 seconds), hunger and thirst, and the
voice state (area `voice`). Displays the server has no data for go into `Disabled`; they are then neither drawn nor
offered in the settings window. Optional:

- **Postal codes**: `Postals` points to a JSON list `[{ "code", "x", "y" }]` in another resource (e.g. a
  nearest-postal resource). Without it the display stays empty.
- **Logo**: `Logo` and `FadeLogo` take a file of the resource (put it into `html/` and list it in `fxmanifest.lua`)
  or an address; empty = no logo.
- **Date and time**: `Date = { format, time }` sets the date display, the clock and the times in the chat for every
  player. `auto` (default) follows `Locale`: `de` 22.12.2026, `en` 2026-12-22, `en-US` 12/22/2026 with a 12-hour clock.
  Or fixed: `iso`, `eu`, `us`, `24h`, `12h`, or an own pattern such as `DD/MM/YYYY` or `HH.mm` (all placeholders in
  `config/config.default.lua`). Saved layouts stay as they are.
- **Status from other scripts**: `StatusBags` maps state bags of the player (e.g. `alcohol`) to a display.
- **Status while down**: health, hunger and the other status values are hidden while the player lies on the ground, so
  the countdown of the medical script stays readable; `HideStatusWhenDown = false` keeps them.
- **Streamer mode**: `StreamerEvents` are local events sent when a player switches it, for music or TV scripts.
- **Another HUD next to it**: when a resource from `ForeignHuds` runs (default `qb-hud`, `qbx_hud`, `esx_hud`,
  `ps-hud`), te_hud leaves the minimap alone (on/off, shape, position, GTA bars) and the server console warns once;
  two HUDs switching the radar make it flicker. What that HUD
  draws stays on screen over or under te_hud: the large `+ 500` in GTA lettering on a money change is `qb-hud`, not the
  game. So run only one HUD. Add the name of another HUD to the list.
- **GTA's own money display**, which some scripts switch on, is hidden while te_hud shows money. Not next to another
  HUD from `ForeignHuds`, and not with both `cash` and `bank` in `Disabled`.
- **Default places**: every built-in layout keeps the top left free, where the cfx `chat` and most other chats have
  their window; clock, date and messages sit at the top right. A layout a player has saved stays as it is: pick a
  base layout again or press reset in the settings window to get the new places.
- **Chat**: te_hud brings a chat in the HUD look that replaces the cfx `chat` resource (`Chat` in the config). It
  answers to the same events (`chat:addMessage`, `chat:addSuggestion(s)`, `chat:removeSuggestion`,
  `chat:addTemplate`, `chat:clear`, `chatMessage`) and fires the server event `chatMessage`, so scripts need no
  change. Command suggestions other scripts sent earlier are still there after a restart of te_hud. With `enabled = 'auto'` it runs only while no chat from `Chat.foreign` (default `chat`, okokChat and
  others) is started: remove `ensure chat` from `server.cfg` to use it. Players move the window and
  set its size (width and height by dragging the corner, scale) in the settings window and choose whether the lines fade out. Optional: timestamps, proximity radius, name tags by ACE,
  `/me` `/do` `/ooc`, join/leave lines (`joins`, off by default), spam guard. A resource with `dependency 'chat'` in its manifest: remove that
  line, or uncomment `provide 'chat'` in te_hud's `fxmanifest.lua` if te_hud's chat always runs (details in
  `te_hud/README.md`, section Chat).

**Presets and default look**: one list of presets. te_hud ships `classic`, `strip`, `edge`, `round` and `minimal`
(default `strip`); `Presets` in `config/config.lua` holds only the server's difference: an entry with a shipped id
changes it (label and/or layout), `{ id, hidden = true }` hides it, a new id adds a preset. Remove the entry and the
shipped preset is back, so updates of te_hud still reach every preset a server never changed. `Default` is
`{ use = '<id>' }` (or a layout); a default naming a hidden or missing preset falls back to `strip`, else the first
preset. Admins with the ACE `PresetAce` (default `te_hud.presets`, checked again each time the settings window opens) change the same list in game: save changes,
rename, save as new, set as default, reset and delete (both ask first; deleting the default asks for the new one; the
last preset stays). That change goes into the te_bridge [config channel](bridge-api.md#config-channel) (block
`te_hud/layouts`) when the server uses it (`PresetStore`: `auto`, `channel`, `file`); otherwise it applies until the
restart and the editor and the server console show the lines to paste into `config.lua`. The channel lies over the
file the same way, and its default wins. All of it works without the admin panel; with the panel the block shows on
**FiveM config → Live configuration** as a block "without module": edit it as JSON, take a tested revision to live,
roll back, and see every revision saved in game with the admin who saved it. Existing `config.lua` files and channel
revisions load unchanged.
A player's saved layout is their own copy: it stays when its preset changes later, is hidden or deleted; players
who never saved one follow the default. Earlier ids (`bisher`, `leiste`, `kante`, `rund`) and ids such as
`kante_server` keep loading. The settings window and its texts follow `Locale` (`en` or `de`).

The editor is also an admin tool of te_bridge (area `admin`, [Admin tools](bridge-api.md#admin-tools)): *HUD presets*
in the hub `/teadmin` and, while te_staff runs, an item of its bottom bar; it opens the settings window (the menu closes
for it, because the editor needs the view of the HUD). `PresetAce` always
counts; `PresetStaffRight` (default `false`) lets a te_staff right count as well while te_staff runs (an IC right, or
`'*'` for the panel's group with all IC rights). te_hud does not need te_staff.

Commands (`Commands`): `/hud`, `/cinema`, `/hudmenu` (settings window), `/streamermode`; with `Locale = 'de'` the
German names `/kino`, `/hudmenue`, `/streamermodus` work as well (the English name always does). The radial menu opens with
`Z` by default; players change the key in the FiveM key bindings.

The web UI is prebuilt in `html/`. Only to change it: `web/` holds the React + Vite source (`npm ci`,
`npm run build`).

## te_radio

| Needs | Why |
|---|---|
| a voice script with a radio device in te_bridge's area `voice` (built in: `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip`) | channels, secured frequencies, talking; what each voice script can do: [voice scripts](bridge-api.md#voice) |
| an inventory with the radio item (`itemName`, default `radio`) | without the item no channel can be joined (`requireItem = false` switches that off) |
| oxmysql | table `te_radio_profiles` (radio name, saved frequencies, animation per character), created at the first start |

Factions are a **list** `groups`: each entry has the job names that belong to it, the parts of `securedRange` it
may use and whether it has the short-wave radio. Frequencies are text (`"911.0"`) with up to three decimals; `123.40`
and `123.4` are the same one. A secured or locked frequency is only for its faction: others cannot join, and whoever is
on it when it gets locked leaves it. mumble-voip has no protection of its own, there only te_radio itself refuses.

The radio opens with `/radiomenu` or by using the item (`itemName`, default `radio`): te_radio makes it usable itself on
ESX, QBCore and Qbox, with and without ox_inventory. Stop other radio scripts that use the same item. Commands (`commands`): `/radio [channel] [frequency]`, `/radiomenu`, `/radioui` (arrange the
windows), `/radiofocus`, `/shortwave`, `/radioblock`, `/radiounblock`, `/radiolist`; with `locale = "de"` also `/funk`,
`/funkmenue`, `/funkui`, `/funkfokus`, `/kurzwelle`, `/funksperre`, `/funkfreigabe`, `/funkliste`. The short-wave key has no
default; players set it in the FiveM key bindings.

Other scripts may set the player state bags `radioName` (name shown to listeners) and `radioDeadZone` (no
reception, e.g. in a tunnel). Server export `forceLeave(playerId)`, client export `leaveAllChannels()`.

The radio keeps its device look (the case image); accent, font, corners, glow, motion and surfaces inside it follow
the in-game UI theme of te_bridge (panel tab "Game UI", otherwise `Config.ui` of te_bridge), like the other TE
scripts. The channel colours stay in `colours` of the te_radio config.

## Third-party parts

te_hud bundles fonts under the SIL Open Font License 1.1 and React (MIT) in its built UI; the license texts lie next
to the files, the full list is in
[`THIRD_PARTY_NOTICES.md`](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md) in the root of
te-scripts. The radio case image of
te_radio is the project's own.
