# Phone

Three game resources from the [te-scripts](scripts.md) repository: a smartphone, a tablet and the apps that run on
both. They need
no panel module and talk to the framework, the voice script and every other script only through
[te_bridge](bridge.md), so they run on ESX, QBCore and Qbox:

| Resource | What it does | Tables |
|---|---|---|
| **te_phone** | the phone: calls (conference calls, company lines, phone booths), messages with groups and sending money, camera and gallery, clock, calculator, map, weather, voice memos, music, an app store and a home screen with folders; apps of other resources run inside it | `te_phone_*` |
| **te_apps** | apps for te_phone and te_tablet: Life Invader (posts, pages, ads), Instapic, YellowPages, Marketplace, Spark, DarkChat, Trendy (short videos), Mail, Notes, Photos, Garage, "Dienste" (company directory with messages and calls) and Fleeca (bank account) | `te_apps_*` |
| **te_tablet** | the tablet: home screen with dock, folders and widgets, app store, settings, online banking, contacts of te_phone, games with a leaderboard, the orders of te_mechanic; the apps of te_apps run inside it as well | `te_tablet_*` |

The full description, exports and events are in the README of each folder:
[te_phone](https://github.com/TopicElite/te-scripts/blob/main/te_phone/README.md),
[te_apps](https://github.com/TopicElite/te-scripts/blob/main/te_apps/README.md),
[te_tablet](https://github.com/TopicElite/te-scripts/blob/main/te_tablet/README.md).

## Install

Unpack the archives from their [releases in te-scripts](scripts.md#install) next to `te_bridge` and start them after
it, te_apps after te_phone and te_tablet:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_phone
ensure te_tablet
ensure te_apps
```

All three need te_bridge 1.2.0 or newer. Tables are created at every start (only what is missing). Settings: copy the lines you change from
`config.default.lua` into a `config.lua` next to it; for te_apps set at least the mail domain `Mail.domain`. Texts:
te_phone `locale`, te_apps and te_tablet `Locale` (`en` or `de`).

1. **The phone item**: an inventory item named like `item` in the te_phone config (default `phone`). It must not
   stack. The number belongs to the character, not to the item: whoever opens a phone sees their own number, also on
   a phone somebody passed on; the item metadata only carries the number of the first one who opened it as a label.
   Ready-made entries are in `te_phone/install/items/` (ox_inventory, the
   own inventory of ESX, QBCore); with the panel you can create it under **FiveM Config → Items**
   ([items from the database](items.md)). The tablet item is `Item` in the te_tablet config (default `tablet`),
   entries in `te_tablet/install/items/`.
2. **Photos, videos and voice memos** are uploaded to Fivemanage: `set te_phone_media_key "<api key>"` in the server
   config (`set`, never `setr`). te_bridge reads the key and sends the request; te_phone makes no HTTP request
   itself.
3. **Map app**: no picture of the GTA map comes with te_phone (the artwork belongs to Rockstar Games). Without one the
   app shows a neutral grid with the player's position, saved places and companies. A picture you may use goes into
   `web/img/`, as its own line into `files` of `fxmanifest.lua`, and into the setting
   `map = { image = 'map.jpg', bounds = { minX, maxX, minY, maxY } }` (GTA coordinates of the picture's edges).
4. **Moderators** of an app in te_apps need the ACE `te_apps.moderate.<app>` (`lifeinvader`, `instapic`, `pages`,
   `market`).

## What they take from te_bridge

| Area | te_phone | te_apps |
|---|---|---|
| framework (character, job, money) | ✓ sending money from the bank account | ✓ |
| inventory | ✓ the phone item (label with the number) | ✓ items for apps |
| `voice` | ✓ calls (built in: `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip`); speaker and mute in a call only with yaca-voice | |
| screenshots | ✓ camera (needs `screenshot-basic`) | |
| `weather` | ✓ weather app (e.g. qb-weathersync) | |
| `target` | ✓ phone booths | |
| `duty`, multijob | ✓ company lines reach who is on duty | ✓ company directory |
| `banking`, `billing` | | ✓ Fleeca |
| vehicles, `garage` | | ✓ garage app |

Without a script for an optional area that part is missing: no calls without a voice script te_bridge knows, no
photos without `screenshot-basic`, no weather app without a weather script. Areas and their providers:
[te_bridge](bridge.md) and the [bridge interface](bridge-api.md).

Optional resources:

- `te_hud`: streamer mode, and te_apps shows ads as HUD announcements ([HUD and radio](hud-radio.md))
- `te_garage` and `te_mechanic`: garage names, vehicles at a workshop and mileage in the garage app ([vehicle scripts](vehicle-scripts.md))
- a job resource for the company directory: setting `Services.resource` of te_apps, default `te_jobs`
  ([jobs and world](jobs-world.md))

## Tablet

te_tablet takes the same from te_bridge as te_apps (character, job, item, multijob, `banking` and `billing` for its
bank app) and needs no other resource. Optional: te_apps (most apps), te_phone (contacts), te_mechanic (workshop app).

- **Apps**: built-in apps are listed in `Apps` of the te_tablet config, other resources add theirs with the export
  `RegisterApp`. Web apps and changes to built-in apps (name, jobs, order, on/off) go into the table
  `te_tablet_apps`, read at start.
- **Workshop app**: names, places and staff grades of the workshops come from te_mechanic, illegal ones show as
  "Private workshop" without name, route and mechanic. `Workshops` (job name → `{ label, coords, duty, private }`) only
  overrides single values. Customers see their orders, the staff the order board, the boss grade of the job can export the orders of up to 90 days as
  JSON or CSV. Customer names in the export are known only for characters online at that moment.

## Look

The phone keeps its own device look: case colour, wallpaper, iOS or Android style, light or dark, size and calm mode
are settings of each player. Accent, font, signal colours, focus ring, motion, the operator's scale and the currency
come from the shared UI theme of te_bridge (admin panel, Settings → Game UI, or `Config.ui` of te_bridge, see
[UI theme](bridge.md#ui-theme)), and so do the phone booth and the camera hints. Corners, glow and translucent
surfaces apply to the booth and the camera hints only; the device keeps its rounded shape.

The apps of te_apps take the corners of the device they run in: round in the phone, also when the other windows of your
server have square corners; in the tablet the same corners as the tablet's own apps, which follow the UI theme. The
device passes them to every page it shows in a frame: `radii=panel:16px,ctrl:11px,…` in the address and the same list as
`radii` next to `theme` in the message `te:theme` after a theme change. An app of your own can set them as
`--te-r-panel`, `--te-r-ctrl` and so on, or ignore them.

## Pictures, streams and IP addresses

Whoever sees a picture loads it from its host, and that host learns the IP address of the viewer. Players can therefore
send and publish only pictures and voice memos from known hosts, or photos that are already in their own gallery:

| Setting | Where | Used for |
|---|---|---|
| `media.hosts` | te_phone | pictures and memos in chats, shared cards, the picture of the own contact card |
| `PhotoHosts` | te_apps, te_tablet | posts, profiles, mails, company pictures, contacts of the tablet |
| `services.imageHosts` | te_jobs | pages of a menu card |

All three stand on `fivemanage.com`, subdomains included. Add a host only if you run it or trust it, never one where
players choose the server behind a link. Photos taken over from lb-phone keep their old address: they load from the host
lb-phone used. Songs (music app) load from YouTube, only for the player who added them.

**Live streams** of the camera go from player to player. Without a relay both sides could see the other one's IP
address, so there are no live streams until you set up a relay (a TURN server such as coturn):

```cfg
set te_phone_turn_urls "turn:turn.example.com:3478"
set te_phone_turn_user "<name>"
set te_phone_turn_password "<password>"
```

`set`, never `setr`. A player who streams or watches receives name and password for the connection, so limit bandwidth and
sessions of the relay and use the account for nothing else. With a relay the server passes on relay addresses only.
`live = { direct = true }` in the te_phone config allows streams without a relay; players can then learn each other's IP
address. `live = { enabled = false }` turns them off altogether.

## Fleeca (bank)

The bank app uses te_bridge only (areas `banking` and `billing`): the balance is the framework's bank money,
transfers go to an account number (Renewed-Banking, qb-banking: the citizen id) or to a server id written as `#12`;
the receiver must be online. The confirmation names the receiver only when they stand nearby. What the chosen banking script cannot do (PIN, history, invoices) is hidden. An invoice in the
name of the company needs the job and being on duty (area `duty`).

## Commands

| Resource | Command (German name) | Who |
|---|---|---|
| te_phone | `/te_phone_open` (`/handy`): opens the phone, key `key` of the config | everyone with the item |
| te_phone | keys `te_phone_answer`, `te_phone_hangup` (never translated, players change them in the game settings) | everyone |
| te_phone | console `te_phone_import` (`handyimport`), `te_phone_apps` (`handyapps`, lists the apps of other resources) | server console |
| te_phone | console `te_phone_number <id> [number]` (`handynummer`), `te_phone_pin <id>` (`handycode`), `te_phone_reset <id>` (`handyzuruecksetzen`): new number, remove the screen code, reset the settings; `<id>` = server id or character id | server console |
| te_apps | console `apps_birdy` (`birdyimport`) | server console |
| te_tablet | `/te_tablet_open` (`/tablet`): opens the tablet, key `Key` of the config | everyone with the item |

Your own names go into `commands` (te_phone) or `Commands` (te_apps, te_tablet): [Command names](bridge.md#command-names).

## Apps and phones without the panel

Everything the panel offers for phones also works without it:

- **Apps on/off, job limits:** `appAccess` in the te_phone `config.lua`, keyed by app id, e.g.
  `appAccess = { weather = { enabled = false }, fleeca = { jobs = { police = 0 } } }` (`jobs` = job and lowest grade).
  System apps always stay. The server refuses the requests of an app a player does not have. A row the panel writes into `te_phone_apps` wins over the file.
- **Number, screen code, settings:** the console commands `te_phone_number`, `te_phone_pin` and `te_phone_reset`
  above. A player who forgot the code gets it removed with `te_phone_pin <server id>`.

Details, also for other tools that want to use the tables `te_phone_apps` and `te_phone_actions`, in the README of
te_phone.

## Coming from lb-phone

lb-phone is only read, never changed; stop it first.

- `te_phone_import check` counts, `te_phone_import run` takes over what is missing (phones, contacts, blocked
  numbers, calls of the last 90 days, chats with messages and reactions, places, alarms, voice memos, photos) and can
  run again, `te_phone_import undo yes` removes what the import brought.
- `apps_birdy check | import | undo` takes the Birdy accounts over into Life Invader.
- Trendy takes over the lb-phone tables `phone_tiktok_*` by itself once, at a start where they exist and Trendy
  has no accounts yet; `Trendy = { import = false }` in the te_apps `config.lua` turns that off.

## Mail from outside the game

Another program (a court system, a website) can look up addresses and send mail through two routes of te_bridge,
`/v1/apps/mail/address` and `/v1/apps/mail/send`. It signs each request with the te_bridge key of the server like the
panel does, and its address must be in `te_bridge_allowed_ips`. Turn it on with `Mail.api.enabled = true` and list
the allowed sender names in `Mail.api.senders` in the te_apps `config.lua`. Details in the README of te_apps and in
[Routes of the bridge](bridge-api.md#routes-of-the-bridge).
