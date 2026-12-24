# Jobs and world

Two areas under **FiveM config** that both take effect **immediately** in the game: the server's
jobs (resource `te_jobs`) and the world with map blips, NPCs, elevators and population (resource `te_world`).
There is no draft and no deploy request here. Installing the two resources: [Jobs and world](../jobs-world.md).

!!! warning "Takes effect immediately"
    Every saved change goes straight to the FiveM server and is visible to all players. If the
    server cannot be reached, nothing is changed — the panel never writes to the database behind
    its back.

If the resource does not run on the main server, the page shows a notice instead of the data and nothing can be
changed. Start the resource (`ensure te_jobs` / `ensure te_world` after `te_bridge`) and reload the page.

## Jobs { #jobs data-rights="canViewJobs" }

**FiveM config → Jobs** lists all jobs of the server with type, grades, member count, locations and the source:
**te_jobs** for jobs saved through the panel or the IC menu, **Framework** for jobs that so far only the framework
knows (they are taken over the first time you save them). Clicking a job opens its page with these tabs:

| Tab | Content |
|---|---|
| **Grades** | overview (members, boss grades, locations, faction, source), display name, whitelist and the list of grades |
| **Settings** | the type (Legal, State, Illegal) and the cards of other modules |
| **Locations** | stashes and wardrobes |

Other modules can add tabs and cards. Without the permission to manage jobs you see everything, but the forms are
locked. If a faction uses the job, a link to it is shown at the top.

### Game rules { #rules data-rights="canViewJobs" }

The card **Game rules** below the list holds the rules of `te_jobs` for the whole server. Here only owners and admins
change them; everybody else sees them locked. In the game, the job editor (`/jobadmin`) changes the same values. A badge
"changed" marks values that differ from the `config.lua` of te_jobs. te_jobs applies a change within a few seconds.

- **Faction bans** on or off. Off: nothing is enforced, the block on the character page and the tile in the IC menu
  disappear, `/factionban` only says that there are none. Bans already set stay stored and count again once you
  switch it back on.
- **Job types with faction ban**: by default State and Illegal. Jobs taken over from the framework start as Legal
  (ESX knows no types): until police, ambulance and the like are set to State on their page, a ban keeps nobody out.
  The card then shows a warning, and so does the ban on the character page.
- **Longest ban** and **Suggested duration** in days (365 and 5 by default).
- **Default job**: where a character falls back to. It cannot be deleted.
- **Dismiss when the ban is set**: a faction job the character already has is taken away as well, online at once,
  otherwise at the next login. Off by default: the ban then only stops new faction jobs.
- **New stashes**: slots and weight a new stash starts with, here and in the IC menu (50 and 100 000 g by default).
  Existing stashes keep their size.
- **Use the values from config.lua** drops all changes made here.

### Create a job { #create-job data-rights="canManageJobs" }

1. Click **+ Create job** in the list.
2. Enter the **job name (technical)**. It is lowercased as you type; only `a–z`, `0–9` and `_` are
   allowed. Below it you see the name its stashes will get.
3. Enter the **display name**, set **Whitelisted** if needed and click **Create (live immediately)**.

The job starts with one grade “employee” (salary 0) and is created in the framework at once (ESX, QBCore or Qbox).
The technical name cannot be changed afterwards, only the display name.

### Grades { #grades data-rights="canManageJobs" }

- The lowest grade (no. 0) is at the top. Reorder by dragging the handle ⠿ or with ↑/↓, add new
  grades with **+ Add grade**.
- Per grade: technical name, label, salary and the **Boss** checkbox (boss rights in the framework).
- **Save grades** gives all players their new grade number: online at once, offline in the database.
  Minimum grades of locations follow along.
- A grade that someone still holds cannot be removed — move the members first.

!!! note "Other scripts do not follow"
    Minimum grades in the configuration of other scripts (garages, for example) are **not** adjusted when you
    reorder. Check them afterwards.

### Settings { #settings data-rights="canManageJobs" }

- **Type**: Legal, State or Illegal. Which types count as a faction is a [game rule](#rules) (by default State and
  Illegal): a [faction ban](characters.md#faction-ban) keeps a character out of such jobs.
- **Services app**: how the job appears in the app "Dienste" of te_apps on phone and tablet.
  **Default from the config.lua of te_jobs** keeps what the server's `config.lua` says for the job (nothing, if it is
  not listed there). **Own entry for this job** overrides it: shown in the app or not, can be called, can be
  messaged, the place under the name (empty = title of the first location) and up to 10 locations on the map, one per
  line as `x, y, title` (e.g. `428.0, -981.0, Mission Row`). A wrong line saves nothing and names the line.
  Also in the own entry: the **name in the app** and a **company picture** as a link (only `https://`, the field says so when you enter `http://`; empty = the
  value of the `config.lua`, a picture the boss sets in the app wins), and four selects — **listed first**, **opened
  and closed by hand** (otherwise open while somebody is on duty), **menu card in the boss menu**, **always on
  duty** — each with **Default from the config.lua**, **Yes** or **No**. The app picks changes up within a minute.
  With the menu card on **No** its pages stay saved and are back with **Yes**. A picture link with `http://` is
  refused with a notice when saving.
- Other modules add their cards here.

### Locations { #points }

The job's stashes and wardrobes, each with a minimum grade. A player sees them in the game while they have the job
from that grade on.

- Add new locations with **+ Location** (kind, name, coordinates, radius, from grade). The kind
  cannot be changed afterwards. You can paste coordinates straight from the game (`vector3(…)`).
- **Stash** (needs an inventory with stashes on the server, e.g. ox_inventory; otherwise the list shows it as **not available**): slots and weight, **Private** (every character has its own compartment), **Open to
  all players** and **Fridge** (food and drink do not spoil while stored there).
- **Wardrobe**: opens the clothing menu of the clothing script set up in te_bridge.
- With the stash permission each stash has a link into the [stash view](characters.md#stashes):
  **Open stash ›** for shared stashes, **View stashes ›** for private ones (there is one per
  player). “Not created yet” means nobody has used the stash in the game so far.
- Setting locations in the game is the easiest way: `/jobadmin` or the tab **Jobs** of the
  [IC menu](ic-menu.md#jobs), place **Where I stand**.

!!! note "Deleting a stash"
    A deleted stash location does not lose its contents; they stay in the database.

### Delete a job { #delete-job data-rights="canManageJobs" }

**Delete job** at the top right of the job page only works when

- nobody holds the job any more,
- no faction uses it and
- it is not the default job of the [game rules](#rules) or a protected job (`protectedJobs` in te_jobs, by default
  `unemployed`).

To confirm, you type the job name. The job disappears from the framework, together with its grades, settings, all
locations and **all stash contents**. The panel makes a backup first.

Empty a disbanded faction first with **Dismiss all members** on the [faction page](factions.md).

### Faction { #factions-link }

Factions with a job show the grades in the **Job** tab of their [faction page](factions.md) (they are
only edited here).

## World { #world data-rights="canViewWorld" }

**FiveM config → World** has one tab each for the fixed map blips, the standing NPCs, the elevators
and the server's population. Add entries with **+ New**, change existing ones with **Edit** and
**Delete**. **Active** switches an entry on or off without deleting it.

### Blips { #blips }

Title on the map, icon and colour picked with a preview, size, **Only nearby on the minimap** and the
position in X, Y, Z. A `vector3(…)` copied from the game into the X field is spread across all three
fields.

### NPCs { #npcs }

- **Model** via **Pick from list** with images (the same list as in the IC menu); you can type your
  own models.
- Position in X, Y, Z plus **heading**. A `vector4(…)` in the X field fills everything. The height is
  body height, as **Set here** in the game provides it.
- Optionally a **scenario** such as `WORLD_HUMAN_SMOKING`.

!!! warning "NPCs used by other systems"
    Some NPCs are used by other scripts (for example as a contact via ox_target). Moving or deleting
    them removes the figure there too.

### Elevators { #elevators }

- **Name** and **floors** as rows (label, X, Y, Z), sortable by dragging the handle ⠿ or with ↑/↓.
  The order is the order in the menu; every floor is both a stop and a destination.
- Under **Options** per floor: a description (shown below it in the menu), a job lock such as
  `ambulance:0, police:2` (job name:minimum grade, empty = everyone) and **Arrival only** (you cannot
  board there).
- **Passage**: exactly two points, you jump to the other one without a menu. The option in the game
  is named after the entry, e.g. “Go inside”.
- More convenient in the game: `/world` or [IC menu](ic-menu.md#world) → **World**, then **Floor here**.

!!! note "Delete only in the panel"
    Blips, NPCs and elevators can be created and changed in the IC menu, but only deleted here.

### Population { #population }

How many pedestrians, AI cars, parked cars and figures at fixed places (benches, food stands,
construction sites) the game creates.

The card **Control** on top says whether `te_world` sets the population at all. Off, it leaves pedestrians, traffic
and the AI services alone (GTA, the framework or another script decide); the values below are still stored and apply
once control is on. Only owners and admins switch it; it takes effect within a few seconds and is listed in the log.

- Every value is a percentage: **100 % = as busy as GTA story mode**, 0 % = nobody. Drag the slider,
  type a number (e.g. `21`) or click a step (**Off**, **Very few**, **Few**, **Medium**,
  **Story mode**).
- Below each slider a sentence says roughly what the value means, and below that an estimate of the
  load on the server and the players' PCs. Up to about 30 % it is hardly noticeable.
- Below you switch AI boats, garbage trucks, random AI police and the AI emergency services (police,
  ambulance, fire department) on or off. Normally everything stays off.
- **All off** resets the form to 0 % and all switches off; nothing is stored until you click
  **Save**.
- Every change is listed with name and before/after in the **Log** below (last 20).

Everyone with access to the world page can view it; only those with the population permission can
save.

!!! warning "Population takes effect immediately"
    The values apply to all players on the server at once. If a notice about `onesync_population` is
    shown at the top, the game creates no population at all. An operator has to change that in the
    server configuration, and the server needs a restart afterwards.

## Permissions { #rights }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Jobs | `canViewJobs` | View jobs | view jobs with grades, settings and locations |
| Jobs | `canManageJobs` | Manage jobs (takes effect live immediately) | create and change jobs, **immediately** in the game |

| Page (menu path) | Path | Permission |
|---|---|---|
| **FiveM config → Jobs** | `/fivem/jobs` | `canViewJobs` |

| Group | Permission | Label | Explanation |
|---|---|---|---|
| World | `canViewWorld` | View world (blips, NPCs, elevators) | view the world, including the **Population** tab |
| World | `canManageWorld` | Manage world (takes effect live immediately) | create, change and delete blips, NPCs and elevators, **immediately** in the game |
| World | `canManagePopulation` | Set population (pedestrians, traffic, takes effect live immediately) | set pedestrians, traffic, parked cars and AI services, **immediately** for all players |

| Page (menu path) | Path | Permission |
|---|---|---|
| **FiveM config → World** | `/fivem/world` | `canViewWorld` |
