# Game content: items, shops, buyback, crafting

Under **FiveM config** you maintain content that applies to the **whole server**: items, shops, buyback
shops and crafting. The panel generates the resources' configuration files
from your input; you do not write Lua by hand.

| Page | Menu | Takes effect |
|---|---|---|
| Items, shops, buyback, crafting | **FiveM config → Items** / **Shops** / **Buyback** / **Crafting** | only after the [status workflow](#workflow) (draft → test server → deploy request) |

!!! warning "Affects every player"
    A change here applies to everyone on the server. Always test it on the workshop server before you
    publish it.

## Status workflow: from draft to live { #workflow data-rights="canManageItems canManageShops canManageCrafting" }

Every entry (item, shop, recipe, garage …) carries a coloured status badge. Each of these pages has the same
action bar at the top right. The **workshop server** is the test server an admin set up for this; its name
appears in the buttons.

| Status | Meaning |
|---|---|
| **Draft** | Saved in the panel, not active on any server. |
| **Testing** | Written to the workshop server and testable there. |
| **Review** | Published: a deploy request exists and waits for the transfer. |
| **Published** | Transferred to the target server of the deploy request, so it is live. |

1. **Save** → status **Draft**. Nothing changes on the server.
2. **Generate on ‹workshop server›** → writes all drafts of the page to the workshop server, status
   **Testing**. Then restart (see [below](#restart)) and test in game. The message names the files written;
   if nothing could be written (for example no path set for buyback or crafting on that server, or the script
   is not installed), it says so per file and nothing becomes Testing.
3. **Publish** → takes only what is on **Testing**, sets it to **Review** and creates a deploy request. If
   nothing is on Testing, the dialog refuses: generate first. If the target server takes its items from the game
   database, no deploy request is needed for them: the panel opens [Items in the game DB](#items-database),
   where you write the tested list to the live server. On the items page the deploy request is of the kind
   **New** when only items go out that were never live, **Removed** when only deletions go out, otherwise
   **Changed**; the other pages always use **Changed**.
4. Whoever may transfer deploy requests transfers it to the target server → status **Published**. More under
   [Deploy requests](deploy.md).

!!! tip "Collect first, then test"
    Only **Generate on ‹workshop server›** writes to a server, saving does not. So you can prepare several
    changes as drafts and then test and publish them together.

**Deleting** takes the same route: a deleted entry disappears from the draft, from the workshop server with
the next generate and from live with the next publication. The publish dialog lists it in red as “Deleted”. A
deleted item also disappears from every shop, buyback and recipe.

Required fields (item name, shop key, result item, category …) and number fields are checked when you save
and again when you generate. If something is missing or not a number, the panel refuses with a message and
writes nothing, so no broken server file is created.

### Restarting { #restart data-rights="canRestartTestServer admin" }

Next to the generate button sits the matching restart, always on the workshop server:

| Page | Button | What happens |
|---|---|---|
| Items, shops | **Restart ‹workshop server›** | The whole server restarts (about a minute) and all players are dropped. Needed because ox_inventory reads items and shops only at start. The dialog shows who is online: ask these players first. |
| Buyback, crafting, garages | **Restart script** | Only the buyback, crafting or garage script restarts (the resource the file path of this page lies in). Takes seconds, nobody loses the connection. |

After the deploy, restart the live server as well: it reads the new items and shops only at start.

Where the files go on each server (buyback and crafting have no default path) is set by an admin under
**Settings → Servers → (server) → Open inventory → Generated files**. The defaults follow the folder in which
te_bridge reports ox_inventory on that server. The shops file **replaces** `data/shops.lua` of ox_inventory:
shops kept by hand in that file are lost, so create them in the panel first.

### Changelog when publishing { #changelog }

The **Publish** dialog shows what goes along and asks for the changelog:

- **One point per line**, at most 10 points of 200 characters each.
- Switch **🔒 Internal only**: on = the points appear only in the team log; off (default) = they appear in
  the changelog for players.
- The **note for the deploy team** is optional, for example which script has to restart after the transfer.

You can still change the changelog text and its visibility later in the deploy list.

## Items { #items data-rights="canManageItems" }

Under **FiveM config → Items** you maintain all inventory items (ox_inventory). On the left the list with
search (name or label), sorting and filters (consumption, alcohol, smoking, draft, testing, review, published), on the
permission the editor.

### Creating and editing an item { #items-edit }

1. **+ New** opens the dialog: **Name (key)**, only lower-case letters, digits, `_` and `-` (for example
   `bread`), and **Label** (display name). **Create** makes a draft.
2. In the **Basics** block: **Label**, **Weight**, **Decay (minutes, optional)**, **Description
   (optional)**, **Stackable** and **Close inventory on use**.
3. Depending on the item, fill in the sections for consumption, alcohol or smoking (see below).
4. **Save**. **Delete** asks first.

!!! tip "Unsaved changes"
    The panel keeps unsaved input per item in this browser tab. When you open the item again, “Unsaved changes
    restored” appears and a yellow dot marks it in the list. **Discard** resets the form to the saved state.
    Reloading with `F5` discards the drafts of all items in this tab.

### Consumption, alcohol and smoking { #items-consume }

Which sections you see depends on which item extensions are switched on for the workshop and the target
server, for example **Consumption (ox_inventory)** or **Consumption (esx_basicneeds)**, **Alcohol
(devcore_needs)**, **Smoking (devcore_smoke)**. Sections of switched-off extensions are hidden; their stored
values stay. Admins switch them on and off; see [Items from the database](../items.md).

- **Consumption:** tick **Consumable (food/drink)** and choose the **Type**. The panel prefills empty fields
  (status, prop, animation) with defaults; existing values stay.
- You enter **hunger and thirst** as a **percentage** (step 0.1): 100 % is a full bar, 30 % fills almost a
  third. Below the field you see the value that ends up on the server (for example “equals 300000”). For
  consumption it applies once per use, for alcohol per sip or bite. If you save without touching the field,
  the value stays exactly as it was.
- **Smoking:** first choose the **Category** (smokable, cigarette pack, lighter, rolling paper), for a
  smokable also the **Kind**. Then you only see the matching fields; empty ones are prefilled with the values
  of an existing item, and whatever stays empty gets the default shown in grey when generating. Exceptions:
  an empty effect (stress, high, armour) means “no effect”, an empty cough field means “never”.
- References to other items (pack content, refillable with, bud → joint) must point to an existing item,
  otherwise saving is refused.
- The fields for animation and positions (anim override, prop & anim, positions/particles/animations) are
  only needed if a prop should sit differently in the hand. They accept data only: numbers, strings, tables
  and `vec3(…)`, no code.

### Item image { #items-image }

Above the editor you upload an image: **PNG** only, saved as `<name>.png`. The preview shows the current
image. Where it is uploaded to is set by an admin; if uploading is not possible there, a note replaces the
field. New images in the ox_inventory folder only show in game after ox_inventory restarts.

### Items in the game DB { #items-database }

Per server, an admin can switch from the file route to the **database route**: the panel then writes the
items into the game database and `te_bridge` hands them to the inventory. The **Items in the game database** button
at the top of the items page opens the overview per server:

- **Route of the items on this server:** file or database (te_bridge). Only admins can change it.
- **te_bridge on this server:** which inventory was detected and which revision is published, applied and
  (with ox_inventory) loaded. **Hand over again** and **Ask for the stock** send a request to te_bridge; the
  requests are listed below with their result.
- **Write into the game database:** on a test server **all** panel items go out, drafts included (they
  become “Testing”). On a live server exactly the list that last went to the chosen test server (**Source
  (test server)**) goes out, and the items become “Published”. For this you also need the permission to transfer
  deploy requests to this kind of server.
- **Items on this server:** the state per item, for example *active*, *waiting for restart*, *conflict*
  (also maintained by hand or in the file) or *maintained by hand*. Hand-written entries without functions
  can be pulled into the panel once as drafts with **Take over selected**; afterwards remove them from the
  inventory's file, otherwise the conflict stays.
- **History:** every publication as a revision. **Roll back** writes an old state as a new revision.

!!! note "Only after a restart"
    With ox_inventory, items from the game DB only take effect after a server restart (te_bridge before
    ox_inventory). If the workshop server uses the database route, **Generate on ‹workshop server›** writes no
    item file but publishes the items to its game DB.

Setup, stub and extensions per server are described on the operator page [Items from the
database](../items.md).

## Shops { #shops data-rights="canManageShops" }

Under **FiveM config → Shops** you maintain the ox_inventory shops where players buy.

1. Pick a shop on the left or create one with **+ New** (required field **Shop key**, plus **Name
   (display)**).
2. **Inventory:** one line each with **Item · Price · Grade · Metadata**. Grade is the minimum job grade
   (empty = visible to everyone), metadata are free extra fields as `key=value`, several separated by `;`,
   for example `registered=true; serial=PD`.
3. Add **Locations (ped)**, **Target zones**, **Job groups** (job · grade), blip and **Vending machine
   models** as needed, then **Save**.

ox_inventory reads shops only at start: after generating, restart the whole workshop server.

## Buyback { #buyback data-rights="canManageShops" }

Under **FiveM config → Buyback** you maintain the buyback points: which items the server
*buys* at which price.

1. Pick or create a buyback shop (required field **Shop key (id)**, plus **Label**).
2. Set **Ped model**, **Scenario**, **Heading**, the coordinate and **Show blip**.
3. Enter the items with their price under **Buyback — item + price**, then **Save**.

!!! note "Currency"
    Choose **Cash** or **Black money**. With black money the proceeds land in the inventory as the item
    `black_money`. The buyback knows no other currencies (bank, for example).

!!! warning "Prices from a price catalog"
    If the page says “Prices come from the economy catalog” (script module economy), saving creates a catalog
    revision for changed prices. They only reach the game through **Apply** in the catalog. Without the permission
    to change catalog prices, prices the catalog knows stay unchanged when you save.

## Crafting { #crafting data-rights="canManageCrafting" }

Under **FiveM config → Crafting** you maintain the crafting system on two tabs:
**Categories & recipes** and **Workbenches**. Expand an entry to edit it.

1. **+ Category:** key and label. It groups recipes and is used by workbenches.
2. **+ Recipe** (inside a category): **Item (result)** and **Category** are required, plus **Amount** (or
   min/max), **Time (s)**, **Success (%)** and the **Ingredients** as lines of item + amount.
3. **+ Workbench:** **Name**, coordinates X/Y/Z, the **Categories** available there and **Allowed jobs**
   (empty = all).

Recipes whose category no longer exists are listed separately with a note: create the category or correct the
recipe's category.

## Live configuration { #live-config }

Some scripts take whole blocks of settings (HUD layouts, merchants, bank …) straight from the game database instead of a file:
**FiveM config → Live configuration** (`/fivem/config`). The page appears as soon as a script module uses it and you may
edit one of its blocks; owners and admins see every block.

- **Route per server.** Each block has a route per server: *File* (as before: generate, deploy request, restart)
  or *Game database (live)*. Only admins switch it. Publishing works only on the database route.
- **Test server:** *Publish* writes the panel's working state as a new revision. te_bridge tells the script right
  away; it checks every value and takes the revision without a restart.
- **Live server:** *Publish* takes exactly the revision last published to the chosen test server — what was tested
  goes live, not what someone changed since.
- **Rights:** the right of the block (e.g. managing garages) plus the right to transfer deploy requests to that kind
  of server (test or live). Owners and admins may always.
- **Emergency:** owners and admins may put the working state straight onto a live server. It has its own section
  *Emergency (admins only)* below *Publish*, needs a reason and is marked as *Emergency* in the history and the audit
  log.
- **State:** *Counts* is the revision in force, *Taken by the resource* what the script really loaded. If it refused
  a revision (an invalid value), the page shows why; the script keeps the previous one. Some scripts (te_hud,
  te_crafting) take a revision without its invalid entries instead: the page then lists what was left out.
- **History and rollback:** every publication stays with time, author and comment. *Roll back* publishes an older
  revision again as a new one (not the one that applies already); *Back to the file* hands control back to the
  script's own config file.
- **Channel not set up:** if the game database of the chosen server lacks the tables of te_bridge, the page names them
  instead of showing an empty list. Start te_bridge 1.2.0 or newer once on that server; it creates them.
- **Scripts without a module** (e.g. the te_hud presets): their blocks appear as *Without module* as soon as the script
  wrote one into the game database of the chosen server. You edit the content as JSON — the script checks every value
  and keeps its previous revision if it refuses one. Revisions saved in game show as *Saved in game* with the admin who
  saved them, and you can roll back to them. The right is the right to transfer deploy requests (test or live).
- **JSON field:** it colours the content, numbers the lines and names the line and column of the first mistake while you
  type; a click on the message goes there. *Format* indents the whole text without changing a value and can be undone.
  **Tab** indents, **Shift**+**Tab** takes it back; press **Esc**, then **Tab**, to
  leave the field with the keyboard. Content with a mistake is not sent.
- **Changed meanwhile:** if someone published or saved in game after you loaded the page, the panel writes nothing
  and asks you to reload; your change is not lost silently over a newer one.

## Raw Lua { #raw-lua data-rights="canEditItemRawLua admin" }

Items, shops, buyback shops and garages have a field **Raw Lua (for special cases, mostly empty)**. It goes
into the generated file unchanged and is meant for rare cases the fields do not cover.

- Without the permission you do not see the field, and an existing value stays unchanged when you save.
- For items, saving refuses a syntax error and names the line.
- For items, plain data goes everywhere. Fields with functions only go to servers where an admin allowed
  “raw Lua with code”; the editor tells you where that applies (see [Items from the database](../items.md)).
