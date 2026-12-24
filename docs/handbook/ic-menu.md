# IC menu

The IC menu is the FiveM resource `te_staff`: a tool you open directly in the game. With it you heal
players, teleport, issue sanctions or clean up an area without leaving the game. What you see in it
depends on your IC permissions (see the [permissions reference](permissions.md#ic-rights)); areas and
buttons you have no permission for are not shown at all.

!!! note "Language"
    The in-game menu speaks German or English, as the server's operator sets it for te_staff (setting
    `language`). Single labels in the menu may differ slightly from this page.

## Overview { #overview }

### Opening the menu { #open }

There are two views:

| Key | Opens |
|---|---|
| `F9` | the **Quick Menu**: the small list at the edge of the screen, operated with the arrow keys only |
| no default key (bind one yourself) | the **full panel** with all areas; also with the command `/te_fullpanel` |
| `Tab` (in the Quick Menu) | switches from the Quick Menu to the full panel |

The menu only opens when you are logged in with a character, your team account in the panel is
active and not blocked, and you have at least one IC permission. Otherwise you get a message that you have
no permission.

### Keys and commands { #keys }

All keys can be changed in FiveM under **Settings → Key Bindings → FiveM**, where they are listed under the name
in the column "Key binding". Each also has a command you can type in the chat (`/command`) or in the FiveM
console (`F8`, without `/`). The English name always works; with the language `de` the German name in brackets
works as well. Key bindings stay on the English name, so a changed language keeps your keys:

| Command | Default key | Key binding | Effect |
|---|---|---|---|
| `/te_quickmenu` (de `/te_schnellmenue`) | `F9` | Open/close the quick menu | Quick Menu open/closed |
| `/te_fullpanel` (de `/te_adminmenue`) | none | Open/close the full admin menu | full panel open/closed |
| `/te_duty_toggle` (de `/te_dienst`) | none | Admin duty on/off | duty on/off; works only after you have opened the menu once |
| `/te_noclip_toggle` (de `/te_noclip`) | none | NoClip on/off | NoClip on/off |
| `/te_noclip_exit` | `Backspace` | Leave NoClip | ends NoClip, does nothing otherwise |
| `/te_toggle_playerids` (de `/te_spielerids`) | none | Player IDs on/off | name tags with server ID on/off |
| `/te_stopSpectate` | `Backspace` | Stop spectating | ends spectating |

The default keys are chosen not to collide with FiveM itself (`F8` opens the console) or common scripts (`F7`
esx_billing, `F1`–`F6` job and radial menus, `F11` pma-voice). The full panel deliberately has no default key:
`F10` and its neighbours are taken by many admin menus (esx_adminmenu among them); bind a free key for it in the
key settings if you want one. If a script on your server uses the same key,
both open; then rebind one of them in the key settings. A changed default key only applies to players who
never had the key bound.


### Panel layout { #layout }

Top left shows the wordmark with your rank (name and colour of your IC group), top right the duty
switch and **Close**. Below is the work area, at the very bottom the bar with the areas. You only see
the areas you have a permission for:

| Area | Visible with |
|---|---|
| **Vehicles** | `canGivevehicle` |
| **Players** | always |
| **Items** | `canGiveitem` |
| **Staff Center** | always |
| **Team Chat** | one of the three chat permissions |
| **Dev Tools** | `canShowcoords`, `canDevlaser`, `canCopyvector` or `canCopyheading` |
| **Jobs** | `canEditjobs` (or the ACE of te_jobs) |
| **World** | `canEditworld` (or the ACE of te_world) |
| **Settings** | always |

The panel opens where you left it; the first time in the Staff Center. Colours, corners and
light/dark are taken from your panel profile (**Design and language**).

### Messages and displays in the game { #notifications }

Feedback on an action appears at the bottom of the menu while the panel or Quick Menu is open.
Anything that arrives while the menu is closed is shown by the server's HUD: errors from
shortcuts (such as "you must be on duty"), private messages, new team chat messages, items and
bundles received, and announcements.

Godmode, super jump and the coordinates appear as small HUD displays while they are on; you can move
them in the HUD menu. If the HUD is not running, messages and displays are missing, but the menu
itself keeps working.

`te_staff` keeps its own overlays for the **warning** with reason and countdown, the key overview in
NoClip and the data sheet of the dev laser.

### Keyboard control { #keyboard }

The panel can be used entirely without a mouse:

- `Tab` moves to the next control, `Shift` + `Tab` back. The current control has a visible frame.
- `Enter` or `Space` triggers it.
- In the bottom area bar the **arrow keys** switch the area, `Home` and `End` jump to the first or
  last. The same applies to the tabs in the team chat.
- `Esc` first closes an open dialog, then the panel.

### When something does not load { #loading }

Balances, vehicle lists, message history, the item catalogue and the Staff Center are loaded when you
open them. If that fails, the cause is shown in place together with a **Try again** button.

!!! note "Empty is not the same as broken"
    "No vehicles found" or an empty inventory are reliable statements about the player. If an error
    message is shown instead, the panel knows nothing: do not rely on what you see, reload.

### Your actions are recorded { #recorded }

Every action you take in the menu, every admin command, the dev tools and every change in the job and world
editors is stored in the panel with time, character and target, and may also be posted to a Discord channel of
your team. Administrators decide how long the entries are kept.

## Duty { #duty data-rights="ic:canDuty" }

The duty status shows whether you are currently on team duty. Whether your IC permissions only work on
duty is decided by your IC group (duty requirement).

### Switching duty on and off { #duty-toggle }

1. Open the full panel (`Tab` in the Quick Menu, `/te_fullpanel` or your own key).
2. Click the switch at the top right. It shows **Duty on** (filled dot, highlighted) or **Duty off**
   (open dot). Alternatively: the **Duty** entry in the Quick Menu or its own shortcut.
3. You get a confirmation. If duty clothing is set up, your outfit changes automatically; switching
   off gives you your previous outfit back. On most servers, taking the duty clothing off (another
   outfit, a clothing shop) ends duty by itself; the server owner decides that.

What else switches on with duty (NoClip, godmode, super jump, invisible, player IDs) is set under
[Settings](#settings).

### Duty requirement { #duty-required }

- In an IC group **with duty requirement** all IC permissions only work on duty. Off duty, only team chat,
  private messages and the duty switch itself work.
- Whoever has the **duty exemption** (`dutyExempt`) can use all permissions off duty too.
- Members of the **FiveM group with all IC permissions** (if the server owner set one, e.g. `superadmin`) can
  use every IC action, also off duty.
- If you are just playing or watching, stay off duty.

### What else happens on duty { #duty-effects }

- **Hidden in GPS:** If the server uses the GPS script with channels, others cannot see you in any GPS channel while you
  are on duty or in NoClip, not even your faction. After duty off you reappear within a few seconds.
- **Hunger and thirst** do not drop while you are on duty, if the server set this up (default).
- **Duty time:** Your time on duty is recorded automatically as **duty mode** and shows up in the
  support activity. Duty on starts the clock, duty off or disconnecting stops it. Immigration duty
  is recorded separately.

## The player list { #player-list }

The **Players** area shows all connected players: the list on the left, the data sheet of the
selected player on the right. Above the list you see how many entries are visible and how many
players are online.

### Search and filter { #search }

The search field searches character name, FiveM name, server ID, Discord and license at the same
time. The cross clears the search.

If you click a job in the [Staff Center](#staff-center), the panel jumps to the player list and shows
only that job's players. The filter appears as a badge above the list and disappears when clicked.

### List or tiles { #view-mode }

The player list comes as a narrow **list** (many players at once) or as **tiles** (more room per
player). Switch it in the settings under **Display mode**.

### What a row shows { #row }

You choose which details appear in the settings:

| Detail | Meaning |
|---|---|
| Server ID and name | always; the character name, optionally the FiveM name as a second line |
| Job / crime faction | job and, if any, the criminal faction |
| Health | health in percent, plus the downed state ("downed", "unconscious", "cardiac arrest", "dead") if the server's EMS script provides it |
| Armour | body armour in percent |
| Vehicle status | vehicle icon, highlighted while the player sits in a vehicle |
| Distance | distance between you and the player, see below |
| Ping | always; a permanently high value explains some stutter that looks like cheating |
| Health bar | narrow bar at the bottom edge, changes colour at low health |

Health, armour, state and distance are refreshed every four seconds while the panel is open and at
least one of these details is switched on.

### Distance to players { #distance }

In the list the distance is on the right of the status line, on tiles at the top right. Up to 999
metres it is shown in metres, beyond that in kilometres with one decimal.

- **Calculated without height difference.** Someone one floor above you is two metres away, not
  twenty. Interiors are far below the map in the game; with height, someone in the same building
  would otherwise be kilometres away.
- **The value is a few seconds old** (four-second cycle). Good enough for "is he near me?", not for a
  pursuit.
- **Your own row shows 0 m**, so you can find it.
- **If nothing is shown, there is no value.** The panel does not make up a number.

## Player actions { #player-actions data-rights="ic:canRevive ic:canHeal ic:canFreeze ic:canGoto ic:canBring ic:canSpectate ic:canSetdimension ic:canTrollvisual ic:canTrollphysical ic:canTrollcontrol ic:canKill ic:canKick ic:canWarn ic:canBan ic:canArmor ic:canGastank ic:canSendpm ic:canMarkplayer ic:canClothing ic:canOpeninventory ic:canClearinventory ic:canGiveitem ic:canDeleteitem ic:canChangejob ic:canGiveped ic:canGivevehicle ic:canGivevehicledb ic:canRepairvehicle" }

When you click a player, the data sheet appears on the right: character name, FiveM name and the
identifiers (server ID, License, License2, Discord, Steam, XBL, Live), each with a copy button. Below
are the tabs **Actions**, **Money**, **Vehicles** and **Troll**, each only with the matching permission.

The **Actions** tab sorts the tiles into groups. The colour shows the effect: green gives something,
blue moves, violet changes, ochre restricts, rust punishes or takes away.

!!! warning "Ground rule for player actions"
    Clearing inventories, changing money or handing out vehicles directly affect the game. Use them
    only with a clear reason (bug, support case, rule violation) and, if in doubt, note it in the
    team.

### General { #actions-general data-rights="ic:canGoto ic:canBring ic:canSpectate ic:canSetdimension ic:canMarkplayer ic:canSendpm ic:canClothing ic:canFreeze ic:canGiveped" }

| Tile | What it does | Permission |
|---|---|---|
| **Go to player** | teleports you to the player | `canGoto` |
| **Bring** | brings the player to you; only with good reason | `canBring` |
| **Send back** | returns a brought player to where they stood before; belongs at the end of every talk | `canBring` |
| **Spectate** | watches the player invisibly; see below | `canSpectate` |
| **Dimension** | moves the player to another dimension; see below | `canSetdimension` |
| **Mark** / **Unmark** | puts a marker on the player so you can keep an eye on them | `canMarkplayer` |
| **Message** | private message only the player sees | `canSendpm` |
| **Give clothing menu** | opens the player's clothing menu | `canClothing` |
| **Freeze** / **Release** | locks or frees the player's movement | `canFreeze` |
| **Set ped** | searchable overview of all character models with preview; changes the player's appearance | `canGiveped` |

**Spectate:** The panel closes and you watch from the camera perspective. If the server's voice script
can do it (yaca-voice), you hear what the player hears nearby, including a speakerphone call; radio and
normal phone calls are not included, and you are muted meanwhile. With another voice script a message
tells you when you cannot listen from the player or cannot be muted (SaltyChat, mumble-voip): people near
the spot below the player may then hear you. End it with `Backspace`; it also ends when the player
leaves the server.

**Dimension:** Players in different dimensions cannot see or hear each other. Enter a number from 0
to 65535, **0 is the normal game world**. The input dialog shows the current dimension, and the tile
shows it whenever it is not 0. If the player is driving, the vehicle moves along; passengers stay
behind. Also available in the Quick Menu under the player actions.

!!! warning "Reset the dimension"
    Nobody comes back on their own. Until you enter 0 again (or the player reconnects), they have
    vanished for everyone else. Do not move players who are in a flat or in character creation:
    those scripts manage their dimensions themselves.

### Player status { #actions-status data-rights="ic:canRevive ic:canHeal ic:canArmor ic:canKill" }

| Tile | What it does | Permission |
|---|---|---|
| **Revive** | revives an unconscious or dead player, for example after a bug death | `canRevive` |
| **Heal** | restores health | `canHeal` |
| **Armour** | gives full body armour | `canArmor` |
| **Kill** | kills the player instantly; only in exceptional situations and after agreement | `canKill` |

### Troll { #troll data-rights="ic:canTrollvisual ic:canTrollphysical ic:canTrollcontrol" }

The **Troll** tab in the data sheet and the **Troll** page in the Quick Menu. Each group has its own
permission:

| Group | Effects | Permission |
|---|---|---|
| **Visual** | screen effects only the player sees: drunk vision, drug trip, earthquake, blackout, radar off, own character gone, NPCs swarming around | `canTrollvisual` |
| **Physical** | slap, stumble, spin, launch in three strengths (the landing does not hurt); on vehicles kick, hop, engine off, doors open, eject | `canTrollphysical` |
| **Control** | block or invert movement, invert steering, no sprint and jump, no shooting, block exiting, drunk driving, black ice | `canTrollcontrol` |

- **Everything ends by itself.** Every effect has a maximum duration. In the tab you stop a single
  effect with **Stop** or all of them with **End all effects**.
- **At most three effects at a time** per player.
- **Team members on duty are protected.** You can troll yourself to try things out.
- **Every action is logged**, with start, stop and expiry.
- In the Quick Menu main menu, **Troll** switches between slap and vehicle kick with `←` / `→`. Both
  hit the nearest player or the vehicle in front of you without a selection (permission
  `canTrollphysical`).

### Sanctions { #actions-sanctions data-rights="ic:canKick ic:canWarn ic:canBan" }

| Tile | What it does | Permission |
|---|---|---|
| **Kick** | disconnects the player with a reason; they can reconnect | `canKick` |
| **Warn** | issues a warning; in the dialog you choose **Verbal warning** and **Inform player** | `canWarn` |
| **Ban** | bans the player with a mandatory reason and disconnects them immediately; with a duration in minutes it becomes a temporary ban, without one a permanent ban | `canBan` |

- **Inform player** on a warning: the player gets it on screen for 20 seconds, with the reason and
  your name, plus a message in the game and on Discord. Without the tick the warning is only
  recorded.
- Warnings and bans from the IC menu end up in the player's file in the panel (see
  [Sanctions](sanctions.md)).
- When a temporary ban kicks the player, the reason names when the ban ends (date and time in the system
  time zone) and the time left. If the banned player tries to connect again, the connect window shows a card
  with reason and time left; an admin sets the texts of kick and card under
  [Discord templates → in-game texts](administration.md#discord-templates).

- **Duration of a ban:** leave the field empty for a permanent ban, or enter minutes (at most ten
  years) for a temporary ban; it shows up as a temp ban in the player's file.

### Job and faction ban { #actions-job data-rights="ic:canChangejob" }

The tiles are in the group **ESX**.

- **Change job** opens a picker: search the job on the left (label or internal name), choose the
  grade with salary on the right, then **Set job**. The player's jobs are listed at the top, marked
  "active". The job is set through the framework (ESX, QBCore or Qbox).
- **Set faction ban** bans the character from the faction job types (by default State and Illegal)
  for 1 to 365 days (default 5); types and durations are game rules of `te_jobs`. While a ban is
  active, the tile reads **Lift faction ban** and shows until when it runs (UTC). Without `te_jobs`
  or with faction bans switched off there is no tile.

### Inventory { #actions-inventory data-rights="ic:canOpeninventory ic:canClearinventory ic:canGiveitem ic:canDeleteitem" }

| Tile | What it does | Permission |
|---|---|---|
| **ox_inv view** | opens the player's real game inventory; the panel closes | `canOpeninventory` |
| **Inv. in panel** | shows the contents with image, label and count in the panel; clicking an item removes it (with `canDeleteitem`) | `canOpeninventory` |
| **Give item** | item picker with search and images, then the amount; for support cases only | `canGiveitem` |
| **Remove item** | first shows what the player owns; the amount is capped at what is there | `canDeleteitem` |
| **Clear inv.** | removes every item; to confirm, type `ja` | `canClearinventory` |

**ox_inv view** only appears when the server uses ox_inventory. Giving, removing and clearing items and
**Inv. in panel** work with ox_inventory, qb-inventory, qs-inventory and the inventory of ESX; bundles need ox_inventory.

### Vehicles { #actions-vehicles data-rights="ic:canGivevehicle ic:canGivevehicledb ic:canRepairvehicle ic:canGastank" }

| Tile | What it does | Permission |
|---|---|---|
| **Temp. spawn** | spawns a vehicle for the player, only until the restart, not saved | `canGivevehicle` |
| **Add to database** | adds a vehicle to the player permanently; it then stands in their garage | `canGivevehicledb` |
| **Repair** | repairs the vehicle the player sits in | `canRepairvehicle` |
| **Fill tank** | fills the tank of the current vehicle | `canGastank` |

**Add to database** asks for the spawn name, the vehicle type (car, boat, aircraft) and the garage.
Display name and plate are optional; if empty, the server assigns them, and an entered plate that
already exists is reported instead of replaced. With a garage script, only public garages that
match the vehicle type are offered; without a choice the vehicle goes to the default garage.
Without a garage script there is a free field that suggests the garage names already in the
database; left empty, the framework's default garage applies.

## Money { #money data-rights="ic:canChangemoney" }

The **Money** tab shows three accounts: **Cash**, **Bank** and **Black Money**, each with its current
balance and a field for the amount. Each account has **+ Add**, **- Remove** and **= Set**. "Set"
replaces the balance with the amount, it does not add. A dash instead of a number means the balance
could not be read. **Black Money** only appears where the framework has that account (ESX; not QBCore
or Qbox).

!!! warning "Money is traceable"
    Every change is logged. Change money only after a support case and note the reason in the
    ticket.

## The player's vehicles { #player-vehicles data-rights="ic:canGivevehicle ic:canGivevehicledb ic:canStorevehicle ic:canDeletevehicledb" }

The **Vehicles** tab lists all vehicles of the character with plate, model and location; the search
field filters by plate or model. The location is **Stored**, **Impounded** or the place where the
vehicle was last seen (otherwise **Out**).

| Button | What it does | Permission |
|---|---|---|
| **Store** | parks the vehicle back in the garage; only for vehicles that are not stored | `canStorevehicle` |
| **Waypoint** | sets a waypoint to the last known position; only for vehicles that are out | — |
| **Teleport** | takes you straight to the vehicle that is out | `canVehicleteleport` |
| **Delete** | deletes the vehicle permanently from the database and removes it from the world; you confirm by typing the plate | `canDeletevehicledb` |

## Giving items { #items data-rights="ic:canGiveitem" }

The **Items** area hands out several items at once, also to many players.

1. Click items in the catalogue on the left (search by label and name). A second click removes an
   item again. Set an amount per item, at most 20 different items.
2. Choose the **Recipients**: **Myself**, **Selected players**, **All players** (only after typing the
   confirmation `ja`) or **Nearby** (1 to 300 m around you, only in your dimension, not counting
   yourself).
3. Choose the **Mode**: **Single** puts each item into the inventory, **As bundle** gives each
   recipient one bundle item that they open themselves.
4. Start. Each recipient gets a line with the result, for example offline, no slot or too heavy;
   then a summary.

The recipient gets a message. Every run is logged. If a running hand-out stops responding, do not
simply start again: part of it may already have been given.

## Vehicles (vehicle spawner) { #vehicle-spawner data-rights="ic:canGivevehicle" }

In the **Vehicles** area you spawn a vehicle for yourself. Categories and the list are on the left,
actions for the vehicle you are sitting in on the right.

### Finding and spawning a vehicle { #spawn }

- The categories are above the list. **All** removes the restriction, **Import** shows the vehicles
  that do not come from the base game.
- The search field filters by model name.
- The star on each row marks a vehicle as a favourite; the star category shows exactly those.
  Favourites survive a restart.
- A click selects the vehicle, the wide button at the bottom spawns it. If it says **Select vehicle**,
  nothing is selected yet.
- If you sit in a vehicle while spawning, it is replaced. If you stand next to it on foot, it stays.

### Actions on your own vehicle { #own-vehicle }

| Card | What it does |
|---|---|
| **Change colour** | primary and secondary colour from colour fields or presets, then **Apply** |
| **Full tune** | sets every upgrade to the highest level |
| **Repair** | fixes all damage (also needs `canRepairvehicle`) |
| **Fill tank** | fills to 100 % (also needs `canGastank`) |
| **Delete vehicle** | removes the vehicle from the world, including a garage vehicle, without the owner losing it (also needs `canDeletevehicle`) |

!!! warning "Spawned vehicles belong to nobody"
    They are for testing and disappear at the latest at the restart. Do not leave them standing in
    the city; remove them with **Delete vehicle**.

## Staff Center { #staff-center }

The overview page. At the top three numbers: **Players online**, **Admins online** and **On duty**.
**Refresh** reloads everything.

### Factions & companies { #staff-center-jobs }

All jobs from the jobs script, split into **State**, **Companies** and **Crime**, with the number of players
online per job; occupied jobs are on top. New or renamed jobs appear by themselves. Clicking a job
filters the player list to its players. Without a jobs script on the server, all jobs of the framework
appear here in one group **Jobs**. If the jobs script runs but returns nothing, a hint appears here.

### Server actions { #server-actions data-rights="ic:canAnnouncement ic:canKickall ic:canCleararea ic:canClearvehicles ic:canReviveall ic:canHealall ic:canArmorall ic:canGastankall" }

These actions affect the whole server or everything within a radius around you.

| Tile | What it does | Permission |
|---|---|---|
| **Announcement** | shows a message to every player; display time 5 to 30 seconds | `canAnnouncement` |
| **Job announcement** | the same, only for one job | `canAnnouncement` |
| **Revive all** / **Revive area** | revives every unconscious player, server-wide or within the given radius | `canReviveall` |
| **Heal all** / **Heal area** | heals every player or within the radius | `canHealall` |
| **Armour (all)** / **Armour area** | full body armour for everyone or within the radius | `canArmorall` |
| **Fill all tanks** | fills the tank of every vehicle | `canGastankall` |
| **Clear area** | removes objects lying around you, radius 5 to 50 m | `canCleararea` |
| **Remove vehicles** | removes ownerless vehicles around you, radius 5 to 50 m | `canClearvehicles` |
| **Kick all** | disconnects every player | `canKickall` |

!!! tip "Area first, then all"
    After a pile-up at a crossing the area variant is almost always enough. Healing server-wide also
    interferes in situations you know nothing about.

!!! danger "Kick all"
    Disconnects every player at once. The panel therefore makes you type `kickall` by hand and then
    asks for a reason. Only in real emergencies or after explicit agreement.

### Online admins { #online-admins }

At the bottom are all admins who are online, with rank and the badge **DUTY** or **OFF**. Before any
larger action you see who else is around.

## Team chat { #team-chat data-rights="ic:canHighTeamChat ic:canTeamChat ic:canGuideChat" }

The internal text channel in the game. Depending on your permissions you see one tab per chat. By default
there are three: **High Team Chat** (`canHighTeamChat`), **Team Chat** (`canTeamChat`) and **Guide Chat**
(`canGuideChat`); the server owner can rename them, switch them off or add chats that share one of
these permissions. Each chat also has a command (by default `/htc`, `/tmc`, `/gdc` followed by the text);
the owner names these commands, so they have only that one spelling in every language.
How long messages are kept is shown above the messages (by default 7 days). Team chat also works off duty.

- A message holds up to 500 characters.
- `@` followed by a name suggests matching players and inserts them as a mention. Clicking a mention
  in the chat takes you to that player in the player list.
- The arrow on a message replies to it; above the input field you then see what you are replying
  to. The cross discards the reply.
- The input field is only cleared once sending is confirmed. If something goes wrong, your text stays
  and **Send again** offers a second attempt.

Whether a new message notifies you while the panel is closed is set in the [settings](#settings).

## Dev tools { #dev-tools data-rights="ic:canShowcoords ic:canDevlaser ic:canCopyvector ic:canCopyheading" }

Tools for measuring the map, finding objects and technical investigations. Switchable tiles show
their state as **(ON)** or **(OFF)**.

| Tile | What it does | Permission |
|---|---|---|
| **Coordinates** | shows your position (X, Y, Z, heading) permanently in the HUD | `canShowcoords` |
| **Dev laser** | data sheet for the targeted object: type, model, IDs, owner, health, position, rotation, velocity | `canDevlaser` |
| **Copy Vector3** | puts your position into the clipboard as `vector3(x, y, z)` | `canCopyvector` |
| **Copy Vector4** | the same with heading, `vector4(x, y, z, hdg)` | `canCopyvector` |
| **Copy heading** | copies only the heading | `canCopyheading` |
| **Prop editor** | aligns an object to a body point, see below | `canDevlaser` |

Keys with the dev laser: `G` copies the coordinates of the targeted object, `H` deletes it, `L` sends
the details to a Discord channel if the operator has set that up. The "copied" message only appears
when the text really is in the clipboard, otherwise "copy failed".

!!! note "Performance"
    Permanent overlays and the laser are only visible to you, but cost attention and performance.
    Switch them off as soon as you no longer need them.

### Prop editor { #prop-editor data-rights="ic:canDevlaser" }

The prop editor attaches an object to a body point (bone) of your character; you move and rotate it
until it fits. The finished expression to copy is shown at the bottom of the window. The badge at the
top right shows the mode:

- **NUDGE**: you move with the keyboard, the game stays playable.
- **EINGABE** (input): you type values directly and choose model, body point and step size. `Home`
  switches mode, **Fertig** (done) takes you back.

| Key (NUDGE) | Effect |
|---|---|
| `W` `A` `S` `D` | move on the plane |
| `Q` / `E` | move up and down |
| `Space` | switch between moving and rotating |
| Mouse wheel | change the step size |
| `Shift` / `Alt` | coarser or finer step |
| `Page Up` / `Page Down` | change the body point |
| `Insert` | copy the values |
| `Delete` | reset |
| `End` | quit |

## Quick Menu { #quick-menu }

The small list you open with `F9`: for a quick action in between, without a mouse and without a
window covering half the screen.

### Controls { #quick-menu-keys }

- `↑` / `↓` select the entry.
- `←` / `→` cycle through the options of an entry (for example NoClip / godmode / super jump /
  invisible).
- `Enter` triggers, `Backspace` goes back one level and finally closes the menu.
- `Tab` switches to the full panel.

Above the list you see where you are. If you selected someone under **Players**, their name is in the
header so you know whom an action hits.

### What the Quick Menu contains { #quick-menu-items }

Each entry only appears with the matching permission.

| Entry | Options | Permission |
|---|---|---|
| **Player mode** | NoClip, godmode, super jump, invisible; the active one is highlighted | `canNoclip`, `canGodmode`, `canSuperjump`, `canInvisible` |
| **Teleport** | waypoint, coordinates, back (to the previous position); copying the position | `canTeleport`; copying `canCopyvector` |
| **Vehicle** | spawn, repair, delete | `canGivevehicle`, `canRepairvehicle`, `canDeletevehicle` |
| **Heal** | heal or revive, for yourself | `canHeal`, `canRevive` |
| **Player IDs** | name tags above the heads of nearby players; what they show is set in the settings | `canPlayerids` |
| **Duty** | duty on/off with ON/OFF badge | `canDuty` |
| **Give item (self)** | item picker, the item goes into your inventory | `canGiveitem` |
| **Troll** | slap or vehicle kick without a selection | `canTrollphysical` |
| **Send announcement** | message to every player | `canAnnouncement` |
| **Server tools** | remove objects within 10 or 50 m | `canCleararea` |
| **Dev tools** | copy Vector3/Vector4/heading, coordinates display, dev laser, prop editor | the dev permissions |
| **Players** | list of all online players; after selecting one: revive, heal, freeze, unfreeze, go to, bring, spectate, dimension, kill, kick, ban and troll | each action its own permission |

!!! tip "Moving the Quick Menu"
    If the menu is in the way, click **Adjust position** next to **Quick Menu position** in the
    settings and drag it by its header to another place. The position is saved.

## Jobs (job creator) { #jobs data-rights="ic:canEditjobs" }

Unlocked by the IC permission **Job creator** (permissions view: Dev Tools → Editors). **Jobs** in the bottom bar shows
the job editor of `te_jobs` inside the menu. It does what the panel does under **FiveM config → Jobs** (see
[Jobs and world](jobs-world.md#jobs)), and everything takes effect immediately. Without duty the item is not there; it
appears as soon as you go on duty.

Choose the job on the left (or **New job**), on the right switch between **Grades**, **Locations** and **Settings**. A
dot on a tab marks input that is not saved yet.

- **New job:** The internal name is lower-cased as you type (only `a–z`, `0–9` and `_`) and cannot be changed later. A
  job of the framework with capitals in its name is marked; `te_jobs` cannot save it.
- **Grades:** Drag by the handle ⠿ or use ↑/↓; on saving, every player gets their new grade number live. Boss right per
  grade by tick; grades with members cannot be removed. Members include players who are online in the job right now.
- **Settings:** the type of the job and its entry in the services app.

**Locations** are stashes and cloakrooms:

1. **New location:** choose the type and enter name, minimum grade and radius, for stashes also slots, weight and who may
   use it. With **Where I stand** the place is taken when you save, with **Coordinates** you enter it.
2. To place it elsewhere, close the menu, walk there and open **Jobs** again (with the ACE `command.jobadmin` also `/jobadmin`). Your input is still
   there.
3. In the list, **Move here** moves a location to you, **Go to** takes you there, **Edit** loads it into the form. A
   deleted stash keeps its contents in the database.

Deleting jobs, the game rules and faction bans are only in the editor for admins with the ACE `command.jobadmin` (or the
right the operator chose), and in the panel.

!!! tip "Show markers"
    **Show markers** displays every location of the job in the game, even with the window closed, so you
    see what is already there while placing. After ten minutes without the editor they switch off. Players use stashes and
    cloakrooms through the server's target script (e.g. `ox_target`), with `E` when there is none. The radius decides from
    how far away the option appears.

## World { #world data-rights="ic:canEditworld" }

Unlocked by the IC permission **World** (Dev Tools → Editors). **World** in the bottom bar shows the editor of
te_world for **blips**, **NPCs** and **elevators** inside the menu, the same as in the panel under **FiveM config →
World** (see [Jobs and world](jobs-world.md#world)). The editor also opens with `/world` if you have the right for it on
the server. After **Save** everything takes effect immediately for all players.

1. Choose **Blips**, **NPCs** or **Elevators** at the top, then click an entry or **New blip** / **New NPC** / **New
   elevator**.
2. **Set here** takes your position and heading. **Teleport** takes you to the entry, also from NoClip or in a vehicle.
3. **Somewhere else:** **Walk there** hides the editor (and the menu). Walk to the spot and press `ENTER`; the editor comes back with
   the form as you left it and the new position. `BACKSPACE` brings it back without a change. Nothing is stored before
   you save.
4. **Elevators:** Stand at every spot where people should call and arrive, and use **Floor here**, or **Walk to the
   next floor**. An elevator needs at least two floors. **Options** on each floor hold the description, **Only for jobs
   (job:grade)** (empty = everyone) and **Arrival only**. The **Passage** switch turns exactly two points into a jump
   without a menu. Players use elevators through the server's target script (e.g. `ox_target`), with `E` when there is
   none.
5. **Delete** is greyed out unless the server gave you the right for it (`command.world`); otherwise delete in the
   panel.

The **population** has a right of its own and its own command, `/worldpopulation`; the IC permission **World** does not
include it.

!!! warning "NPCs of other systems"
    Some NPCs belong to other scripts (for example shops attached to the NPC via `ox_target`). Moving
    such an NPC only moves the figure; the interaction stays where it was.

## Settings { #settings }

The settings page is sorted into groups, one row per setting with the control on the right. All
settings apply only to you, take effect immediately and survive a game restart.

| Group | Settings |
|---|---|
| **Player list** | FiveM name, job / crime faction, health, armour, distance, vehicle status; plus the **display mode** (list or tiles) |
| **Player tags** | what the name tags above heads show while player IDs are on: character name, FiveM name, job / crime faction, health, armour. Extra details only appear for nearby players |
| **NoClip** | **Key overlay** (overview of the controls), **Speed overlay** (new speed briefly as a HUD message when using the mouse wheel), **Start speed** from 0.25× to 10×; in flight you change the speed with the mouse wheel. Leave it with `Backspace`, `/te_noclip_toggle` or Quick Menu → **Player mode** (see [Keys and commands](#keys)) |
| **Display** | **Scaling** of IC menu and Quick Menu (70 to 130 %), **Quick Menu position** |
| **On duty start** | what switches on automatically when you go on duty: NoClip, godmode, super jump, invisible, player IDs |
| **Team chat** | **Notify on new message** while the panel is closed (only with a chat permission) |

You steer NoClip with `W` `A` `S` `D`, `Q` (up) and `E` (down); `Shift` is faster, `Alt` slower, the
mouse wheel changes the speed.

!!! tip "Less is clearer"
    Switching everything on at once makes the player list crowded and hard to read. Keep on what you
    actually use.
