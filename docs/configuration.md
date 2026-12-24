# Configuration

The panel is configured in two places:

- **Properties** (environment variables or `application.properties`) hold only what the panel needs
  before anyone can log in.
- **Settings** hold everything else. They live in the panel database and are edited in the web
  interface under **Settings** (`/settings`, administrators only).

> The move from properties to settings is in progress. Today the settings cover the appearance,
> the Discord bot, the connection to the FiveM server, the Discord login and the servers with their
> file access and txAdmin ([servers](servers.md)); the remaining properties in
> `application.properties` follow.

## Required properties

| Property | Environment variable | Purpose |
|---|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | JDBC URL of the panel database ([databases](database.md)). Without it the panel stops at start-up and prints the accepted forms |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | Database user |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | Database password |
| `panel.secret-key` | `PANEL_SECRET_KEY` | Master key for secret settings, see below |
| `panel.owners` | `PANEL_OWNERS` | Discord IDs of the owners, comma-separated ([owners and admins](owner-and-permissions.md)). May stay unset for the first start: the setup can adopt the first login until the next restart. A list without any valid ID does not count as unset |

Optional:

| Property | Environment variable | Default | Purpose |
|---|---|---|---|
| `panel.data-dir` | `PANEL_DATA_DIR` | `data` (Docker: `/data`) | Folder for files the panel writes itself: `setup-code`, `recover`, `ssh/` (confirmed host keys), `branding/` (uploaded images) |
| `panel.install` | `PANEL_INSTALL` | empty (Docker image: `docker`) | How the panel was installed. `docker` makes the update card show the `docker compose` commands to copy instead of the JAR steps; set by the image, leave it alone |
| `panel.app-dir` | `PANEL_APP_DIR` | set by `start.sh`/`start.ps1` | Folder for the JARs of [panel updates](installation.md#panel-update); `start.sh` and `start.ps1` set it together with `PANEL_LAUNCHER` and `PANEL_LAUNCHER_JAR`, leave those two alone |
| `panel.recover` | `PANEL_RECOVER` | `false` | `true` issues a new setup code on this start ([recovery](owner-and-permissions.md#recovery)) |
| `panel.session-cookie` | `PANEL_SESSION_COOKIE` | empty | name of the session cookie; empty = chosen once per installation and kept in its database, so two panels under one host name do not sign each other out ([installation](installation.md#several-panels-on-one-host)) |
| `panel.trusted-proxies` | `PANEL_TRUSTED_PROXIES` | empty (loopback only) | Reverse proxies whose `X-Forwarded-For` entry the panel believes, besides loopback: IP addresses or networks (`172.28.0.10`, `fd00::/8`) or `gateway` (the gateway of the panel's container, for a proxy on the host), comma-separated, read at start-up. A proxy container: only its fixed address, never its network. Needed when the proxy reaches the panel from another address, e.g. in Docker ([client address](security.md#client-address)) |

The Discord login (OAuth2 client ID and secret) is a setting. Without it the panel starts in setup
mode and asks for a one-time code from the log ([first start](owner-and-permissions.md#first-start-setup-with-a-one-time-code)).

The Discord bot (token, server, role and channel bindings) is configured under
**Settings → Discord** ([Discord](discord.md)). The panel starts without it; Discord features stay
off until the bot is connected. The few remaining `CONFIG_*` variables all have defaults and move
into the settings in later steps; see `docker/dev/.env.example`.

| Property | Environment variable | Default | Purpose |
|---|---|---|---|
| `panel.base-url` | `PANEL_BASE_URL` | empty | Public address of the panel (e.g. `https://panel.example.com`): redirect URI of every login provider, links in Discord messages, the API guide. Empty = taken from each request, meant only for the first setup ([security](security.md#login-redirect)) |

**Data folder.** Everything the panel writes itself lies below `panel.data-dir`: `setup-code`,
`recover`, `ssh/` (confirmed host keys), `branding/` (uploaded images), `transcripts/` (ticket
transcripts), `report-images/` (screenshots of in-game reports), `char-backups/` (SQL backups before
the panel changes game data), `deploy-backups/` (backups of deploy transfers), `items/` (item
images) and `logs/te-admin-panel.log`. Back it up together with the database. In Docker it is the
volume `/data`; the image logs to stdout only (`LOGGING_FILE_NAME=`).

### Secret key

Secret settings (API keys, passwords) are stored encrypted with AES-256-GCM. The key is
`panel.secret-key`: 32 random bytes, Base64-encoded. Generate it once:

```bash
openssl rand -base64 32
```

- Without a valid key the panel does not start. The error message names the problem (missing, not
  Base64, wrong length) and the command above.
- Keep the key safe and back it up together with the database. If it is lost or changed, stored
  secrets cannot be decrypted any more: the panel treats them as unset and logs an error, and you
  have to enter them again.
- The key is never stored in the database.

## Settings

Settings are grouped into tabs on the settings page. Each setting has a key, a type, a default and
a note on when it takes effect:

| Key | Tab | Type | Default | Secret | Takes effect |
|---|---|---|---|---|---|
| `general.panel-name` | Appearance | text (max. 60) | `TE Admin Panel` | no | immediately |
| `branding.short-name` | Appearance | text (max. 12) | `TE` | no | immediately |
| `branding.community-name` | Appearance | text (max. 60) | — | no | immediately |
| `general.language` | Appearance | `en` or `de` | `en` | no | immediately |
| `general.time-zone` | Appearance | time zone such as `Europe/Berlin` | `UTC` | no | immediately |
| `branding.login-text` | Appearance | text (max. 200) | — (“Sign in with Discord” in the visitor’s language) | no | immediately |
| `branding.accent` | Appearance | color `#rrggbb` | `#9fb0c6` | no | immediately |
| `branding.accent-solid` | Appearance | color `#rrggbb` | `#566a84` | no | immediately |
| `branding.imprint-url` | Appearance | text (http/https URL) | — | no | immediately |
| `branding.privacy-url` | Appearance | text (http/https URL) | — | no | immediately |
| `discord.bot-token` | Discord | text | — | yes | reconnect, no restart |
| `discord.guild-id` | Discord | text (15–22 digits) | — | no | reconnect, no restart |
| `discord.sends-to-discord` | Discord | flag | on | no | immediately |
| `discord.whitelist-required` | Discord | flag | off | no | next join ([whitelist](discord.md#whitelist)) |
| `discord.membership-required` | Discord | flag | on | no | next join ([Discord membership](discord.md#discord-membership)) |
| `login.discord.client-id` | Login | text (15–22 digits) | — | no | next login |
| `login.discord.client-secret` | Login | text | — | yes | next login |

The tab **Operations** holds limits and retention:

| Key | Default | Purpose |
|---|---|---|
| `deploy.backup-retention-days` | `7` | Days a deploy backup is kept (1–365); within that time a transfer can be rolled back |
| `ic-menu.team-action-retention-days` | `180` | Days the team actions from the game are kept (1–3650), [te_bridge](bridge.md#discord-log-and-team-actions) |
| `fivem.inventory.slots` | `50` | Slots of a player inventory, as the ox_inventory ConVar `inventory:slots`; used when the panel gives items offline |
| `fivem.inventory.max-weight` | `80000` | Carry weight in grams, as `inventory:weight` |
| `characters.delete.keep-plate-pattern` | empty | Regular expression for whole plates; when a character is deleted, matching vehicles are preselected as "keep". Empty = nothing preselected |
| `factions.base-slots` | `0` | Member slots every illegal faction has; `0` = no slot rule, the faction page shows no slots |
| `factions.max-extra-slots` | `0` | Slots an illegal faction may buy on top |
| `factions.warns` | on | Faction warns (tab, button, announcement draft). Off hides them; stored warns stay |
| `factions.alliances` | on | Alliances between factions. Off hides tab, dialogs and draft; stored alliances stay |
| `factions.trial` | on | Test phase and build protection. Off: a draft faction becomes active directly, dates and the "test phase" draft are hidden |
| `tickets.autoclose.reminder-hour` | `19` | Hour (0–23, system time zone) of the daily reminder in tickets that close by themselves |
| `support-ratings.deadline-hours` | `72` | Hours a support rating stays open (6–720); reminders after a third, two thirds and five sixths |
| `voice-support.wait-reminder-minutes` | `5` | Minutes (1–120) after which the team is pinged again while a player still waits in the support waiting room |
| `livemap.locations` | empty | Places on the live map, one per line as `Name\|X\|Y` (game coordinates) |
| `ic-menu.all-rights-group` | empty | FiveM group (ACE group name, e.g. `superadmin`) whose members pass every permission check of the IC menu, also off duty, and may ban and warn from it. Empty = no such group. An installation that ran before this setting existed keeps `superadmin` |
| `update-check.enabled` | on | Look for new panel versions ([update check](#update-check)) |
| `update-check.repository` | `TopicElite/te-admin-panel` | GitHub repository (`owner/name`) whose releases are checked; change it only for a fork with releases of its own |
| `update-panel.mode` | off | Panel updates with a click, JAR installations through `start.sh`/`start.ps1` only: off, by the owner's click, or also patch releases on their own ([panel update](installation.md#panel-update)) |
| `update-panel.hour` | 4 | Hour (system time zone) for automatic patch updates of the panel |
| `docs.website-url` | `https://topicelite.github.io/te-admin-panel/` | Address of this documentation website. The panel shows the user guide itself under `/docs`; the links to Administration and Development go here. Change it only if you host the documentation yourself |

The tab **Item images** chooses where item images are: the panel, your own web server or
ox_inventory on a game server (`item-images.*`, see [item images](items.md#item-images)), with a connection test.

The inventory values mirror settings of game resources that the panel cannot read when it
writes into the game database; change them together.

### Update check

The panel tells owners and admins when a newer release is out: a card on the dashboard says
"Version X is available (you run Y)", links to the release notes and to [updating](installation.md#updating)
(on the documentation website set in `docs.website-url`, in the language of the reader; a fork with its own
`update-check.repository` and the default website gets the page in its own repository instead),
and can be hidden for that version until a newer one appears. The **Operations** tab shows the running
version, the latest release, whether the last check worked, and a **Check now** button.

What the panel sends, and nothing else:

```
GET https://api.github.com/repos/TopicElite/te-admin-panel/releases/latest
User-Agent: te-admin-panel/<running version>
Accept: application/vnd.github+json
```

- No token, no instance ID, no usage data. GitHub sees the request with your server's IP address,
  like any other download from GitHub.
- When: five minutes after the start, then at 04:23 and 16:23 ([system time zone](#time-zone)), and right after the
  setting is switched on or the repository changed.
- Only stable releases count: drafts and pre-releases are never offered. A pre-release you run
  (`1.2.0-rc.1`) is older than the release of the same number.
- Development builds (`-SNAPSHOT`) are checked, but show no dashboard card.
- Without network access, without releases in the repository or when GitHub's rate limit
  (60 requests an hour per IP without a token) is reached, the panel logs the reason once and tries
  again at the next run.
- The release notes are only linked, never shown inside the panel.

To switch it off, turn off `update-check.enabled` on the **Operations** tab, or start the panel once with
`PANEL_SETTING_UPDATE_CHECK_ENABLED=false` (taken over only while the setting was never saved).

**Resources on the game servers.** [te_bridge](bridge.md) checks the releases of the resources running on its
game server itself and reports what it found with its answer to the connection test (**Settings → Servers →
Test connection**). The panel makes no request of its own for them. It shows the findings on the server page
under **Detected in game** (newer versions, and resources that need a newer te_bridge than the one running)
and as lines on the same dashboard card, for owners and admins, also when the panel itself is up to date.
**Hide** on the card applies to the lines shown until one of them changes. A te_bridge without this check
reports nothing, then nothing is shown. It is switched off on the game server (`updateCheck = false` in te_bridge's
`config/config.lua`, takes effect after a restart of te_bridge), not with `update-check.enabled`.

The settings of the integrations (Grafana, Twitch, Plane, CheaterStats, roadmap and website) are
listed in [integrations](integrations.md). They have no tab of their own but a page each under
**Settings → Integrations**.

The **Login** tab can be changed by owners only; admins see it read-only. It also lists the owners
from `panel.owners`.

**Secrets** are never sent back to the browser. The page shows only whether a value is set and
when and by whom it was last changed. Leaving the field empty keeps the value; **Clear** removes it.

**Audit log.** Every change is recorded with the old and the new value (for secrets only
"changed") and who made it. The **Log** tab on the settings page shows the latest entries; it is
read-only. Switching modules, changing Discord role and channel bindings, granting and revoking
the admin permission, the first-run setup and recoveries are recorded there as well.

Clearing a non-secret field resets the setting to its default.

## Language

The interface is available in **English** and **German**. Which one a person sees is decided per request:

1. the language they picked in their profile (**Design and language**, `/profile/design`),
2. otherwise the **system language** of the panel, `general.language` (default `en`).

The owner picks the system language as the first step of the [first-run setup](owner-and-permissions.md#first-start-setup-with-a-one-time-code);
the setup page switches at once and the choice is stored as soon as the setup code is entered. Afterwards it is on
**Settings → Appearance** and in the first step of the setup guide. If `/setup` is skipped because the
login provider is pre-filled, the default applies, or `PANEL_SETTING_GENERAL_LANGUAGE=de` if you set it.
The login page, `/setup` and the error pages use the system language too.

The browser’s language (`Accept-Language`) does not count: nearly every browser sends one, so it would
overrule the language you chose for almost everyone. Whoever prefers the other language picks it in the
profile once. Texts the panel sends to Discord or into the game are
not part of the interface: they come from the Discord templates (Settings → Discord → Templates), which
the panel sends in the system language (one version per language, see [Discord](discord.md)). Pages that have not been translated yet are still German; the list shrinks with every
release.

## Time zone { #time-zone }

The panel stores every time in UTC and shows it in its **system time zone**, `general.time-zone` (default `UTC`).
The same zone applies to times you enter (forms, imports without an offset) and to the daily jobs: a job planned
for 04:00 runs at 04:00 in that zone, and after a change its next run follows the new zone at once.

The owner picks the zone in the first step of the [first-run setup](owner-and-permissions.md#first-start-setup-with-a-one-time-code),
next to the language; the field suggests the zone of the browser. Afterwards it is on **Settings → Appearance** and in
the first step of the setup guide. To pre-set it, use `PANEL_SETTING_GENERAL_TIME_ZONE=Europe/Berlin`.
The default UTC is only a fallback: until a zone is saved the field stays empty and the setup guide keeps its
appearance step open. To keep UTC, save `UTC` on purpose (or pre-set it) or skip the step.

- Changing the zone moves only what is shown and the next runs; stored times stay as they are.
- Times in Discord messages are sent as Discord timestamps, so every reader sees their own local time.
- Each game database can have its own time zone (server page, **Game database time zone**; empty = system time zone),
  because its date columns hold the local time of the game server.
- The API (`/api/v1`) answers with ISO times in UTC (`2026-12-08T09:30:00Z`).

## Appearance

**Settings → Appearance** (`/settings/appearance`) makes the panel look like your community's.

- **Panel name, short name, community name.** The panel name is in the browser tab, the sidebar, the
  login page and in texts the panel writes. The short name is used where the full one is too long
  (prefix of generated voucher codes). The community name appears in texts such as the welcome
  message; without one the panel says "the server".
- **Accent colors.** Two tones: the *marker* (borders, active items, focus ring on dark surfaces) and
  the *surface* (filled buttons with white text, marker of the light theme). The contrast is checked
  when you save: the marker needs at least 3:1 on the dark surfaces, the surface at least 4.5:1 to
  white text. Members can choose their own accent under **Design and language**; "Panel default" follows yours.
- **Images.** Favicon, Apple touch icon, logo for dark and light themes, login image. Without an
  upload the neutral default applies.

| Image | Formats | Max. size | Shape |
|---|---|---|---|
| Favicon | PNG | 256 KB | square, from 32 × 32 |
| Apple touch icon | PNG | 512 KB | square, from 120 × 120 |
| Logo (dark, light) | PNG, JPEG, GIF, WebP | 1 MB | from 16 × 16 |
| Login image | PNG, JPEG, GIF, WebP | 5 MB | from 64 × 64 |

Uploads are stored in `<panel.data-dir>/branding` under a name the panel chooses; include the folder
in your backups. The type is read from the content, not from the file name. **SVG is refused**
because it can contain scripts. The images in use are served without login (the login page needs
them) under `/branding/…`, every other file name answers 404. A changed image gets a new address,
so browsers show it at once.

### Imprint and privacy notice

Both addresses are optional and must be complete `http://` or `https://` URLs. If set, they are
linked in the footer of every page including the login page; if empty, there is no link. The
project ships no legal texts: link your own.

> **Privacy.** The panel processes personal data: Discord accounts of your team and players (ID, name,
> avatar, roles), IP addresses and session data, and player data of your server (license and
> hardware identifiers, characters, playtime, sanctions, notes, tickets, log entries). As the
> operator you are responsible for it. In the EU you usually need a privacy notice (Art. 13/14
> GDPR) for both the team and the players, a legal basis for each purpose, retention periods and a
> way to answer access and deletion requests. Use **privacy URL** to link your notice. The panel
> serves its fonts and script libraries itself and contacts no CDN. Some pages load images from third
> parties (Discord avatars, FiveM documentation images, image addresses your team enters); name them in
> your notice. Item images come from the source chosen on the **Item images** tab ([item images](items.md#item-images)):
> with the source "Panel" the panel serves them at `/item-images/<file>` without sign-in, with "own web
> server" the browser loads them from that server — name it in your notice.

## Game UI { #game-ui }

**Settings → Game UI** (`/settings/game-ui`, admins) sets the look of the in-game screens that te_bridge and the
resources built on it show. Every field is optional: left empty (or "Not set"), te_bridge keeps its own value —
`ui` in its config, else the default.

| Key | Values | Default in te_bridge |
|---|---|---|
| `game-ui.accent` | color `#rrggbb` (text field with a colour picker beside it; **Use panel accent** copies the panel's marker color) | `#9fb0c6` |
| `game-ui.font` | `fira` or `dm-sans` | `fira` |
| `game-ui.corners` | `sharp` or `rounded` | `sharp` |
| `game-ui.motion` | `normal`, `reduced` (short fades instead of movement) or `off` | `normal` |
| `game-ui.glow` | `off` or `on` | `off` |
| `game-ui.surface` | `opaque` or `translucent` | `opaque` |
| `game-ui.logo` | complete `https://` address, or the plain name of a file in te_bridge's `ui/logo/` folder (`png`, `jpg`, `jpeg`, `webp`, `svg`) | no logo |
| `game-ui.scale` | number from `0.75` to `1.5` | `1` |
| `game-ui.currency` | ISO 4217 code such as `EUR` | `USD` |
| `game-ui.number-locale` | language tag such as `de-DE` | the language of the resource |
| `game-ui.interaction` | `auto` (target script when one runs, else a key prompt), `target` (the same) or `prompt` (always `[E] …`, also next to ox_target/qb-target) — how players use interaction points, [interaction style](bridge.md#interaction) | `auto` |

te_bridge fetches the values at start, right after every change here and every 10 minutes as a safety net, so a
change reaches the game without a restart. A logo from a web address is loaded by the players' game; name the
host in your privacy notice.

## Pre-filling settings from the environment

Every setting can be pre-filled with an environment variable named after its key:
`PANEL_SETTING_` + the key in upper case, with dots and dashes replaced by underscores.

| Key | Environment variable |
|---|---|
| `discord.guild-id` | `PANEL_SETTING_DISCORD_GUILD_ID` |
| `general.panel-name` | `PANEL_SETTING_GENERAL_PANEL_NAME` |

Rules:

1. The value is taken over **on start-up, only while the database has no value** for that setting.
   It is validated like an entry on the page; invalid values are skipped with a warning.
2. From then on the database wins. A differing environment value is ignored and the panel logs a
   warning (without the value). Change the setting on the settings page instead.
3. The take-over appears in the audit log as "Environment (PANEL_SETTING_…)".

This is meant for automated set-ups (Docker, provisioning). `docker/dev/compose.yml` uses it to
connect the panel to the bundled game database.

## Setup guide

You do not have to find every setting yourself: **Settings → Guide** walks you through appearance,
modules, the Discord bot, roles, channels, servers, integrations and the team, using the same fields
and endpoints as the tabs. An owner lands there after the first login. Its state is computed from
the settings above; it only stores `onboarding.skipped` and `onboarding.hidden`, which never appear
on a tab. See [setup guide](setup-guide.md).
