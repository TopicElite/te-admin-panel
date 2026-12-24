# te_bridge

`te_bridge` is the FiveM resource that connects a game server to the TE Admin Panel. It is the only
resource that talks HTTP to the panel, and it offers one framework-neutral API for ESX, QBCore and
Qbox. The in-game staff menu `te_staff` is built on it; any other script may use it the same way.

te_staff is optional and has its own page: [te_staff](te-staff.md). Without it the bridge, the panel and all its
pages work; only the routes for functions of te_staff itself answer `503`.

```
panel  ⇄  te_bridge (HTTP, signed)  ⇄  exports  ⇄  te_staff and other scripts
                     │
                     └── es_extended | qb-core | qbx_core, oxmysql, ox_inventory | qb-inventory | qs-inventory
```

The exports for other scripts, the request signature and the routes of the bridge are described in
[Bridge interface](bridge-api.md).

## Install

### Get te_bridge

| Panel version | Where te_bridge comes from |
|---|---|
| a release | the asset **`te_bridge-<version>.zip`** on the [releases page](https://github.com/TopicElite/te-admin-panel/releases), next to the JAR, with its `.sha256`. Take the one of the version your panel runs: panel and bridge of one release belong together |
| before the first release, or a build from a checkout | the folder **`te_bridge/`** of the repository, from the same checkout as the panel |

The archive holds the folder `te_bridge/` itself: unpack it into the `resources/` folder of every game
server (any subfolder such as `resources/[te]/` works). Keep the folder name `te_bridge`, other resources
call it by that name. The resources of the modules jobs and world come the same way, as
`te_jobs-<version>.zip` and `te_world-<version>.zip` ([jobs and world](jobs-world.md)); you only need them
when you use those modules. The staff menu comes as `te_staff-<version>.zip` ([te_staff](te-staff.md)).

More game resources that use te_bridge are in their own repository [te-scripts](scripts.md), each with its own release:

- Vehicle scripts (`te_carwax`, `te_transport`, `te_carsteal`, `te_garage`, `te_mechanic`, [vehicle scripts](vehicle-scripts.md))
- HUD and radio (`te_hud`, `te_radio`, [HUD and radio](hud-radio.md))
- Housing (`te_housing`, [housing](housing.md))
- Leisure (`te_arena` with its map `te_paintball_arena`, `te_humanelabs`, `te_wildlife`, [leisure](leisure.md))
- Phone and tablet (`te_phone`, `te_apps`, `te_tablet`, [phone](phone.md))
- Economy (`te_economy`, `te_coinshop`, `te_creatorcode`, `te_banking`, `te_sellshop`, `te_crafting`, [economy](economy.md))

To update, replace the folder and keep your own files: `config/config.lua` and anything you put into
`custom/` ([settings](#settings)). Neither is in the archive. *Since panel 1.2.0* the panel does this for you on a
test server and takes a tested update over to a live server ([updating te resources](installation.md#updating-resources));
it also keeps what a resource lists in [`te_update_keep`](bridge-api.md#update-keep).

### Connect it

1. `te_bridge` needs `oxmysql`. In `server.cfg`, only secrets and connection data (always `set`, never `setr`: a `setr`
   convar is sent to every client, and the bridge warns in the console when it finds one of these there):

   ```
   set te_bridge_url "http://127.0.0.1:8080"         # where the game server reaches the panel (table below)
   set te_bridge_key "<bridge key of this server>"   # from "Generate key" on the server page of the panel
   set te_bridge_allowed_ips "127.0.0.1"             # from where the panel calls the bridge (comma separated)
   ensure oxmysql
   ensure te_bridge
   ensure ox_inventory                               # if you use it: after te_bridge, or players miss the panel's items
   ```

   **Order:** `ensure te_bridge` goes right after `oxmysql` and **before** the inventory and the scripts that
   use it, not appended at the end of the file (a framework started after it is still found). With ox_inventory this is required: players get
   the panel's items only if te_bridge starts first, and the server console shows no warning when it does not
   ([items](items.md#how-the-items-reach-the-inventory)). If `server.cfg` already starts ox_inventory (or a
   folder holding it, such as `ensure [ox]`), move that line below `ensure te_bridge`.

   Save `server.cfg` and every other `.cfg` as **UTF-8 without BOM**. Windows PowerShell's `Set-Content`
   and `Out-File` write a BOM in front of the first line; FXServer then reads it as part of the first word,
   answers `No such command set` (with an invisible character before `set`) and skips that line. Use an editor with "UTF-8" (not
   "UTF-8 with BOM"), or in PowerShell 7 `Set-Content -Encoding utf8NoBOM`.

   The key: open the server in the panel (**Settings → Servers**) and press **Generate key**. The panel
   makes 32 random bytes (64 hex characters), stores them encrypted like every secret and shows the line
   `set te_bridge_key "…"` once, to copy into `server.cfg`. A key of your own (`openssl rand -hex 32`)
   entered in the field works the same.
2. In the panel under **Settings → Servers**, set the bridge address, usually
   `http://<game server>:30120/te_bridge` (and the key, unless you generated it there), then press **Test
   connection**. It checks both directions: **Bridge** (the panel calls the bridge; the answer names the
   bridge version, the framework, the inventory and whether te_staff runs) and **Bridge to panel** (the
   bridge calls the panel back with its `te_bridge_url`). The page then lists under **Detected in game**
   which script each [integration area](bridge-api.md#integrations) uses.

Which addresses to enter depends on where panel and game server run: [the next
section](#which-address-goes-where) has them per setup, and [the checklist](#checklist-both-directions)
goes through both directions step by step.

Convars hold only secrets and connection data; every other setting is in `config/config.lua`
([settings](#settings)). The convars are read when te_bridge starts. After changing one, restart the server, or enter the same
`set` line in the server console and then `restart te_bridge`.

| Convar | Default | Meaning |
|---|---|---|
| `te_bridge_url` | `http://127.0.0.1:8080` | address of the panel |
| `te_bridge_key` | empty | key of this server; without it every request is refused |
| `te_bridge_allowed_ips` | `127.0.0.1` | addresses that may call the bridge; `*` allows any (the signature is still checked) |
| `te_bridge_cheaterstats_token` | empty | CheaterStats lookup for te_staff when the panel cannot answer a connect check |
| `te_bridge_log_webhook` | empty | Discord webhook for log entries without a webhook of their own ([Discord log](#discord-log-and-team-actions)) |
| `te_bridge_log_webhook_<category>` | empty | Discord webhook of one category, e.g. `te_bridge_log_webhook_menu`; read for every entry, no restart needed |

### Which address goes where

Four values, two on each side. `te_bridge_url` and the **bridge address** say where to send a request;
`te_bridge_allowed_ips` and the **further allowed senders** say from where a request may come (see the
[next section](#panel-in-docker-behind-nat-or-a-proxy) for why they differ).

| Setup | `te_bridge_url` (game server) | Bridge address (panel) | `te_bridge_allowed_ips` (game server) | Further allowed senders (panel) |
|---|---|---|---|---|
| **One host, no containers** (panel as JAR) | `http://127.0.0.1:8080` (the panel's port) | `http://127.0.0.1:30120/te_bridge` | `127.0.0.1` (default) | none |
| **Panel in Docker, game server directly on the same host** | `http://127.0.0.1:<PANEL_PORT>`: the port Compose publishes on `PANEL_BIND`, default `127.0.0.1:8080` | `http://host.docker.internal:30120/te_bridge`; on Linux this needs `extra_hosts: ["host.docker.internal:host-gateway"]` for the service `panel` ([installation](installation.md)) | the address te_bridge sees the panel as, usually its address in the Compose network (`172.x.0.y`); **Test connection** names it | the gateway of the Compose network (`172.x.0.1`): **Allow this sender** |
| **Panel and game server each in a container on one host** | Docker Desktop: `http://host.docker.internal:<PANEL_PORT>`. Linux: a port published on `127.0.0.1` cannot be reached from another container; put both containers into one Docker network and use `http://panel:8080` | in one network: `http://<container of the game server>:30120/te_bridge` | the panel's address in that network; **Test connection** names it | in one network usually none; otherwise the address **Requests of the bridge** shows |
| **Separate machines, panel behind a reverse proxy** (the normal setup) | `https://panel.example.com`: the panel's public address (`PANEL_BASE_URL`) **as the game server reaches it** — with split DNS or both in containers, the address that works from the game server | `http://<public address of the game server>:30120/te_bridge` | the address the panel's host goes out to the internet with | none, if the proxy is in `PANEL_TRUSTED_PROXIES` and the game server sends from the address of its bridge address; otherwise **Allow this sender** |
| **Reverse proxy as a container or behind NAT** (proxy container, Docker Desktop, rootless Docker) | as in the row above | as in the row above | as in the row above | the address **Requests of the bridge** shows — often the **gateway** of the proxy's Docker network, which is also the address of every other client: allowing it no longer tells senders apart, then only the signature protects the bridge |
| **Game server behind port forwarding or NAT** (another container, a router, a host that publishes FXServer on another port) | as in the row of your setup above | `http://<address the panel reaches the game server at>:<published port>/te_bridge`: the port forwarded to FXServer's `30120`, not `30120` itself | the address te_bridge sees the panel as, behind NAT usually the forwarding host or gateway; **Test connection** names it | the address **Requests of the bridge** shows: **Allow this sender** |
| **Separate machines in one network or VPN**, no proxy | `http://<address of the panel's host>:<PANEL_PORT>` (with Docker, `PANEL_BIND` must not be `127.0.0.1`) | `http://<address of the game server in that network>:30120/te_bridge` | the panel host's address in that network | usually none; with NAT in between the address **Requests of the bridge** shows |

`30120` is the default port of FXServer; take yours if you changed it, and the published one if a port
forwarding is in between (the bridge address is always seen from the panel). `te_bridge_allowed_ips` takes
single addresses only, no networks. The address of a container can change when it is created anew; if
the bridge then refuses the panel, **Test connection** names the new one.

### Checklist: both directions

Go through it in this order; each step says how you see that it worked.

1. **Resource in place.** `te_bridge` (with `oxmysql`) in `resources/` and `ensure te_bridge` in
   `server.cfg`, before `ensure ox_inventory` ([order](#connect-it)). *Check:* the console prints `[te_bridge]` lines at start, and no `no key set` warning
   once step 3 is done.
2. **Panel knows the bridge.** **Settings → Servers** → the server: **Bridge: address** from the table,
   save.
3. **Key on both sides.** **Generate key** on the server page, the shown line `set te_bridge_key "…"`
   into `server.cfg`.
4. **Game server knows the panel.** `set te_bridge_url` and `set te_bridge_allowed_ips` from the table
   into `server.cfg`. Not sure about the allowed address? Leave `127.0.0.1`: step 6 names the right one.
   Restart te_bridge (or the server).
5. **Test connection** on the server page.
6. **Direction panel → bridge, row Bridge.**
   - *Green* (`te_bridge …, framework: …`): done.
   - `te_bridge sees the panel as <address>`: add that address to `te_bridge_allowed_ips`, restart
     te_bridge, test again. The game server console says the same (`request from <address> refused`).
   - `Signature rejected`: the key differs on the two sides, or the clocks are more than two minutes apart.
   - A timeout or `Connection refused`: bridge address, port or firewall of the game server.
7. **Direction bridge → panel, row Bridge to panel** (only tested once step 6 is green).
   - *Green* (`The bridge reaches the panel, request taken (sender …)`): done.
   - `The panel refuses the sender <address>`: under **Requests of the bridge** on the same page press
     **Allow this sender** (or enter the address or its network under **Bridge: further allowed senders**),
     test again.
   - `The bridge does not reach the panel at …`: `te_bridge_url` is wrong for this setup (table above), or
     the panel's port is not reachable from the game server.
   - On every server but the main server (test server or a second live server), `reports are taken only from the
     main server` is fine.
8. **Running.** The server page shows `Last request taken` under **Requests of the bridge**, the dashboard
   shows no card about a refused bridge, and the game server console shows no `refuses the address` or
   `request from … refused` lines.

### Panel in Docker, behind NAT or a proxy

Both sides check the address the other side sends from, in addition to the signature:

| Direction | Checked by | Allowed |
|---|---|---|
| panel → bridge | te_bridge | the addresses in `te_bridge_allowed_ips` |
| bridge → panel | panel | the host of the **bridge URL** of the server (an IP as written, a host name resolved) and the **further allowed senders** of the server |

On one host without containers both are `127.0.0.1` and nothing needs to be done. Otherwise each side sees
the other one under an address that is often not the one you entered:

- **Panel in Docker, game server on the host.** The bridge URL is `http://host.docker.internal:30120/te_bridge`,
  but the bridge's requests reach the container from the gateway of the Compose network (for example
  `172.21.0.1`), not from the address `host.docker.internal` stands for. The panel refuses them with `403`.
- **NAT or VPN between the machines.** The panel sees the address of the router or tunnel.
- **Reverse proxy in front of the panel.** The panel sees the proxy unless it is listed in
  `PANEL_TRUSTED_PROXIES` ([installation](installation.md)); then it sees the address the proxy reports.
  Fix that first, it also concerns the rate limits and the logs. If the proxy itself only sees a NAT
  address or gateway (a proxy container with Docker Desktop or rootless Docker), that is what it reports
  for the bridge and for every browser alike: the sender check then distinguishes nothing, and the
  signature is what keeps others out.

You do not have to guess the address. Every refused request that carries a valid signature is shown on
the server page under **Requests of the bridge**, with time, sender address and reason; the dashboard shows
a card to owners and administrators, and **Test connection** reports it under **Bridge to panel**. When the
reason is the sender, the button **Allow this sender** adds exactly that address to the **further allowed
senders** of the server. You can also enter addresses or networks there yourself (comma separated, at
least `/16` for IPv4 and `/48` for IPv6), e.g. the whole Compose network `172.21.0.0/16`. te_bridge keeps
the refused reports and sends them once the address is allowed.

In the other direction, te_bridge answers a request from an address that is not in `te_bridge_allowed_ips`
with `403` and that address, and **Test connection** shows it under **Bridge** (`te_bridge sees the panel
as …`). The console of the game server names it once as well (`request from … refused`). With the panel in
Docker it is usually the panel's address in the Compose network or the Docker host's address on the network
the game server listens on. Add it to `te_bridge_allowed_ips`.

What stays the same: every request must carry a valid signature with the server's key, whatever its
address. Only a request signed with the right key can put an address onto the server page, and only an
owner or administrator can allow it. Requests from an address that is not allowed are never answered,
also not for another server.

### Restarting te_bridge { #restarting-te-bridge }

FXServer stops every resource that names te_bridge in its `dependencies` (te_staff, te_jobs, te_world and the
other te_ resources) when te_bridge stops, but `restart te_bridge` never starts them again: it is a `stop` and a
`start` of te_bridge alone. te_bridge therefore remembers which of them went down with it and starts exactly those
again once it runs; the console says `started again after the restart of te_bridge: …`. A resource you stopped
yourself before stays stopped, and a server start never starts anything this way (the list lives only as long as
the server process). A resource that fails to start is named in the console; start it with `ensure`.
The same goes for another resource that te_ resources need: `restart te_garage` takes te_mechanic down, te_bridge starts
it again 2 seconds later (`started again after the restart of te_garage: te_mechanic`).
To leave them stopped, set `restartDependents = false` in `config/config.lua`.

With players in the game, te_bridge first waits until it runs again on every player's client: a client that starts
te_staff & co. before te_bridge cannot load them (`Failed to load script @te_bridge/imports/lib.lua`,
`No such export … in resource te_bridge`). It waits at least 2 seconds and at most `restartDependentsWait` seconds
(default 15, `0` = no wait); without players it starts them at once. The console says how many players it waits
for and, after the time-out, which player ids did not report; it starts the resources anyway.

When te_mechanic runs, restart te_bridge only while no player is connected: te_mechanic restarts along with it, and
clients that have loaded its streamed props can crash (see [Vehicle scripts](vehicle-scripts.md)).

After a new version with a changed `fxmanifest.lua`, run `refresh` before `restart te_bridge`; a plain restart
reads the old manifest.

### Updates { #updates }

te_bridge tells you in the server console when a running te_ resource (te_bridge, te_staff, te_jobs, te_world and
the resources of te-scripts) has a newer release on GitHub:

```text
[te_bridge] update available: te_staff 1.0.1 -> 1.1.0  https://github.com/TopicElite/te-admin-panel/releases/tag/v1.1.0
```

It asks 2 minutes after its start and then every 12 hours (plus up to 30 minutes, so not every server asks at the
same moment). Each release carries a file `versions.json` with the newest version of every resource of its
repository; te_bridge downloads that file from the latest release of `TopicElite/te-admin-panel` and of
`TopicElite/te-scripts` — two plain downloads, without a token and without anything about your server (when the
download gives nothing usable, it reads the address once through the GitHub API). Each version is named once per
run of the server; when it needs a newer te_bridge than yours, the line adds `(needs te_bridge >= x.y.z)`. Without
network or before the first release with that file it stays quiet and keeps the last state. Versions are compared
after Semantic Versioning: a development state or release candidate is older than the release of its number, so
`1.2.0-SNAPSHOT` and `1.2.0-rc.1` are offered `1.2.0`, `1.3.0-SNAPSHOT` is not. A resource with an unreadable version
is never compared. Pre-releases are never offered.

`te_bridge updates` in the server console shows the last state and checks again (at most once a minute). The panel
shows the same list for the server (health answer), and te_staff tells admins once when they join
([te_staff settings](te-staff.md#settings)). `updateCheck = false` in `config/config.lua` ([settings](#settings))
switches all of it off: no request at all. Like every setting it is read at the start, so it takes effect after a
restart of te_bridge. It used to be the convar `te_bridge_update_check`; a server.cfg that still
sets it gets a warning at the start that it is ignored, remove the line.

### Console messages

| Message | Meaning |
|---|---|
| `… needs te_bridge >= …, this is … — update te_bridge` | A resource names a newer te_bridge in its manifest (`te_bridge_min`) than the one running. It keeps running, but may miss exports; update te_bridge ([interface versions](bridge-api.md#versions)) |
| `update available: …` | A newer release of a running te_ resource, see [Updates](#updates) |
| `this server is not the main server in the panel …` | Information, once per start. The panel takes reports (players, bans, logs) only from its main server; any other server sends them too, but the panel refuses them and te_bridge drops them (they do not pile up). Requests of the panel to this server work, and its game data can be viewed through the [server picker](servers.md#game-data-of-another-server) |
| `the panel at … refuses the address this server sends from (403) …` | The panel refuses the sender, see above. Reports wait and go out once the address is allowed |
| `the panel at … refuses the signature (401) …` | `te_bridge_key` differs from the key in the panel, or the clocks are more than two minutes apart. Reports wait |
| `… failed (status 0): panel unreachable …` | `te_bridge_url` is wrong or the panel is down. Reports wait |
| `request from … refused: not in te_bridge_allowed_ips` | The panel (or someone else) called the bridge from an address not in `te_bridge_allowed_ips`. If it is the panel, add the address the line names; **Test connection** names it too |

### With ox_inventory: the stub

Items from the panel reach ox_inventory only through a small loader in `ox_inventory/data/items.lua`, the
stub shipped in `te_bridge/stubs/ox_inventory/data/items.lua`. Put it in place once **before** you publish
items (database route or file route): rename your `data/items.lua` to `data/te_own_items.lua` (the stub loads
it unchanged), copy the stub in its place and start te_bridge before ox_inventory. Step by step: [items.md → The stub for ox_inventory](items.md#the-stub-for-ox_inventory).
qb-inventory and ESX without ox_inventory need no stub.

### Settings

Everything that is not a secret is a setting in files inside the resource:

| File | |
|---|---|
| `config/config.default.lua` | every setting with its default and the possible values; replaced by every update, do not change it |
| `config/config.lua` | only what you change, same layout; not part of the release, so an update never overwrites it. Without it the defaults apply |
| `custom/*.lua` | your own [providers](bridge-api.md#your-own-provider) (optional; the release only ships `README.lua` here, an update leaves your files alone) |

```lua
-- te_bridge/config/config.lua
return {
    debug = true,                       -- log every request to and from the panel
    characterIdFormat = "{license}",    -- ESX without multicharacter (default "auto")
    integrations = {
        framework = "esx",              -- instead of detecting it
        fuel = "LegacyFuel",
        keys = "export:my_keys:GiveKeys",
    },
}
```

Both files are plain data (no functions, no convars) and the clients read them too. A key that
`config.default.lua` does not know, a value of the wrong type or a broken file is reported in the
console at start; a broken `config.lua` is ignored as a whole. Settings are read at the start of the
resource: after a change, restart te_bridge; the resources that need it start again on their own
([restarting](#restarting-te-bridge)).

**Moved:** both files used to lie directly in `te_bridge/`. After the update to this layout, move your
`te_bridge/config.lua` to `te_bridge/config/config.lua` (content unchanged) and delete the old
`te_bridge/config.default.lua`. Until you do, only the server still reads the old file, the clients
use the defaults, and the console says so at every start; with both files in place the old one is
ignored.

`characterIdFormat` tells the bridge how the framework builds the key of a character, with the same
templates as the panel's [schema mapping](game-database.md#entities-and-fields): `char{slot}:{license}`,
`Char{slot}-{license}` (own prefix), `{license}` (no multicharacter), `{citizenid}`. With `auto` the bridge
reads the slot out of any `<letters><slot>:<license>` key and counts every other key as slot 1. The bridge
reports the setting in its health answer; the database page of the panel shows it and warns when it differs
from the panel's format. An invalid template is reported in the console and treated as `auto`.

Every game server gets its own key. Rotate it by setting a new one in the panel and on the server.

### UI theme { #ui-theme }

The in-game screens of te_bridge and of the resources built on it share one look: accent colour, font, corners,
motion, glow, surface, logo, scale, currency and number locale. Each field comes from the first of these that sets
a valid value:

1. the panel, **Settings → Game UI** ([Game UI](configuration.md#game-ui)); a change there reaches the game without a
   restart,
2. `ui` in `config/config.lua` (fields you leave out keep their default),
3. the default in `config/config.default.lua`, which also lists the allowed values.

```lua
-- te_bridge/config/config.lua
return {
    ui = { accent = "#56b530", corners = "rounded", logo = "logo.png", currency = "EUR" },
}
```

An invalid value (a colour that is not `#rrggbb`, a scale outside `0.75`–`1.5`, an unknown font …) is ignored with
one console warning, and the next source applies. For your own logo put the file into `te_bridge/ui/logo/` and set
its plain file name (`png`, `jpg`, `jpeg`, `webp` or `svg`; restart te_bridge after adding it, with `refresh` first
for a new file), or set an `https://` address. Resources read the result with `TE.uiTheme()`
([UI theme helpers](bridge-api.md#ui-theme)).

### Interaction style { #interaction }

Every te_ resource registers its interaction points, NPCs and vehicles through te_bridge (area `target`). The
setting `interaction` decides how players use them (*since 1.2.0*):

| Value | |
|---|---|
| `auto` (default) | a target script (ox_target, qb-target) when one runs, else a key prompt |
| `target` | the same: without a target script players use the key prompt |
| `prompt` | always a key prompt (`[E] …`, shown through the area `textui`), also while a target script runs. Where several options meet (two resources on one NPC), E opens a small menu (area `menu`) and the prompt names the option of the resource that placed the NPC and how many more (`[E] Bank (+1)`), or just `[E] Interact (+n)` when that is unknown. Without a menu script E takes the first option, and the prompt names that one |

The panel field **Settings → Game UI → Interaction** ([Game UI](configuration.md#game-ui)) wins over
`interaction` in `config/config.lua`; a change there applies at once, without a restart: entities move between
target script and prompt right away, the points within half a second. Range (`distance`) and `canInteract` of each
option stay the same in every mode. `locale = "de"` switches the few texts te_bridge shows
in the game itself to German: the prompt and the [admin hub](#te-staff) (`en` default).

```lua
-- te_bridge/config/config.lua
return {
    interaction = "prompt",
    locale = "de",
}
```

### Command names { #command-names }

Every te_ resource registers its chat and console commands through te_bridge. A command answers to its
English name (always) and to the name of the configured language, e.g. `/report` and `/melden`. You
rename commands in the config of the resource, in the table `Commands` (in configs whose keys are lower-case,
like te_staff or te_jobs: `commands`), keyed by the English name:

```lua
-- te_staff/config/config.lua
return {
    commands = {
        report = 'ticket',                                      -- this name instead of the language name
        te_quickmenu = { de = 'schnellmenue', en = 'qm' },      -- per language; a language without an entry keeps its name
        te_toggle_playerids = false,                            -- the command is off
        -- _english = false,                                    -- drop the English names as well
    },
}
```

- Your name replaces the name of the language; the English name keeps working. A value equal to the English
  name changes nothing.
- `_english = false` drops the English names of that resource. A command keeps it when it has no other name or
  when a key binding uses it.
- Permissions stay on the English name: one ACE line `command.<English name>` covers every spelling. Key bindings
  are stored by FiveM per command name, so they stay on the English name too.
- Commands that only exist for a key (`+tenitro`, menu navigation …) keep their fixed name.
- The names are read when the resource starts: restart it after a change.
- Which commands a resource has: its README and the comment above `Commands` in its `config.default.lua`.
- Older settings that named a command (`AdminCommand`, `Command`, `StreamerCommand`, `command`, `statsCommand`,
  `Admin`, `Plot.command`, `Props.command`) are gone; te_bridge reports them as unknown settings. The older keys
  inside `Commands` of te_housing (`create`, `delete`, `build`, `tools`) and te_hud (`settings`) and inside
  `commands` of te_radio (`device`, `layout`, `focus`, `block`, `unblock`, `blocks`) are still read.

### Discord log and team actions { #discord-log-and-team-actions }

**Team actions are stored in the panel.** Every action of a team member in the game — admin menu and quick
menu, admin commands, dev tools, the job and world editors — goes to the panel through the event queue, and so do
bundles: a player opening or emptying one, and a refund sent from the web panel. They are kept for the days of the setting *Team actions from the game: days to keep* (tab **Operations**, default 180,
module *IC menu & FiveM rights*). This needs neither a log script nor a webhook.

**Discord webhooks** are built into te_bridge as the log provider `discord`. Put the webhooks into
`server.cfg` with `set` (they are secrets, never `setr`):

```cfg
set te_bridge_log_webhook "https://discord.com/api/webhooks/<id>/<token>"            # team actions, warnings, errors
set te_bridge_log_webhook_menu "https://discord.com/api/webhooks/<id>/<token>"       # admin menu
set te_bridge_log_webhook_command "https://discord.com/api/webhooks/<id>/<token>"    # admin commands
```

| Category | What |
|---|---|
| `menu` | actions of the admin menu and quick menu |
| `command` | admin commands of other resources (ox_lib, txAdmin …) |
| `devtools` | dev tools (laser) |
| `jobs`, `world` | changes in the in-game job and world editors |
| `bundle` | bundles opened or emptied in the game, refunds from the web panel |
| the resource name | entries of other resources, e.g. `te_bridge_log_webhook_te_carsteal` (a resource may set its own category) |

An entry goes to the webhook of its category and that webhook gets every entry of its category. Otherwise it goes
to `te_bridge_log_webhook`, which takes team actions always but other entries only from
`discordLog.minLevel` on (default `warn`): the info messages the resources print while starting stay
out of the channel. Set `discordLog = { minLevel = "info" }` in `config/config.lua` to get them as well. Without a webhook
nothing is sent. About 10 seconds after the start one console line says which category goes where and from which
level, without the addresses.

Only Discord webhook addresses are used. Messages are bundled (up to 10 entries per message) and throttled below
Discord's limit. The title is the action in the language of `discordLog.language` ("Revived", "Wiederbelebt"; an
unknown action keeps its name), followed by who did it and to whom. Nobody is pinged, and IP addresses, tokens,
hardware ids and raw Discord ids are left out.

| Setting (`config/config.lua`) | Default | Meaning |
|---|---|---|
| `discordLog.level` | `"info"` | lowest level sent to any webhook: `debug`, `info`, `warn`, `error` |
| `discordLog.minLevel` | `"warn"` | lowest level of the entries that are no team action on `te_bridge_log_webhook` (team actions always go). It used to be the convar `te_bridge_log_webhook_min_level`; a server.cfg that still sets it gets a warning at the start that it is ignored, remove the line |
| `discordLog.language` | `"en"` | texts of the messages: `en`, `de` |
| `discordLog.alongside` | `true` | the webhooks also get the entries while another log script is set in `integrations.log` |

With `integrations = { log = "discord" }` Discord is the log script itself; `auto` never picks it. With another
log script the webhooks get every entry as well, unless you set `discordLog = { alongside = false }`: then they
only send while `log = "discord"`.

### Staff menu `te_staff` { #te-staff }

Install, ACE lines and settings: [te_staff](te-staff.md#install).

te_staff is optional: every te_ resource works without it. Admin screens of the resources (te_economy's price
catalogue, te_hud's presets) keep their own command and ACE and are also listed in one place: with te_staff as items of
its bottom bar (the price catalogue even shows inside its window), without it in te_bridge's own hub, command `/teadmin` (open to every player, it lists only what the
player's ACE allows; `teadmin` in the server console lists every tool with its ACE). The setting `integrations.admin`
picks the entry point (`auto` = te_staff while it runs, `none` = always the hub). The hub speaks the language set with
`locale` in te_bridge's config, not the language of the player's game. For developers:
[Admin tools](bridge-api.md#admin-tools).

## Framework detection

The framework is the integration area `framework`: with `auto` the bridge looks for `qbx_core`, then
`qb-core`, then `es_extended` (Qbox also starts qb-core, so it is checked first). `framework = "esx"`
(`qbcore`, `qbox`) in `config.lua` skips the detection. A framework that starts after the bridge is
found as soon as it runs.

| | ESX | QBCore / Qbox |
|---|---|---|
| Character id | `users.identifier` (`char<slot>:<hash>` with multicharacter, the license without it) | `citizenid` |
| Slot | from the identifier by `characterIdFormat` (1 without multicharacter) | `PlayerData.cid` |
| Accounts | `cash` = `money`, `bank`, `black` = `black_money` | `cash`, `bank`; no `black` |
| Owned vehicles | `owned_vehicles` (`owner`, `plate`, `vehicle`, `stored`, `type`) | `player_vehicles` (`citizenid`, `license`, `plate`, `mods`, `state`, `vehicle`, `hash`, `garage`) |

Optional vehicle columns (`garage_id`/`garage`/`parking`, `model_name`, `nickname`, …) and the tables
`impound_records` and `vehicle_parking` are used when the database has them; the bridge reads the
columns once from `information_schema`.

## Tables, mailbox and items

The bridge owns a few tables in the game database and creates them at every start from
`te_bridge/sql/*.sql` (`CREATE TABLE IF NOT EXISTS`); the database user needs the `CREATE` right.

| Table | Written by | Purpose |
|---|---|---|
| `te_bridge_actions` | panel (row), bridge (answer) | mailbox: the panel leaves a row with `status = 'pending'`, the bridge picks it up every 5 seconds and answers `done` or `error` with a short `result`. Works for every server whose game database the panel reaches, also when the panel never calls its bridge |
| `te_bridge_state` | both | key/value state (`items.registry`, `items.applied_revision`, `items.loaded_revision`, `items.packed_revision` (what the players got when te_bridge started), `items.stub` (`ok`, `outdated`, `missing`, `n/a` without ox_inventory; with every report), `items.reported_at`, `items.error`; `resources.state`, `resources.paths` (folders relative to the resources folder, from `GetResourcePath`), `resources.scanned_at` (epoch seconds); `items.published_revision` and `resources.watch` from the panel) |
| `te_config_snapshot`, `te_config_active`, `te_config_file` | panel (snapshot, revision), bridge (applied revision, file state) | [config channel](bridge-api.md#config-channel): blocks of settings a resource takes without a restart; mailbox action `config.changed` |
| `te_items` | panel | items published from the panel; `code` holds the fields with code where the server allows it |
| `te_item_report` | bridge | what the running inventory knows and where each item is defined; `code_error` names why an item's code did not load |

Actions: `items.reload` (hand `te_items` to the inventory again, then report), `items.report`
(report only) and `resources.scan` (report the state of the resources of the item extensions). How the
items reach ox_inventory, qb-core and ESX, and the stub for `ox_inventory/data/items.lua`, is described in
[items.md](items.md).

The resource states (`GetResourceState` of every name in `resources.watch`, or of the built-in list until
the panel wrote one) are written at start, whenever one of them starts or stops, and on `resources.scan`.
The panel suggests its [item extensions](items.md#extensions) from them.

Columns added to an existing table come with an `ALTER TABLE … ADD COLUMN` at start when
`information_schema` says they are missing (MySQL has no `ADD COLUMN IF NOT EXISTS`). They are in the
`CREATE` statement too, for new installs; `CREATE TABLE IF NOT EXISTS` alone never changes a table that exists.
