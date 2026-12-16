# Game database mapping

No two FiveM servers have the same database. Which tables and columns exist depends on the framework (ESX,
QBCore, Qbox), on the scripts (ox_inventory, lb-phone, the garage script …) and on your own changes. The panel
therefore never uses fixed table names for game data. It reads through a **mapping** from logical fields
("character first name") to real tables and columns, set per server under **Settings → Servers → (server) →
Open database** (`/settings/servers/<key>/database`, administrators only).

The game database itself must be MySQL 5.7/8.x or MariaDB 10.6+/11 — what oxmysql speaks. The panel detects
which of the two it talks to and builds its queries in the matching dialect (jOOQ).

## Three layers

| Layer | Who maintains it | Example |
|---|---|---|
| Framework profile | shipped with the panel | character = `users.identifier` (ESX) or `players.citizenid` (QBCore) |
| Script profiles | shipped, one per script | phone number = `phone_phones.phone_number` (lb-phone) |
| Own overrides | you, on the database page | `users.firstname` is called `users.vorname` here |

For every field the topmost layer that names it wins.

## Which profiles apply

A profile names the FiveM **resources** of its framework or script (`resources:`, variants included). te_bridge
reports which resources run ([running resources](bridge-api.md#running-resources)): on **Test connection** and
whenever a resource starts or stops. Tables of the same name alone are not proof that a script runs; a resource
that runs is.

- **Framework:** the one you choose; without a choice the framework te_bridge reports; without that the profile
  whose resource runs; without a report from te_bridge a guess from the tables (all `detect` entries exist).
- **Scripts:** the ones you tick; without a choice every profile whose resource te_bridge reports as started.
  A profile without `resources`, and every profile while te_bridge has reported nothing, is a guess from the
  tables, and the page says so (*Guess from the database*: the tables of the profile exist, whether the script runs
  the panel cannot tell). **Untick** a guessed profile you do not want and save: it stays out while the choice
  stays automatic, and profiles detected later still come in by themselves.
- **Profiles that exclude each other** (two multicharacter scripts, whose character slots only one can hold):
  when both are detected, neither is used and the page names them; tick the right one (*Only the ticked ones*),
  or let te_bridge report the started resources.
- **`detect` checks the tables.** When a resource runs but tables or columns of its profile are missing, the
  database page warns and names them. When the tables exist but te_bridge does not report the resource, the
  page says that as well; the profile is then not used unless you tick it.

Shipped profiles (`src/main/resources/game-schema/`):

| Profile | Kind | Resource | Tables (`detect`) |
|---|---|---|---|
| `esx` | framework | `es_extended` | `users.identifier`, `users.accounts`, `job_grades.job_name` |
| `qbcore` | framework | `qb-core` | `players.citizenid`, `players.charinfo`, `player_vehicles.citizenid` |
| `qbox` | framework | `qbx_core` | as QBCore plus `users.userId` |
| `ox_inventory` | script | `ox_inventory` | `ox_inventory.data` |
| `qb_inventory` | script | `qb-inventory` | `inventories.identifier`, `inventories.items` |
| `lb-phone` | script | `lb-phone` | `phone_phones.phone_number`, `phone_phones.owner_id` |
| `esx_multicharacter` | script | `esx_multicharacter` | `multicharacter_slots.identifier`, `multicharacter_slots.slots` |
| `esx_vehicleshop` | script | `esx_vehicleshop` | `vehicles.model`, `vehicles.price` |
| `zsx_multicharacter` | script | `ZSX_Multicharacter` | `zsx_multicharacter_slots.identifier`, `zsx_multicharacter_slots.amount` |
| `lbpicchat`, `plt_drugselling` | script | — (tables only) | their own tables |
| `immigration_table` | script, example | — (tables only) | `immigration.identifier`, `immigration.status` (see [Immigration](#immigration)) |
| `multijob_table` | script, example | — (tables only) | `multijob_employments.identifier`, `.job`, `.grade` (see [Multijob](#multijob)) |

A script module can ship its own profile for its resource (the garages module ships the one of its garage script).
Such a profile is there only when the module is part of your build, whether or not the module is switched on.

**What the framework profiles read beyond the obvious:**
- QBCore and Qbox keep jobs in Lua (`shared/jobs.lua`), not in the database. The job and grade labels shown in the
  character file come from the copy in `players.job` (`$.label`, `$.grade.name`), as the framework saved it last.
- QBCore and Qbox have no phone table: the phone number is `players.charinfo` → `$.phone`. A phone script with a
  table of its own (lb-phone) maps on top and wins.
- ESX keeps item labels in the table `items`; QBCore, Qbox and ox_inventory define items in Lua, so the character
  file shows the item names there.
- **Vehicle model.** ESX keeps the model of an owned vehicle only inside the props JSON (`owned_vehicles.vehicle` →
  `$.model`), almost always as a hash (`-1216765807`), the `esx` profile maps it there. The panel names a hash from
  the entity `vehicleModel`, a list of spawn names in the database: the `esx_vehicleshop` profile maps its table
  `vehicles`. It hashes every name like the game (`GetHashKey`, signed or unsigned both match), so it knows only
  the models of that list; any other shows as **Hash …**. A garage script with a name column (`model_name`) maps
  `vehicle.model` on top and names every vehicle; when that column is empty, `modelFallback` is read. QBCore and
  Qbox keep the spawn name in `player_vehicles.vehicle`. When a vehicle list or file shows no name, a hint above
  it says why and links administrators to this page.
- qb-inventory keeps stashes, trunks and gloveboxes as rows of `inventories` (`trunk-<plate>`, `glovebox-<plate>`)
  without an owner: they are listed on the stash page as shared stashes. The profile names the trunk and glovebox
  rows (`vehicleStashes`, see [file format](#file-format)), so the vehicle and character files show them, removing an
  item there writes the row (only while it still holds what was read), and a plate change or a vehicle delete takes
  both rows along (backup included; a row already named after the new plate stops the change).

## Entities and fields

| Entity | Fields |
|---|---|
| `character` | `id` (key), `license`, `firstName`, `lastName`, `dateOfBirth`, `job`, `jobGrade`, `jobLabel`, `jobGradeLabel` (copies of the labels, used when the job tables give none), `cash`, `bank`, `blackMoney` (not mapped = the pages leave it out; QBCore/Qbox keep black money as an item), `inventory`, `metadata` (status document: health and armour; QBCore/Qbox `isdead`/`inlaststand` give the death stage where no `ems_deaths` table exists), `lastSeen`, `slot` (QBCore `cid`; ESX has it in the key) |
| `characterSlots` | `license` (key), `amount` |
| `job` | `name` (key), `label` |
| `item` | `name` (key), `label` (ESX `items`; not mapped elsewhere) |
| `jobGrade` | `job`, `grade`, `label` |
| `vehicle` | `plate` (key), `owner`, `model`, `modelFallback`, `props`, `type`, `stored` (0 out, 1 parked, 2 impounded), `garage`, `trunk`, `glovebox` |
| `vehicleModel` | `model` (key, spawn name; names the model hashes, see above) |
| `impound` | `plate` (key), `reason`, `releaseAt`, `permanent`, `fee` |
| `phone` | `number` (key), `owner` |
| `stash` | `name` (key), `owner`, `data`, `lastUpdated` |
| `immigration` | `character` (key, the character key), `status` (`waiting`, `admitted`, `denied`), `officer`, `decidedAt`, `note` |
| `employment` | `character`, `job`, `grade`, `suspended` (`suspended`, `employed`), `dutySeconds`, `dutyCount`, `hiredAt`, `lastSeen`, `kind` (`job`, `gang`: only rows of kind `job` count) |

All fields of an entity live in one table. A field is mapped to a column, to a path inside a JSON column
(`players.charinfo` → `$.firstname`), or marked as not existing. A date field also names its text format: ESX
stores the birth date as `dd/MM/yyyy`, QBCore and Qbox as `yyyy-MM-dd`; the panel reads and writes the date in
that format (without one it reads the usual formats and writes `yyyy-MM-dd`). Fields marked with `*` on the page are required
for the entity to work; a missing optional field only switches off what needs it (the page lists that next to
every field). When a function lacks a field it cannot do without (character list without a first name, vehicle
list without an owner, birth date change without a birth date), its page says which field is missing and links
administrators to this page, instead of showing an empty list.

**Character key.** Every framework builds the key of a character (`character.id`) its own way. The panel reads
how from the **character key format** of the server, a template with three placeholders:

| Format | Server |
|---|---|
| `char{slot}:{license}` | ESX with esx_multicharacter (default of the `esx` profile) |
| `Char{slot}-{license}` | another multicharacter script: the text before `{slot}` is free (letters, digits, `_ : . -`) |
| `{license}` | ESX without multicharacter: the key is the license hash, one character per player |
| `{citizenid}` | QBCore and Qbox (default of their profiles); slot and license come from `players.cid` and `players.license` |

`{slot}` (one or two digits) only goes together with `{license}`; exactly one of `{license}` and `{citizenid}`
belongs in a format, and two placeholders never stand side by side. A profile or the server's own override
sets the format (`characterId:` in the file format below); without one the framework default applies. Every
place that needs the slot or the license of a character (character list, player file, license change,
character delete, factions, events from the game) asks this format, none takes the key apart by hand. Only
with a `{license}` key can the panel build the keys of a player (license change, old addresses, character
delete with kept vehicles); with `{citizenid}` it reads slot and license from their columns.

The character pages use the key in the address: `/fivem/character/char1:<hash>/view` on ESX,
`/fivem/character/ABC12345/view` on QBCore. A key with other characters is written as `~` plus Base64url. Old
addresses (`/fivem/character/<hash>/<slot>/view`) still work and redirect to the new form where the format
can build the key.

**Character slots.** How many characters a player may have comes from the entity `characterSlots` (`license`,
`amount`), mapped by a script profile: `esx_multicharacter` (`multicharacter_slots`) or `zsx_multicharacter`
(`zsx_multicharacter_slots`). The license may be stored with or without `license:`; the panel reads both and
writes a new row in the spelling the table already uses. The player file shows the slots only when the format
allows several characters **and** `characterSlots` is mapped; without multicharacter there is exactly one
character and no slot function.

**Default slots.** A player without a row of their own in the slot table gets the default of the multicharacter
resource (`Config.Slots` in esx_multicharacter). The `esx_multicharacter` profile brings its default of 4
(`defaultSlots` in the profile); `zsx_multicharacter` brings none. If your server's config differs, set the
default on the database page (card *Character key* → *Default slots*) or as `defaultSlots` in an import. Without
a known default the player file shows only the number of characters, and more characters than slots is shown
as a warning.

## The database page

- **Profiles**: framework and scripts, automatic or chosen. **Reload** reads the database again (after you
  installed a script).
- **Check**: compares the mapping with `information_schema` and shows per field ✓, *table missing*, *column
  missing* or *type does not fit*, plus columns with a similar name. Values inside JSON are not type-checked.
  A field that is not mapped (or *not present* by a profile) while the table has a column of the same name is
  shown as a warning: a profile may not know a column your server has.
- **Character key**: the format in use and where it comes from, how many of up to 50 real keys fit it, a
  **suggestion** from these rows when another format fits more of them (*Apply suggestion* stores it as an own
  override), your own format, and the format te_bridge reported (`characterIdFormat`, see
  [bridge](bridge.md#settings)) with a note when the two differ.
- **Plates**: how this server compares plates, which places a plate change rewrites and the plate format for
  te_staff (see [Plates](#plates)).
- **Dry run**: one read per entity with `LIMIT 5`, built exactly like the panel's own queries, plus how many
  character keys fit the format; a JSON `null` under a JSON path stays empty like a missing value. Use it before you
  rely on a new mapping.
- **Reference lists**: where a plate, a phone number or a character key also appears (see below).
  **Suggest matching columns** lists text columns whose name looks like such a value and that are not in the
  list yet, with how many of five real values (from your mapping) stand in each as a whole value — the 60 with
  the most hits, over all tables. Backup copies (`…backup…`, `…_bak`, `…_20261201`) and foreign keys that the
  database updates itself (`ON UPDATE CASCADE`) are left out. **Add** takes
  one over as *exact*, *own data*; change it afterwards if it is something else. Read only until you add one.
- **Own overrides**: everything you changed, each with *Reset*. **Export** downloads them as YAML,
  **Import** replaces all own overrides of the server with a file in the same format.

Every change is written to the audit log (**Settings → Log**).

## Immigration

No framework keeps the immigration of a character; every immigration script does it its own way, often as a
column next to the character (`users.immigrated = 1`) or as a table of its own. The entity `immigration` maps
it: `character` is the character key, `status` the column that says whether the character was let in. Only
these two are required; `officer`, `decidedAt` and `note` are shown where the script has them.

The status needs a **value translation**: which stored values mean `waiting`, `admitted` and `denied`.
Without one the panel reads `0`/`false`/`waiting` as waiting, `1`/`true`/`admitted` as let in and `denied` as
denied. On the database page the field takes it as text, `admitted=1; waiting=0`, in YAML as `values`
(below). Stored values are compared trimmed and without regard to case; a value no entry names counts as
unknown and is shown as nothing.

The profile `immigration_table` is an example for a script with a table `immigration` (`identifier`,
`status` as text, `officer`, `decided_at`, `note`). It is chosen by itself when a server has exactly these
names. For a script with other names, map the fields on the database page, or import a file with the same
`entities` block under `kind: override`:

```yaml
key: my-server
kind: override
entities:
  immigration:
    table: users
    fields:
      character: identifier
      status: { column: immigrated, values: { admitted: [1], waiting: [0] } }
      officer: ~
      decidedAt: ~
      note: ~
```

Without a mapping of `immigration` the **Immigration** page shows a note instead of an error: the waiting list
then only comes live from te_bridge ([events of the immigration script](bridge-api.md#immigration)), and the
character lists show no immigration status.

## Multijob

A multijob script lets a character hold several jobs; the framework's job of the character is the active one of
them. No framework keeps these employments, so the module **Multijob** reads them through the entity `employment`:
one row per character and job. `character`, `job` and `grade` are required (the grade may be stored as a number or
as text holding one); `suspended`, `dutySeconds`, `dutyCount`, `hiredAt` and `lastSeen` are shown where the script
has them. `suspended` takes a value translation like the immigration status (`suspended=1; employed=0`, by default
`1`/`true` and `0`/`false`).

The panel only **reads** this table. Adding, removing and changing a grade go to the multijob script through
te_bridge ([area `multijob`](bridge-api.md#areas)), because such scripts keep the employments in memory: when the
game server cannot be reached, nothing changes. The limit of jobs per character comes from the script as well.

**Qbox** is such a script itself: qbx_core keeps every job and gang of a character in `player_groups` (`citizenid`,
`group`, `type`, `grade`), the active job in `players.job`. The `qbox` profile maps `employment` to that table with
`kind` = `type`, so gangs stay out, and te_bridge brings the provider `qbx_core` for the area `multijob`
(`AddPlayerToJob`/`RemovePlayerFromJob`; the limit is the convar `qbx:max_jobs_per_player`). Turn on the module
**Multijob** to use it. QBCore has no multijob.

The profile `multijob_table` is an example for a table `multijob_employments` (`identifier`, `job`, `grade`,
`suspended`, `duty_seconds`, `duty_count`, `hired_at`, `last_seen`). For other names, map the fields on the database
page or import a file:

```yaml
key: my-server
kind: override
entities:
  employment:
    table: my_multijob
    fields:
      character: identifier
      job: jobName
      grade: jobGrade
      suspended: suspended
      dutySeconds: ~
      dutyCount: ~
      hiredAt: created_at
      lastSeen: ~
references:
  - { kind: CHARACTER_ID, table: my_multijob, column: identifier }
```

Without a mapping of `employment` the jobs block of a character shows a note instead of an error, and the factions
list only the characters whose active job is the faction's.

## Reference lists

When the panel changes a plate or a phone number, or deletes a vehicle or a character, it has to find the value
everywhere. Two mechanisms work together:

1. **Built-in scans** stay as they are: every column with `plate` in its name, every foreign key on
   `phone_phones.phone_number` (lb-phone cascades those itself), plates inside JSON only behind a plate key or as
   the first list value. The panel never switches off `foreign_key_checks` — the cascade is half of the logic.
2. **Reference lists** from the mapping add what a scan cannot find: columns without `plate` in the name, phone
   numbers without a foreign key, values embedded in other scripts' JSON.

Each entry has a **match** (`exact` = the whole value, `embedded` = inside a longer text) and a **role**:

| Role | Plate change / number change | Delete |
|---|---|---|
| `record` | changed | always deleted with the vehicle |
| `own` | changed | deleted (optional for vehicles) |
| `foreign` | kept: another player's record (their contact list) | deleted |
| `ignored` | kept, and a leftover there does not block the change | kept |

Profiles bring their entries; add your own for scripts the panel does not know, or remove a profile entry for
your server.

## Plates

The section **Plates** on the database page holds three settings per server. Without any, the panel behaves as it
always did; nothing has to be set after an update.

**Comparison.** *Ignore upper and lower case* (on by default): `ab 123` and `AB 123` are the same plate in every
search, and a plate change replaces every spelling it finds next to a plate key. Off, only the exact spelling
counts (a binary comparison for whole values, a case-sensitive regex inside JSON; needs MariaDB 10.0.5+ or
MySQL 8). Only switch it off when your scripts store a plate in the same spelling everywhere: GTA writes it upper
case into the vehicle properties, and with the switch off a plate change leaves a different spelling on the old
plate. Unique keys of the database still compare by their collation: with a `_ci` column, `ab 123` cannot be
added next to `AB 123` whatever the setting says. *Ignore spaces at the edges* (off by default): on, `AB 123 ` and
`AB 123` are the same plate, also inside JSON; off, the edges count the way the database compares them (most
collations ignore trailing spaces in `=`).

**Places a plate change rewrites.** *Search places* takes up to 15 random plates of the vehicle table through
the same search a plate change uses and lists every column it finds them in, with the readable note of the
reference list where there is one. Untick a place to leave it on the old plate (old evidence records, a log). The
vehicle row and every `record` reference always move; a reference with role `foreign` always stays — change its
role in the reference list. A column the search cannot find by itself (no `plate` in its name, for example
`evidence_records.target_ref`) needs a plate entry in the reference list first. A plate change leaves the unticked
places out of the backup, the rewrite and the check afterwards, and names them in its message and in the note on
the player. Deleting a vehicle starts with the same places unticked.

**Format for “Add to database”.** The plate te_staff gives a vehicle when the staff member types none, and the longest
plate one may type there; the panel checks a new plate against the same length. `@` is a letter, `#` a digit, `*`
a letter or a digit, anything else (`A`–`Z`, `0`–`9`, space) stays as it is. Default: `@@@ ###` (`ABC 123`), at most
8 characters — GTA shows no more. te_staff fetches the format through te_bridge at start and every five minutes
(`GET /api/fivem/server/plates`); without an answer it keeps the last one, without the panel the default.

Every change is written to the audit log.

## File format

Profiles and exports use the same YAML:

```yaml
key: my-server
label: Own adjustments
kind: override          # framework | script | override
resources: [my_script]       # profiles only: FiveM resources, present when te_bridge reports one as started
detect: [users.identifier]   # profiles only: tables or table.column the profile needs
characterId: "char{slot}:{license}"   # format of the character key, optional
defaultSlots: 4              # slots of a player without an own row (multicharacter), optional, 1–20
vehicleStashes: { trunk: "trunk-{plate}", glovebox: "glovebox-{plate}" }   # profiles only: trunk/glovebox as stash rows
entities:
  character:
    table: users
    fields:
      firstName: vorname
      bank: { column: accounts, json: $.bank }
      dateOfBirth: { column: dateofbirth, format: dd/MM/yyyy }   # date fields only
      license: ~        # does not exist on this server
  immigration:
    table: users
    fields:
      character: identifier
      status: { column: immigrated, values: { admitted: [1], waiting: [0] } }   # fields with fixed values only
references:
  - { kind: PHONE_NUMBER, table: my_phone_log, column: caller, match: exact, role: own, note: "own script" }
removedReferences: [PLATE:ox_inventory.data]
```

Table and column names may only contain `A–Z a–z 0–9 _ $ - #` (at most 64 characters, not only digits), JSON paths only keys and
array indexes (`$.grade.level`, `$[0]`), date formats only day, month and year (`d`/`dd`, `M`/`MM`, `yy`/`yyyy`)
with `/`, `.`, `-` or a space between them, stored values of a translation only letters, digits, spaces and
`_ . : -` (at most 64 characters, up to 10 per value); `yes`, `no`, `on` and `off` stay text, you do not need to quote them.
Anything else is rejected with the line it came from. Names reach SQL
only after this check and always quoted; values are always bind parameters.

To share a mapping for a script, export your overrides and pass the file on; the receiver imports it on their
server and checks it with the dry run.

`label` and `note` are shown as written. The profiles the panel ships write them in English and bring a translation
for each language of the interface; the export names its layer in your language, the import ignores the label.
