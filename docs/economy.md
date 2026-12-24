# Economy

Game resources from the [te-scripts](scripts.md) repository for money, coins and goods. They talk to the framework
and every other script only through [te_bridge](bridge.md), so they run on ESX, QBCore and Qbox. te_economy,
te_coinshop and te_creatorcode have an optional script module in the panel; te_banking, te_sellshop and te_crafting run
from their config files:

| Resource | What it does | Panel module | Tables |
|---|---|---|---|
| **te_economy** | one price catalogue for every script: scripts report start values, you change prices and category multipliers live in the game, in the console or in the panel; money flow statistics from te_bridge's bookings | Price catalogue (`economy`) | `te_economy_*` |
| **te_coinshop** | vehicles for coins: players buy coins in your Tebex store (or get voucher codes), redeem them in the game and spend them in a showroom with test drives | Coin shop (`coinshop`) | `te_coinshop_*` |
| **te_creatorcode** | creator codes: a new player redeems a streamer's code once, the player and the streamer get the rewards of the streamer's tier (money, items, a vehicle, coins) | Creator codes (`creator-codes`, needs Twitch) | `te_creatorcode_codes`, `te_creatorcode_redemptions`, `te_creatorcode_pending`, `te_creatorcode_rewards` |
| **te_banking** | a bank: personal, shared and business accounts, statement, transfers, invoices, standing orders, ATMs with PIN, credit score, garnishment; provider of the te_bridge areas `banking`, `society`, `billing` | — (config file) | `te_banking_*` |
| **te_sellshop** | merchants that buy items from players at fixed places, paid in cash, dirty money or to the bank; optional job rules, opening hours, limits and dynamic prices | — (config file) | `te_sellshop_counters`, `te_sellshop_sales`, `te_sellshop_pending` |
| **te_crafting** | workbenches: players make items from ingredients in a personal queue that survives restarts, collected at the workbench | — (catalog in the config file) | `te_crafting_orders` |

te_creatorcode was written by **mrenvi** and **TopicElite**. The full description, commands and exports are in the
README of each folder: [te_economy](https://github.com/TopicElite/te-scripts/blob/main/te_economy/README.md),
[te_coinshop](https://github.com/TopicElite/te-scripts/blob/main/te_coinshop/README.md),
[te_creatorcode](https://github.com/TopicElite/te-scripts/blob/main/te_creatorcode/README.md),
[te_banking](https://github.com/TopicElite/te-scripts/blob/main/te_banking/README.md),
[te_sellshop](https://github.com/TopicElite/te-scripts/blob/main/te_sellshop/README.md),
[te_crafting](https://github.com/TopicElite/te-scripts/blob/main/te_crafting/README.md).

## Install

Unpack the archives from their [releases in te-scripts](scripts.md#install) next to `te_bridge` and start them after
it, te_economy before the scripts that ask it for prices, te_creatorcode after te_coinshop (coin rewards):

```cfg
ensure oxmysql
ensure te_bridge
ensure te_economy
ensure te_coinshop
ensure te_creatorcode
ensure te_banking
ensure te_sellshop
ensure te_crafting

set sv_tebexSecret "your-tebex-secret-key"   # set, never setr
add_ace group.admin te_coinshop.admin allow
add_ace group.admin command.economy allow
add_ace group.admin command.crafting_orders allow
add_ace group.admin command.crafting_cancel allow
```

Each of them needs te_bridge 1.2.0 or newer and oxmysql. Tables are created at the first start. Settings: copy the
lines you change from `config.default.lua` into a `config.lua` next to it (te_banking, te_sellshop and te_crafting
keep both in `config/`). Texts come in English and German (`locale`).

## In the panel

Switch the modules on under *Settings → Modules* ([modules](modules.md)). They read and write the game database of the main server, so the resource must have created its tables there first.
te_banking (`settings`), te_sellshop (`merchants`) and te_crafting (`catalog`) have no module; with te_bridge 1.2.0 their
blocks show as JSON on [Live configuration](handbook/game-content.md#live-config) once the resource has started, and a
revision published there wins over the file, without a restart.

- **Coin shop** (`coinshop`): catalogue, prices, discounts, stock, coin packages, vouchers and live settings, written
  straight into the tables of te_coinshop in the game database; a change reaches the game within seconds. Coins are
  never booked by the panel itself: it leaves an order in `te_coinshop_actions`, te_coinshop books it. User guide:
  [Coin shop](handbook/coinshop.md).
- **Creator codes** (`creator-codes`, under Twitch): codes, tiers and rewards per streamer, with the redemptions.
  User guide: [Creator codes](handbook/creator-codes.md).
- **Price catalogue** (`economy`): prices and category multipliers of te_economy on every server with a game
  database, with the revision list and rollback. It writes the same tables and revisions as the game menu and the
  console, so a change made in the game shows up in the panel and the other way round; each change needs a comment
  and applies within seconds. User guide: [Price catalogue](handbook/economy.md).

The resources also run without the panel; then you manage them with their config and their console and admin
commands:

- **te_coinshop**: the showroom from `catalog` and the Tebex packages from `packages` of its `config.lua`. Both go
  into their tables at a start only while those are empty; once a table holds rows (from the config, the panel or
  SQL) the table wins and nothing is overwritten. Coins with `/coinshop_give`, `/coinshop_remove`, `/coinshop_set`,
  `/coinshop_coins`, vouchers with `/coinshop_code`, `coinshop_reload` and `coinshop_release` in the console; the live
  settings come from the config. Details in [te_coinshop](#te_coinshop).
- **te_creatorcode**: codes with the console commands `creatorcode_add <code> <Twitch name> <Discord id> <tier>`,
  `creatorcode_remove <code>` and `creatorcode_list` (also for players with the ACE `command.<name>`); rewards from
  `seedRewards`, which fills `te_creatorcode_rewards` once when the table is created, later by SQL in that table.
- **te_economy**: prices come from the start values; change them with the game menu `/economy`, the console
  (`economy set`, `economy reset`, `economy rollback`) or SQL (below).

## te_economy

- **Start values**: scripts that use the catalogue (te_mechanic, te_garage, te_housing, te_phone, te_creatorcode …)
  report their prices with their own defaults when they start. These start values apply as they are, so a fresh
  install needs no setup. Without te_economy these scripts use their config.
- **Game menu**: `/economy` (German `/wirtschaft`) for players with the ACE `command.economy`
  (`add_ace group.admin command.economy allow`). It lists every key with start value and own price, filtered by
  category, resource and search text; it changes prices and category multipliers, puts a price back to its start
  value and rolls back to an earlier revision. Every change needs a comment (3 to 255 characters) and becomes a new
  revision with author and time (`te_economy_revision`, the values in `te_economy_change`); it applies at once and is
  logged through te_bridge (team action `economy`). The server checks the right, the seed's min/max, the
  multiplier range and a rate limit.
- **Admin tool**: the game menu is also listed by te_bridge (area `admin`): in the hub `/teadmin` and, while te_staff
  runs, as the item *Price catalogue* of its bottom bar, where the catalogue shows inside te_staff's window (same page,
  without its own window frame). te_economy does not need te_staff. The ACE `command.economy` always
  opens it; `staffRight` in `config.lua` lets a te_staff right count as well while te_staff runs (an IC right such as
  `"changemoney"`, or `"*"` for the panel's group with all IC rights; default `false`) in the hub and te_staff's bar; the
command `/economy` itself always needs the ACE. Every menu request checks the same
  rule on the server ([Admin tools](bridge-api.md#admin-tools)).
- **Changing a price in the console**: `economy set <key> <value> [comment]` (the key must have a seed or a price of
  its own, the value stays within the seed's min/max), `economy reset <key> [comment]` (back to the seed),
  `economy multiplier <category> <value> [comment]` and `economy rollback <revision> [comment]`. Each writes a new
  revision (`applied_by = console`) and applies at once. With SQL: copy its row from `te_economy_seed` into
  `te_economy_item` with your value, then raise `te_economy_state.revision` by one; te_economy reloads within 10
  seconds. Scripts that cache prices follow through the state bag `economyRev`. The README has the SQL for it.
- **Categories**: a row in `te_economy_category` per category with a multiplier for all of its prices (`pct`,
  `ratio` and `count` values ignore it). Every seed creates the row of its category with multiplier 1 when it is
  missing. An item whose category has no row (written by hand) stops the whole reload: te_economy keeps the prices it
  had and names the reason in the server console.
- **Console**: `economy` (German `wirtschaft`) shows the revision and counts, `economy price <key>`,
  `economy prices <prefix>`, `economy multiplier <category>`, `economy reload`, `economy set`, `economy reset`,
  `economy rollback`. A player with the ACE gets the game menu instead.
- **Money flow**: once a minute per hour, resource, reason and account (`te_economy_flow_hourly`) and per day and
  character (`te_economy_char_daily`), from the bookings te_bridge reports (area `banking`: te_banking, another
  banking script or `qb-core`). Kept `flowKeepDays` days (default 30), off with `flowEnabled = false`.
- **te_bridge's area `prices`**: while te_economy runs, te_bridge picks it under `auto`, so te_banking
  (`priceSource = 'auto'`, its default) and te_sellshop (`priceSource = true`) seed and read their prices there. Their keys get
  a category of their own: `te_banking:sharedAccount` becomes `te_banking.shared_account` (category `te_banking`,
  camelCase turns into snake_case), an item name such as `goldchain` becomes `items.goldchain` (category `items`).
  Change them like any other key (`economy set items.goldchain 200`); the multiplier of `items` scales every item
  price at once. These prices are whole dollars (unit `usd`).

## te_coinshop

- **Catalogue without the panel**: `catalog` in the config, categories with their vehicles (`model`, `label`,
  `price`, optional `discount`, `stock`, `storage`, `image`, `testdrive`, `enabled`). Written into
  `te_coinshop_categories`/`te_coinshop_items` only while both are empty; to take a changed list, empty both tables
  (`DELETE FROM te_coinshop_items; DELETE FROM te_coinshop_categories;`) and restart.
- **Tebex**: create packages in Tebex and enter their ids with the coin amount in the panel, or without it in
  `packages` of the config (`{ id = <package id>, label = "1000 coins", coins = 1000 }`, written into
  `te_coinshop_packages` while it is empty; single rows also by SQL). Players redeem the
  transaction id in the game (prefix `tebex.prefix`, default `tbx-`); it must be `Complete`, each id is credited
  once. te_bridge sends the request to Tebex and reads `sv_tebexSecret`; te_coinshop makes no HTTP request itself.
- **Shop**: `/coinshop` (German `/muenzshop`) opens it; a closed shop is only open for the ACE `te_coinshop.admin`.
  Test drives run in an own routing bucket for `testDrive.seconds`, the player comes back to the start afterwards.
- **Admin commands** (ACE `te_coinshop.admin` or console): `/coinshop_give`, `/coinshop_remove`, `/coinshop_set`,
  `/coinshop_coins`, `/coinshop_code`, `coinshop_reload`; console only `coinshop_release <tebex id> <reason>`.
- **Logo**: a file in `web/assets/`, its own line `'web/assets/<file>'` in `files` of `fxmanifest.lua`, the file name
  in `brand.logo` (or a full URL there).
- Bought vehicles go through te_bridge into the framework's vehicle table, with keys and fuel through its areas
  `keys` and `fuel`.
- **Paint**: `vehiclePaint` in the config (default metallic white) is the paint of bought vehicles and of the test drive.
- **Delivery garage**: `garage` in the config (or in the panel) is where a bought vehicle waits. Empty: a public garage
  of the running garage script (te_garage, qb-garages, qbx_garages, esx_garage 2); the shop names it. For any other garage
  script enter a name as that script stores it, otherwise the vehicle belongs to no garage.

## te_creatorcode

- `/creatorcode <Twitch name>` (German `/codeeinloesen`) redeems, without a name an input dialog opens. Once per
  player (Rockstar license; `redeemPer = "character"` allows it with every character), never the own code, only below `maxPlaytimeHours` of play time and, with `requireImmigration`, only
  after immigration (te_bridge must know an immigration script; unknown = refused).
- `/creatorstats` (German `/creatorstatistik`) shows a streamer how often their code was redeemed (matched by
  Discord).
- **Codes without the panel** (console, or ACE `command.<name>`): `creatorcode_add <code> <Twitch name> <Discord id>
  <tier>` (German `creatorcode_anlegen`; code a-z, 0-9, `_`, 2–50 characters, stored in lower case; tier 1–3; one
  code per Discord account), `creatorcode_remove <code>` (`creatorcode_loeschen`; redemptions and pending rewards stay),
  `creatorcode_list` (`creatorcode_liste`).
- **Rewards**: the player gets them at once; the streamer at once when online, otherwise at the next login. The
  money per tier comes from the config, or from the price catalogue of `te_economy` when it runs (then every tier
  needs its key there, otherwise nothing is redeemed); coins go to te_coinshop (without it the streamer's coins wait).
- **Play time**: ESX knows it; on QBCore and Qbox only a script that writes the metadata `playtime` provides it.
  Unknown play time counts as allowed.

## te_banking

- **Start** after te_bridge (`ensure te_banking`, needs te_bridge 1.2.0). While it runs, te_bridge picks it for
  `banking`, `society` and `billing` under `auto`: phone apps, jobs and shops then book into it. Name another society
  script in te_bridge to keep business money there; te_banking then reads and books it through te_bridge.
- **Personal account** = the framework's bank money, so every other script that pays by bank still works and its
  bookings appear in the statement (readable reasons through `settings.reasons`).
- **Branches** (blip and a bank employee behind the counter, `settings.teller`; without employees a target point)
  open the bank window, **ATMs** (target on the ATM props) the same window after the PIN; a bank card item is
  optional (`atm.cardRequired`, item `atm.cardItem`, default `bank_card`, entries in `install/items/`). The first PIN of a new character is shown once
  after joining, then only its hash is kept (forgotten: set a new one at a branch); `pin.maxFailures` wrong PINs lock
  for `pin.lockMinutes`, and the keypad shows the minutes left.
- **Safety**: every booking checks rights, reach and balance on the server and runs as one booking or not at all;
  money for an owner who is offline waits in a table and is paid at the next login; an invoice is paid exactly once.
- **Business accounts**: per job and right (`view`, `deposit`, `withdraw`, `invoice`, `payInvoices`) the lowest
  grade or `'boss'`, in `settings.business`. `invoice` alone lets a member send invoices of the job and see the ones
  they sent, not the balance and the statement. Jobs in `business.without` (default `unemployed`) have no account.
- **Invoices** of the jobs in `invoices.lockedJobs` cannot be declined, those in `autoCollectJobs` are collected
  after their due date (the recipient is told so when the invoice arrives), at the earliest
  `invoices.autoCollectMinDays` days after they were sent (default 1). An invoice is due at the end of its day, in the
  time zone of the server; each overdue day lowers the credit score. Invoices of other
  scripts without a due date never become overdue unless `invoices.missingDueDays` sets one. Console:
  `te_banking collect <invoice id>`.
- **Garnishment**: a tab for `garnish.job` from `garnish.grade` (full, partial above a protected amount, free);
  `garnish.enabled = false` hides it.
- **Fees** in `settings.fees` (below 0 locks the service). While te_economy (keys `te_banking.<fee in snake_case>`) or
  another price catalogue runs behind the te_bridge area `prices`, its prices win and the fees of the file are its
  starting values; without one the file applies (`priceSource = 'auto'`, the default). `'config'` always takes the
  file, `'bridge'` only the catalogue: a missing price then locks the service.
## te_sellshop

- **Merchants** stand in `merchants` of `config/config.default.lua` (copy them into `config/config.lua`): a fixed
  `id`, name, ped, position, blip, account (`cash`, `black`, `bank`; QBCore and Qbox have no `black`, so change it for the example merchant `fence`) and the items with their price per piece;
  optionally allowed or refused jobs (gang names under QBCore/Qbox count as well), opening hours (in-game) and limits per player and hour, day or week.
- **Selling**: the player addresses the ped through the target script, picks the amounts and sells; the server
  checks everything, runs te_bridge's progress bar and books all or nothing. A payment that fails returns the items;
  money the shop still owes is paid at the next login.
- **Prices from a catalogue**: with `priceSource` the shop asks te_bridge's area `prices` first
  ([integrations](bridge-api.md)); te_economy (keys `items.<item>`) or another catalogue script plugs in there and
  gets the file prices as starting values.
- **Metadata**: by default every stack is bought; `metadata.mode = 'plain'` buys only stacks without metadata and the
  window says when an item is left out for that. Peds stand on the ground below their point.
- **Log**: category `sellshop` of te_bridge (sales, suspicious requests); `sellshoplogtest` in the server console
  sends test entries.
## te_crafting

- **The catalog is empty at first**: write your own recipes and workbenches into `catalog` of `config/config.lua`;
  `example = true` loads the ones of `config/catalog.example.lua` while it is empty, for testing only.
- **Workbenches** stand at fixed points: an invisible target point, or a visible object with `model`. Opening, starting
  and collecting check on the server the distance (`range.open`), the jobs of the workbench (main job, a multijob or
  the QBCore/Qbox gang, with a minimum grade; a gang counts as a criminal group), its blocked jobs and the bans for state service and criminal groups (job types from the
  framework through te_bridge, `jobTypes`).
- **Recipes** have a result, pieces per run, a range of runs, seconds per run, ingredients (count 0 = a tool, not used
  up), an optional success chance and optional variants with the same ingredients. The window shows what the player
  carries against what is needed and how many runs are possible.
- **Queue**: ingredients are checked and taken all at once when the order starts; one order runs, the others wait.
  Per workbench the clock runs only while the player stays near it (checked by the server), also while the player
  is offline after logging out there, or always. Finished orders wait at their workbench, or at any workbench the
  player may open when the operator allows it; collecting gives what the player can carry and keeps the rest.
- **Offer per workbench**: its categories, optionally narrowed to single recipes, plus extra recipes from elsewhere;
  optional ground marker and recipe pictures.
- **Team** (console or ACE `command.<English name>`): `crafting_orders <server id or character id>` (German
  `herstellauftraege`) lists the open orders, `crafting_cancel <order> [refund]` (`herstellabbruch`) cancels one,
  with `refund` the ingredients go back; every start, pickup and cancel goes to the log of te_bridge.

Your own command names go into `commands` of each resource: [Command names](bridge.md#command-names).
