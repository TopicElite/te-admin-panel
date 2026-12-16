# Items from the database

The panel keeps items in its own database (**FiveM Config → Items**) and brings them to a game server in
one of two ways, chosen per server:

- **Database route:** the panel writes the items into the table `te_items` of the server's game
  database and leaves an action in the mailbox of [te_bridge](bridge.md). The bridge hands them to the
  inventory and reports back what the inventory knows. Only the game database is needed, no file access.
- **File route** (default): the panel writes a file into the server's resources over the file access of
  the server (local or SSH) with **Generate on &lt;workshop server&gt;** and carries it on with a deploy request.

The route is set by an admin on **Items → Items in the game database** (one per server).

## How the items reach the inventory

| Inventory | Database route | Active |
|---|---|---|
| ox_inventory (ESX, Qbox) | the bridge writes `te_bridge/generated/ox_items.lua`; the stub in `data/items.lua` loads it | after the next server restart (te_bridge before ox_inventory) |
| qb-inventory (QBCore) | `QBCore.Functions.AddItem`/`UpdateItem` | at once; removed items after the next start |
| ESX without ox_inventory | rows in the table `items` | after the next start of es_extended |

ox_inventory reads its items once at start, on the server and on every client
(`modules/items/shared.lua`); there is no way to add an item while it runs, and its exports only hand out
copies. That is why the bridge writes a file instead of registering items. FXServer lets a resource write
only into its own folder, so the file is `te_bridge/generated/ox_items.lua`, and the stub in
`ox_inventory/data/items.lua` loads it from there. The file belongs to the bridge, never edit it by hand.

Players get the file with te_bridge (`files { 'generated/*.lua' }` in its manifest). The server packs those
files when te_bridge starts, so a file written later reaches players only after te_bridge starts again.
Therefore:

- Start te_bridge **before** ox_inventory in `server.cfg`. The server itself reads the file in any order
  (`LoadResourceFile` reads a resource that has not started yet), so a wrong order shows no warning in the
  server console; the order is for the players, who load the file from the package of te_bridge.
- New items are active after a **server restart**. Restarting te_bridge and then ox_inventory works too, but
  a full restart is safer.
- A publication made while the server is down is written when te_bridge starts, after it packed its files,
  so it needs a second restart. The page *Items in the game database* shows the revision ox_inventory loaded
  and the one the players got, and warns when they differ.
- te_bridge ships no `generated/ox_items.lua`: an update of te_bridge never overwrites the generated file.
- **The first start after you put the stub in place** is a special case. te_bridge writes the file only
  after it has read `te_items`, and by then ox_inventory has loaded without it. With ESX, ox_inventory
  appends the items of the ESX table `items` it does not know to `data/items.lua`, so items you have
  already moved to the panel end up in the stub again, count as hand-made and are shown as conflicts.
  After that first start, remove the appended entries from the end of the stub (or copy the stub again)
  and restart the server; from then on the file exists and nothing is appended.
  The players get the file after this second restart anyway.

### The stub for ox_inventory

ox_inventory has no way to load a second item file on its own, so `data/items.lua` is replaced by a small
loader from te_bridge, the **stub**. Both routes need it with ox_inventory: the database route for
`te_bridge/generated/ox_items.lua`, the file route for `data/te_panel_items.lua` (the panel refuses to write
the item file into `ox_inventory/data/` as long as `data/items.lua` does not name it). Without the stub the
panel's items never reach ox_inventory.

Once, step by step:

1. **Rename** `ox_inventory/data/items.lua` to `ox_inventory/data/te_own_items.lua`. Nothing in it changes:
   the stub loads it as it is, all your items keep working (client functions included), and they count as
   made by hand.
2. **Copy** `te_bridge/stubs/ox_inventory/data/items.lua` to `ox_inventory/data/items.lua`.
3. **Order in `server.cfg`:** `ensure te_bridge` before `ensure ox_inventory` (see above).
4. **Restart the server** and look at the console: `[te_bridge] te_bridge is not started before
   ox_inventory` means the order is wrong; an item named twice prints a warning and the hand-made entry wins.
5. **Check in the panel:** *Items in the game database* shows per server whether the stub is in place
   (*present*), *outdated* (an older stub that loaded `data/te_bridge_items.lua`: copy it again) or
   *missing* (`data/items.lua` does not load the item file of te_bridge). te_bridge reports this with every
   report — after every start and on **Ask for the stock** — also while `te_items` is still empty; until the
   first report the page says *not reported yet*.

On a Linux game server, steps 1 and 2 are (paths as in your `resources/` folder):

```bash
cd /path/to/resources/[ox]/ox_inventory
mv data/items.lua data/te_own_items.lua
cp /path/to/resources/[te]/te_bridge/stubs/ox_inventory/data/items.lua data/items.lua
```

Then move items into the panel one by one: [import](#import-from-an-existing-itemslua) them, write them to the
game database, and delete them from `data/te_own_items.lua`. As long as an item stays there, the hand-made one
wins and the panel shows it as a conflict. Items you add by hand later go into `data/te_own_items.lua` or into
the table of `return merge { … }` at the end of the stub (form `['name'] = { label = '…', … },`); a name in both
keeps the one of the stub. **Keep that table last** in the stub: with ESX, ox_inventory appends items of the ESX
table `items` by replacing the final `}`, and anything after the table would break that.

The stub loads `data/te_own_items.lua` (your former items), `te_bridge/generated/ox_items.lua` (database route,
through `LoadResourceFile`) and `data/te_panel_items.lua` (file route) if they exist; when the generated file is missing and te_bridge is not
started, it warns in the console. When a name is defined by hand and in a generated file, the hand-made one
wins and the console warns; the panel shows the item as a conflict.

When you update ox_inventory by replacing its folder, copy the stub and `data/te_own_items.lua` back.
With ESX, ox_inventory appends items of the ESX table `items` that it does not know to `data/items.lua`;
the stub keeps working with that.

## Publishing

The way of an item on the file route, from the panel to the live server:

1. **Check the paths once per server:** Settings → Servers → (server) → **Open inventory** → *Generated
   files*. The defaults follow the folder in which te_bridge reports ox_inventory on that server
   (`[standalone]/ox_inventory/…` with the ESX recipe, `[ox]/ox_inventory/…` elsewhere); without a report they
   assume `[ox]/ox_inventory`. Use the same paths on the workshop server and the live server (see
   [File paths](#file-paths)).
2. **Mind the shops file:** the path *Shops* **replaces** `data/shops.lua` of ox_inventory when you generate.
   Shops you keep by hand in that file are lost — create them in the panel first, or enter `-` as the path so
   the panel leaves the file alone.
3. **Save** the item (draft), **Generate on &lt;workshop server&gt;** (status *Testing*), restart the workshop
   server and test.
4. **Publish** creates the deploy request for the live server (status *Review*), of type *New* when every item
   in it goes live for the first time, otherwise *Changed*; carrying it out copies the files (status *Published*). Restart the live server afterwards: ox_inventory reads items only at start.

The page **Items in the game database** shows per server what the bridge reported: the inventory, whether
the stub is in place, the revision published, taken over by the bridge and loaded by ox_inventory, and per
item one state:

| State | Meaning |
|---|---|
| active | in `te_items` and the running inventory has it with the same label and weight (ox_inventory: and it loaded that revision) |
| waits for restart | in `te_items`, not yet in the running inventory |
| conflict | in `te_items` and also by hand or in the file of the file route |
| not published | in the panel, not in `te_items` |
| by hand | only in the hand-made file (or in the framework's own list) |

**Write to the game database** works like the test/live steps of the file route:

- On a **test server** it writes every item of the panel, drafts included; drafts become *Testing*.
- On a **live server** it writes exactly the list last written to a test server (the workshop server by
  default, or the one you pick) — what was tested goes live, not what was edited since. *Testing* and
  *Review* of those items become *Published*.

Each publication is a revision in the panel with the full list; **Roll back** writes an older list again as
a new revision. Raw Lua that is plain data (numbers, strings, tables, vectors) goes into the column `data`.
Fields with code (functions, calls) go only where the server allows it (see
[Raw Lua with code](#raw-lua-with-code)); otherwise the item goes with its data part and the history names
the fields that stay by hand.

If the workshop server uses the database route, **Generate on &lt;workshop server&gt;** publishes the items to its
game database instead of writing the item file. It reports *written* only when something really arrived on the
server (a file or the items in its game database); otherwise it says per file what was skipped and why.

**Publish** on the items page creates a deploy request only for files. When the default target takes its items
from the game database, the item file is not part of it — the items go live through **Items in the game
database** on the live server, which keeps revisions and can roll back. If no other file is left (no extension
with an own file is on at the target), no deploy request is created: the panel opens *Items in the game
database* and says so, and the items stay on *Testing* until you write them to the live server there.

Permissions: *Manage items* for the page; writing and rolling back additionally need the permission to carry out
deploy requests on that kind of server (test or live). Only admins change the route.

## Extensions

Besides the inventory, an item can carry values for further scripts: how it is consumed, alcohol, smoking.
Each such script is an **extension**, switched on or off per server under **Settings → Servers → (server)
→ Inventory**:

| Extension | Resource | Editor part | Where the values go |
|---|---|---|---|
| Consumption through ox_inventory | `ox_inventory` | Consumption | into the item itself: `client.status`, `client.anim`, `client.prop`, `client.usetime` (and `consume = 0` when the item stays); ox_inventory passes the status to the framework |
| esx_basicneeds | `esx_basicneeds` | Consumption with animation override | own file, default `[esx_addons]/esx_basicneeds/config_items.lua` |
| devcore_needs | `devcore_needs` | Alcohol | own file, default `[standalone]/devcore_needs/configs/zzz_panel_consumeitems.lua` |
| devcore_smoke | `devcore_smoke` | Smoking | own file, default `[standalone]/devcore_smoke/configs/zzz_panel_smokeitems.lua` |

- **Detection.** te_bridge reports the state of these resources (`GetResourceState`) at its start, whenever
  one of them starts or stops, and on **Detect again**. Until you save, the page ticks what runs as a
  suggestion; a script beats the consumption through ox_inventory, since both would handle the same item.
  Without a report it shows the defaults.
- **Default on a new install:** only the consumption through ox_inventory. Nothing else applies until an
  admin saves the page.
- **Warning, not error:** an extension that is on while its resource does not run is marked on the page.
  Generating still writes its values; they take effect once the resource runs.
- **Conflict:** consumption through ox_inventory and esx_basicneeds cannot both be on.
- **esx_basicneeds: one line in its `fxmanifest.lua`.** The resource loads only `config.lua`; add the panel's
  file directly after it, in the same list (in each list, if `config.lua` stands in several):

    ```lua
    shared_scripts {
        -- … the entries already there …
        'config.lua',
        'config_items.lua', -- items from the panel
    }
    ```

    Without the line the panel stops generating before
    anything is written and names the file. The file **adds** to `Config.Items` of `config.lua`
    (`Config.Items['cola'] = { … }`): your own entries such as `bread` and `water` stay, an item of the same
    name in the panel wins. Restart the resource or the server afterwards.
- **devcore_needs** loads every file in `configs/` in alphabetical order, `zzz_panel_consumeitems.lua` last; no
  manifest change. The file adds to `Config.ConsumeItems` the same way, your own entries stay.
- **Mind the devcore_smoke file:** it writes all four tables (`RollingPapers`, `Lighters`, `CigarettePack`,
  `SmokingItems`) and **replaces** what `configs/items.lua` sets: the references between them (pack →
  cigarette, bud → joint) only hold when the panel knows every item. Smoking items you keep by hand in
  `items.lua` are lost — create them in the panel first.
- **Paths.** Extensions with an own file take a path relative to the resources folder (a `.lua` file, no
  `..`). Before writing, the panel checks that the resource loads the file (see
  [File route](#file-route-the-panel-checks-that-the-file-is-loaded)).
- **Editor.** The item editor shows only the parts of the extensions that are on for the workshop server or
  the target of publishing. Values of parts it does not show stay stored when you save; switching the
  extension on again brings them back.
- **Generating** skips switched-off extensions and says so in the result and in the history, with the
  number of items that carry values for them.

Every change on the page is logged in the audit log (**Settings → Log**). Only owners and admins open it.

## Raw Lua with code

Raw Lua is a block of fields added to the item definition (permission *Edit raw Lua*). Plain data always goes
out. Fields with code — `buttons = { { action = function(slot) … end } }`, `client = { add = function() … end }`,
calls like `GetHashKey('x')` — go only where the server allows it:

- **Setting:** *Allow raw Lua with code* on the same page, **off** by default. Only owners and admins switch
  it on, after confirming the warning: the code runs on the game server and, in the `client` part, on every
  player's computer. Anyone with *Edit raw Lua* can then run code there. The change is logged.
- **Syntax check on save:** the panel parses raw Lua (Lua 5.4 with the CfxLua additions: backtick hashes,
  `+=` & co., `?.`) without running it, and refuses broken Lua with the line. It needs no Lua runtime in the
  panel and gives the answer while you edit; te_bridge compiles the code again with the real `load` before
  writing (database route), which stays the authority.
- **Guarded blocks:** each item with code is written into its own block in `te_bridge/generated/ox_items.lua` (database
  route) or `te_panel_items.lua` (file route). The block compiles and runs only that item's code; when it
  fails, the item is left out and named in the console of the server or client. On the server the bridge
  also reports it (`code_error` in `te_item_report`, shown on the item page). The other items load.
- **Setting off:** saving an item with code warns that its functions stay by hand in `data/items.lua`; the
  data part goes as usual and the history names the withheld fields.
- **Live** gets the list last published to the test server, with its code only when the live server allows
  code too.
- Only ox_inventory runs item code. With qb-inventory or ESX without ox_inventory the bridge registers the
  data part and ignores the code (noted in the result).

## Import from an existing items.lua

1. Start the server with te_bridge. After ox_inventory started, the bridge reports every item it knows,
   reading `data/items.lua` and `data/te_own_items.lua` in an empty environment (no code of the file can reach anything).
2. On the page, items that exist only by hand and contain no functions can be ticked and taken over as
   drafts. Columns become fields, everything else raw Lua (needs the permission *Edit raw Lua* when there is any).
   Items with functions are marked and stay by hand.
3. Write them to the game database, remove them from `data/te_own_items.lua` or `data/items.lua` (otherwise
   they show as conflict), restart. The next report shows them as active.

## File route: the panel checks that the file is loaded

Before writing, the panel checks every generated file: the resource must exist (an `fxmanifest.lua` on the
path) and load the file — an entry of its manifest matches it (`'config/*.lua'`, `'configs/**'`, the exact
path). In `ox_inventory/data/` a file other than ox's own must be named in `data/items.lua` (the stub). A
missing resource skips the file (the script is not installed); a resource that does not load the file
stops the whole run before anything is written. The panel never overwrites `data/items.lua`. The files of the
[extensions](#extensions) are written only for extensions that are on, at the path set per server.

### File paths

Where the generated files go is set per server under **Settings → Servers → (server) → Open inventory →
Generated files**, relative to the resources folder:

| File | Default |
|---|---|
| Items (file route) | `<folder of ox_inventory>/data/te_panel_items.lua` |
| Shops | `<folder of ox_inventory>/data/shops.lua` — **replaces** ox_inventory's own `data/shops.lua` |
| Buyback shops | none |
| Crafting | none |

The folder of ox_inventory is the one te_bridge reports for that server (from `GetResourcePath`, relative to
the resources folder, for example `[standalone]/ox_inventory`); the page names it above the table. As long as
te_bridge has not reported it (no game database, te_bridge not running yet), the defaults assume
`[ox]/ox_inventory` and the page says so — **Detect again** asks te_bridge to report.

Buyback shops and crafting have no standard script, so they have no default: set the path of your script's
config (for example `[scripts]/my_buyback/config_shops.lua`), otherwise the file is not written and **Publish**
refuses with a hint. An empty field takes the default, `-` writes the file nowhere on this server (generating then says so once, it is not listed as skipped). A deploy
request copies the same relative path from the source to the target, so use the same path on both servers; the
path of the source (the workshop server) goes into the request. **Restart script** on the buyback and crafting
pages restarts the resource the path lies in (the first folder that is not a `[category]`).

The defaults themselves come from `config.items.ox-items-relative-path`, `config.items.shops-relative-path`,
`config.items.sellitems-relative-path` and `config.items.crafting-relative-path` (environment
`CONFIG_ITEMS_*`); in a default that contains the folder `ox_inventory`, everything up to it is replaced by the
reported folder. Order: a path saved for the server, then the default in the reported folder, then the
configured default.

## Item images

Item images are `<item name>.png`, with the case of the item name (`bread.png`, `WEAPON_PISTOL.png`). Where
they are is a setting: **Settings → Item images**. The panel shows them from there (items page,
character, vehicle and stash inventories, bundles), uploads go there, and te_staff gets the matching address
for the game. **Test connection** loads one known image (`item-images.test-image`, default `water`) the
way the panel would.

| Source (`item-images.source`) | Where the images are | Panel shows | Upload | In the game |
|---|---|---|---|---|
| **Panel** (`panel`, default) | `<data-dir>/items` | `/item-images/<file>`, without sign-in | yes | `setr inventory:imagepath "https://<panel>/item-images"` in `server.cfg`; needs `panel.base-url` |
| **Own web server** (`web`) | below `item-images.web.base-url` (https only), e.g. `https://items.example.com/<file>` | straight from the web server | only with a write path, otherwise display only | the same address; set `inventory:imagepath` to it |
| **Inventory on the game server** (`ox-inventory`) | the inventory's image folder on a game server: `ox_inventory/web/images` or `qb-inventory/html/images` | `/item-images/<file>`, read from the server for signed-in users and cached for ten minutes | yes, through the file access of that server | `nui://<resource>/<folder>/`, e.g. `nui://ox_inventory/web/images/`; te_staff takes the file name of each item from the inventory (qb-inventory names some images differently from the item) |

- **Inventory on the game server:** `item-images.ox.server` names the server (empty = the main server, where
  people play); `item-images.ox.folder` is relative to its `resources/` folder, default
  `[ox]/ox_inventory/web/images`, for QBCore `[qb]/qb-inventory/html/images`.
  The test looks for `ox_inventory/web/images` in the category folders when the folder is not there, and
  checks that the manifest of ox_inventory serves it. New files reach the players only after ox_inventory
  (or the server) restarts: FiveM sends resource files when the resource starts.
- **Write path of a web server:** `item-images.web.upload-server` (a server with file access) and
  `item-images.web.upload-folder` (relative to that server's data folder, where `server.cfg` is). Your web
  server must serve exactly that folder under the base address. Without both, the items page says that
  uploads happen on the web server and hides the upload field.
- **Checks:** file names are plain (`[A-Za-z0-9_.-]`, no leading dot, image extension), uploads must be a
  real PNG; the panel never writes outside the image folder and never creates a missing folder on a server.
  The web server address cannot carry a user, `?` or `#`. Page images may come from any https host already
  (the content security policy allows `img-src *`), so no further header is needed.
- **te_staff** fetches the address through te_bridge (`fetchItemImageBase`, `GET /api/fivem/server/item-images`)
  at start and every five minutes and accepts only `https://` and `nui://` addresses. Without an answer, or
  with the source "Panel" and no `panel.base-url`, it uses the images the inventory names itself (te_bridge
  `getItems`), else `nui://ox_inventory/web/images/`.

## Tables

`te_bridge` creates its tables at every start from `te_bridge/sql/items.sql`; the database user of
oxmysql needs the `CREATE` permission. See [bridge.md](bridge.md#tables-mailbox-and-items) for the mailbox and
the state table.

| Table | Purpose |
|---|---|
| `te_items` | name, label, weight, stackable, close on use, description, degrade, image; further fields of the inventory as JSON in `data` (vectors as `{"__vec":[x,y,z]}`); `revision` = publication that last changed the row; `code` = the fields with code, only where the server allows [raw Lua with code](#raw-lua-with-code) |
| `te_item_report` | written by the bridge after the inventory started and after every reload: whether the inventory knows the item now, and whether it is defined by hand, in the file of the panel or in `te_items`; `code_error` = why the code of the item did not load |

In the panel database, `item_route` holds the route per server and `item_publication` every publication;
`item_extension_setting` the extensions per server (no row = default), `item_code_setting` the code
setting per server and `item_file_setting` the paths of the generated files per server (no row = default, an
empty path = not written). te_bridge keeps the reported resource states in `te_bridge_state` (`resources.state`, `resources.paths` = the
folders relative to the resources folder, `resources.scanned_at` in epoch seconds, `resources.watch`).

## Not yet

Shops, sell shops, recipes and garages still take the file route only.
