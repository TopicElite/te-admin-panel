# Characters

Under **FiveM data** you see the player data from the FiveM server's database: characters, their vehicles,
stashes and phones. With the matching permissions you can correct data there without being in the game yourself.
Below the heading of the characters, vehicles and stashes pages, the panel names the server whose game database
it reads: always the main server. To look at the characters of another server, an administrator makes it
the main server for a while (Settings → Servers, [roles](../servers.md#roles)) and hands the role back
afterwards.

it reads: the main server. With more than one server, **Game data from … Switch** shows another server's data
instead, for you only and until you sign out; changes on these pages then go to that server too, and a warning
with **Back to the main server** stays on top of every game data page. A character, vehicle or stash names its
server below the heading, and **Back to the main server** there stays on the same page.

!!! warning "Changes affect the game"
    Every change takes effect in the game right away. Only act on request or for a clear reason, such as a ticket
    or a confirmed bug.

Every change to a character or its vehicles (name, date of birth, jobs, items, storing, moving, plate, bundle …)
is added automatically as a **note in the player's file**, with the old and new value and your name.

## Character list { #character-list data-rights="canViewFiveMCharacterDetails" }

1. Open **FiveM data → Characters**.
2. Search by **First name**, **Last name**, **Job** or **License hash or character key** (part of the license or of
   the key, on QBCore/Qbox the `citizenid`) and click **Search**.
   A player can have several characters; `#1`, `#2` … is the character's number, the column **Character key** shows
   the key.
3. The list shows job, gang (only when the server provides gangs), status (for example dead) and when the character was last seen. A click opens the
   character profile.

!!! tip "Search via the player"
    If you only know the Discord name, open the player's file (see [Players](players.md#player-file)). The
    **Characters** tab lists all of their characters.

## The character profile { #profile data-rights="canViewFiveMCharacterDetails" }

At the top you see the character's name, number and identifier, next to it the buttons your permissions allow:

| Button | Leads to |
|---|---|
| **To user** | File of the player who owns the character |
| **Phone** | The character's phone apps (see [below](#phone-apps)) |
| further buttons | Pages of script modules for this character (tablet, economy …), each only with its module and permission |
| **Give bundle** | Refund (see [below](#bundle)) |
| **Delete character** | see [below](#delete-character) |

Below that, three columns:

| Area | Content |
|---|---|
| **Inventory** | All items with amounts, searchable via **Search item** |
| **Character data** | Status (online/offline), first name, last name, birthday, phone, active job with grade, gang (if any), cash, bank account, black money (only where the server keeps it as money, not on QBCore/Qbox), last seen |
| **Vehicles** | Plate, model and status (stored, out, impounded). A click on the row expands trunk and glovebox, the plate leads to the vehicle page |

Further down follow the blocks **Jobs** (all employments), **Stashes** (separate permission) and
**Bundles given**.

## Editing character data { #edit data-rights="canViewFiveMCharacterDetails" }

You edit via the pencil icon **✎** next to a field or via the buttons in the blocks. If a button is greyed out and
shows "Char is online!", the character has to log out first.

### Changing the name { #name data-rights="canChangeNameForFiveMCharacter" }

1. Click **✎** next to **First name** or **Last name**.
2. Enter **First name** and **Last name** and click **Save**.

!!! note
    Only change names when the player asks or you are told to, and check that the new name follows your naming
    rules.

### Changing the date of birth { #birthdate data-rights="canChangeBirthdateForFiveMCharacter" }

1. Click **✎** next to **Birthday**.
2. Pick the **New date of birth** and click **Save**.

If the character has a Tinder profile on the phone, it gets the new date automatically.

### Changing the phone number or removing the phone { #phone-number data-rights="canChangePhoneNumberForFiveMCharacter" }

This applies to the phone from `lb-phone`; without it (for example QBCore/Qbox with their own phone number) the
buttons do not appear. A phone script of its own (script module phone & tablet) changes the number on its own page.

The character must be **offline**, and the player must not be in the game with any other character either.

1. Click **✎** next to **Phone**.
2. Leave **New number** empty to get a free number, or enter a specific number (digits only, short numbers are
   allowed too).
3. Keep **Take the related records along** ticked: contacts, chats, calls, photos, wallet and social media accounts
   move to the new number. Unticked, the phone starts empty and everything before is deleted.
4. Click **Change number**.

The red **✕** next to it removes the phone completely, with all its content. To confirm, type the current number
and click **Remove phone**. The character gets a new phone in the game.

!!! note
    Before each of these actions the panel writes an SQL backup. Contacts and blocks of *other* players keep the old
    number on purpose, so they are not told about the change.

### Refunds: giving a bundle { #bundle data-rights="canGiveBundleToFiveMCharacter" }

The character receives **one** bundle item with the chosen items inside. They open it in the inventory and take
the content out. This works whether they are online or not.

1. Click **Give bundle** at the top.
2. Search items by name or label (for example `water`) and click the tiles, including weapons, ammo and
   attachments. Under **In the bundle** enter the amount per item, at most 20 different items. When taken out,
   each weapon takes its own inventory slot.
3. Enter the **Reason** (required, for example the ticket number), check the summary and confirm with **Give**.
4. The message tells you how it arrived: **delivered online** (in the inventory right away) or
   **put into the inventory offline** (ready at the next login). If the bundle no longer fits into the
   inventory, nothing is given and the message says why.

!!! warning "Don't refund twice"
    Every bundle is listed in the **Bundles given** block and as a note in the file. Check there before you refund.
    If the panel reports "outcome unknown", do **not** simply repeat it; first check in the game whether the bundle
    has arrived.

### Jobs { #jobs data-rights="canChangeJobForFiveMCharacter" }

A character can have several employments; one of them is the **active** job. The **Jobs** block shows grade,
hiring date, time on duty and when the character was last on duty for each employment. The badge **suspended**
means: blocked in the multijob script, no duty with this job. Columns the server does not keep are left out.

| Action | How |
|---|---|
| Add a job | **+ Add job**, pick **Job** and **Grade**, **Add** |
| Change the grade | **Grade** in the row, pick **New grade**, **Save** |
| Switch the active job | **Set active** in the row |
| Remove an employment | **Remove** in the row. If it was the active job, the character falls back to the default job |

If a row shows **⚠ differs**, the stored grade of the active job does not match the employment. Correct it via
**Grade**.

!!! note
    The panel changes jobs through the FiveM server, even while the character is online. If the server cannot be
    reached, nothing changes. If a note about the database mapping shows instead of the list, an administrator has
    to set up the employments there.

### Faction ban { #faction-ban data-rights="canChangeJobForFiveMCharacter" }

With the module **Jobs** (resource `te_jobs`) the character page shows whether the character has a **faction ban** and
until when: in the **Jobs** block with the module **Multijob**, otherwise on its own at the same place. While it runs, the character gets no job of a faction type (by default State and Illegal): whoever gives
them one, `te_jobs` sets them back to the default job at once. The line below the ban names the types.

- **Set:** enter the duration in **Days** (1–365 and 5 suggested, unless the [game rules](jobs-world.md#rules) say
  otherwise) and click **Set faction ban**.
- **Lift:** click **Lift faction ban** and confirm.

If faction bans are switched off in the game rules or `te_jobs` does not run, the block is not shown.

This only works through the FiveM server. If it cannot be reached, nothing changes.

The **Gang** field appears only when the server provides a gang for the character (ESX has none) and only shows gang and rank. The panel cannot change it; do that in the game.

### Removing an item from the inventory { #remove-item data-rights="canRemoveItemForFiveMCharacter" }

The character must be **offline**.

1. Click the item in the **Inventory**.
2. Enter the **Amount** and click **Remove**.

!!! warning
    Removing cannot be undone. If you need to give something back, use a [bundle](#bundle).

### Deleting a character { #delete-character data-rights="canDeleteFiveMCharacter" }

Deletes **all** of the character's data from the FiveM server's database, including phone, contacts and social
media accounts. The character and the player must be offline.

1. Click **Delete character** at the top.
2. Under **Keep vehicles** tick the vehicles the player should keep (for example ones bought with real money).
   If an admin has set a plate pattern (setting `characters.delete.keep-plate-pattern`), vehicles whose plate
   matches it are already ticked. All other vehicles are deleted.
3. Type the first and last name to confirm and click **Delete permanently**.

Before deleting, the panel writes an SQL backup; the file gets a note with the backup's file name.

### Assigning kept vehicles { #kept-vehicles data-rights="canDeleteFiveMCharacter" }

Kept vehicles from deleted characters of the same player are listed with each of their characters under
**Stashed vehicles**. **Assign** gives the vehicle to this character; it then leaves the storage.

## Kicking a player { #kick data-rights="canKickFiveMPlayer" }

The kick is not on the character page but in the player's file, tab **Characters**, button **Kick** (see
[Players](players.md#fivem-account)). The player is removed from the server at once but is not banned. The tab
only appears for players with a FiveM account and at least one character, and the player must be online.

## Vehicles { #vehicles data-rights="canViewFiveMCharacterDetails" }

### Vehicle list { #vehicle-list }

1. Open **FiveM data → Vehicles**.
2. Search by **Plate** or **Owner name**.
3. The list shows model, owner, garage and status. **Details ›** opens the vehicle page.

**Hash … instead of a model name.** Some frameworks (ESX) store the model only as a number, the hash of the model.
The panel names it when the game database has a vehicle list that contains the model (for example the one of
esx_vehicleshop); any other model shows as **Hash …**, and **—** means no model is stored or mapped. A hint above
the vehicle list, the vehicle and the vehicles of a character (also in the player record) says which it is; administrators set up the names on the database page of the server
(**Settings → Servers → Database**), for example with the name column of a garage script.

Only vehicles owned by a player or a faction are listed; briefly spawned vehicles are not.

### Vehicle page { #vehicle-details }

| Area | Content |
|---|---|
| **Vehicle data** | Plate, model, garage, status. For impounded vehicles also the towing reason, release and release fee. Plus body, engine and fuel |
| **Owner** | Name and identifier of the character, with a link to their page |
| **Trunk**, **Glovebox** | Content with amounts |

### Storing a vehicle { #store-vehicle data-rights="canStoreFiveMVehicle" }

For vehicles that are out, for example when one is bugged in the world or has disappeared.

1. Click **Store** next to **Status** (also available in the character's vehicle list).
2. Pick the **Garage**. If the vehicle has no garage yet, you must pick one, otherwise it could not be collected
   anywhere.
3. Confirm with **Store**.

If the vehicle is still in the world, the FiveM server removes it there. Impounded vehicles cannot be stored.

### Moving a vehicle { #transfer-vehicle data-rights="canStoreFiveMVehicle" }

**Move** next to **Garage** puts a stored vehicle into another garage that fits its vehicle type. For vehicles of a
faction fleet the garage module asks for its fleet permission instead.

### Removing items from trunk or glovebox { #vehicle-items data-rights="canRemoveItemForFiveMCharacter" }

Only for stored or impounded vehicles: click the item, enter the **Amount**, **Remove**.

### Changing the plate { #plate data-rights="canChangePlateForFiveMVehicle" }

Only for stored vehicles that are not impounded.

1. Click **Change** next to **Plate**.
2. Enter the **New plate**: at most 8 characters (or the shorter length from the plate settings of the server),
   letters, digits and spaces. The panel checks while you type whether it is free.
3. Below you see everywhere the old plate appears. All of these places are changed along with it (trunk, glovebox,
   tuning, workshop orders …), except those an admin unticked under **Settings → Servers → Database → Plates**;
   they are marked “stays on the old plate”.
4. Click **Change plate** and type the old plate to confirm.

The panel writes an SQL backup first; if something fails, everything stays as it was.

### Deleting a vehicle { #delete-vehicle data-rights="canDeleteFiveMVehicle" }

Removes the vehicle permanently, with everything attached to its plate: tuning, workshop orders, impound, parking
spot and the like.

1. Click **Delete vehicle** at the top.
2. The panel shows everywhere the plate appears. You can untick entries, for example when the same plate belongs to
   a different vehicle in another table (plates are not unique across all systems). Places the server keeps on a
   plate change (plate settings) start unticked.
3. Click **Delete permanently** and type the plate to confirm.

!!! note
    If the vehicle is out, the FiveM server first removes it from the world; if the server cannot be reached,
    nothing is deleted. The panel writes an SQL backup first; if something fails, the database stays unchanged.
    Vehicle keys in inventories and stashes are left as they are.

## Connection history { #connection-history data-rights="canViewFiveMPlayerActivity" }

Under **Activity → FiveM** you see who joined or left the server in the **last 8 hours**: **player online/offline**
(connection) and **character online/offline** (character picked or left), with time, player and FiveM name with
server ID. New events appear without reloading.

!!! tip
    When you look into an incident, note the time and check who was online then. For older periods use the
    **Activities** tab in the player's file (see [Players](players.md#activity)).

## Stashes { #stashes data-rights="canViewFiveMStashes" }

Under **FiveM data → Stashes** you find all stashes of the inventory script (`ox_inventory`, `qb-inventory`): personal
stashes of characters as well as shared stashes of factions and companies. Inventory, trunks and gloveboxes are on
the character and vehicle pages; with `qb-inventory` they are also here as `trunk-<plate>` and `glovebox-<plate>`.

1. Search by **Stash name**, **Owner name** or **Contains item (exact name)**. For the item, enter the internal name,
   for example `black_money`.
2. Narrow down with **Owner**: **Only with a character** or **Only shared stashes**.
3. **Details ›** shows the content. If the stash belongs to a character, you can go to their page from there; in
   turn the **Stashes** block on the character page lists all of the character's stashes.

!!! note
    The page shows the last saved state (**Saved**). If a stash is being used in the game, it may already look
    different there; it is saved every few minutes.

### Removing an item from a stash { #stash-remove-item data-rights="canRemoveItemFromFiveMStash" }

1. Open the stash and click the item.
2. Enter the **Amount** and click **Remove**.

If the stash is currently loaded in the game, the FiveM server removes the item there right away; the page still
shows it until the game has saved. If it is not loaded, it disappears immediately. The message tells you which case
it was.

!!! warning
    Removing cannot be undone. For a character's stash a note is added to the file; shared stashes have no file, so
    write down yourself what you removed and why.

If the slot now holds something else, nothing is removed: reload the page and pick again. If the panel says the
server does not know the function yet, it works only after the next restart of the FiveM server.

## A character's phone apps { #phone-apps data-rights="canViewFiveMCharacterDetails&canViewFiveMPhoneApps" }

This applies to the phone from `lb-phone`. On the character page the **Phone** button leads to the data of their
phone apps; it only appears when the character has a phone. At the top you switch between five tabs:

| Tab | Content |
|---|---|
| **Contacts** | Address book with number, email, address and favourite. **Belongs to** shows which character really owns the number |
| **Messages** | On the left the 200 newest chats, on the right the selected conversation with the 300 newest messages and attachments. Chats the player deleted are still shown and marked as hidden |
| **Social accounts** | All accounts (InstaPic, Birdy, Trendy, DarkChat, Mail) created on this phone or logged in there, plus the Tinder profile |
| **Wallet & crypto** | Crypto holdings and the wallet app's transactions. The balance itself is on the character page |
| **Photos** | Gallery, 48 per page; a click opens the picture in full size |

!!! warning "Privacy"
    Here you read private chats. Only look when a support case requires it.

### Changing phone data { #phone-apps-edit data-rights="canEditFiveMPhoneApps" }

You can:

- create, change and delete contacts,
- change or delete messages (everyone in the chat sees the change),
- set display name, bio, the verified tick and "private" on accounts, log an account out on this phone and
  **Reset password**, for example when a player has locked themselves out,
- change or delete the Tinder profile, crypto holdings, wallet transactions and photos.

!!! warning "Offline only"
    Changes are only possible once the character has logged out; the phone of a logged-in character keeps its data
    in memory. Usernames cannot be changed and accounts cannot be deleted.

Before every change the panel writes an SQL backup (the file name is in the message), and a note is added to the
file. A deleted photo disappears from the gallery; the file at the image host remains. Tell the player a new
password yourself; it cannot be viewed afterwards.
