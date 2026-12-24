# Administration

This page is for admins and team members with management permissions: where in the panel each basic setting lives
and what to watch out for. How the panel is installed and run is described on the operator pages of the
documentation; the links point there.

!!! warning "Change with care"
    Settings, groups and security take effect immediately. A mistake can, at worst, lock everyone out of the panel
    or the game server. Note down the old values before larger changes and agree on them within the team.

## Overview { #overview }

| Where | What | Permission |
|---|---|---|
| **Settings** (sidebar) | Appearance, Game UI, Discord, Login, Operations, Servers, Integrations, Modules, Log, Guide | Admin |
| **Administration → Tool groups**, **IC menu groups**, **FiveM groups**, **FiveM permissions** | Permission groups, see [Groups](groups.md) | own permission each |
| **Templates → Sanction templates**, **ACE templates** | Templates, see [Groups](groups.md#sanction-templates) | own permission each |
| **Administration → Quick links** | Links on the dashboard | `canManageQuickLinks` |
| **Administration → API tokens** | Tokens of all team members, see [API tokens](api-tokens.md) | Admin |
| **Administration → Grafana groups** | who sees which logs in Grafana | `canManageGrafana` |
| **Administration → Security whitelist**, **Configuration → Security check**, **Configuration → CheaterStats** | Protection when connecting | security permissions |
| **Administration → Ticket configuration**, **Discord community**, **Discord logs** | see [Discord](discord.md) | own permission each |
| **Administration → Import** | Take over data from other systems | `canImportData` |
| **Administration → Queue priorities** | Queue order by Discord role | Admin |

Anything that belongs to a module that is switched off is missing from the sidebar.

## Settings { #settings data-rights="admin" }

Under **Settings** (sidebar, admins only) you maintain everything the panel needs to run. The meaning of every
single setting is described under [Configuration](../configuration.md).

### Tabs { #settings-tabs }

| Tab | What is there? |
|---|---|
| **Guide** | Setup step by step, see [Setup guide](#setup-guide). |
| **Appearance** | System language, name and images of the panel, see [Appearance](#appearance). |
| **Game UI** | Look of the in-game screens: accent colour, font, corners, motion, glow, surfaces, logo, size, currency and number format, plus the **Interaction** (target script or key prompt `[E]`). Every field is optional; empty means the game server keeps its own value. Pick the accent colour in the colour field next to the text field or type it as `#rrggbb`; **Use panel accent** copies the panel's accent colour. More under [Configuration](../configuration.md#game-ui). |
| **Discord** | Sub-tab **Bot and assignment**: bot token, server ID, connection state, **This instance sends to Discord**, **Whitelist required**, **Discord membership required** (players must be on the Discord server; on by default), and which roles and channels serve which purpose. You pick roles and channels from lists once the bot is connected; anything not assigned is skipped. Sub-tab **Templates**: see [Discord templates](#discord-templates). |
| **Login** | Client ID and client secret of the Discord login, the owners and the further login providers. Only owners may change it; admins see the tab locked. |
| **Operations** | Retention of deploy backups, inventory limits and the **check for new versions** with **Check now**. When a newer version is out, the dashboard shows owners and admins a notice; **Hide** applies until the next version. The same card lists newer versions of resources that te_bridge found on the game servers. With the start script of a JAR installation the owner installs the panel update there with **Install now**; **Panel updates with a click** turns that off or also lets patch releases go in on their own in a chosen hour. |
| **Item images** | Where item images come from (panel, your own web server or `ox_inventory`), with **Test connection**. |
| **Servers** | The FiveM servers with file access, txAdmin, game database and bridge, each with **Test connection**, plus the jobs **Workshop server** and **Default target**. More under [Servers](../servers.md) and [Game database](../game-database.md). |
| **Integrations** | Grafana, Twitch, Plane, CheaterStats, Roadmap and website: per service the module switch, credentials and **Test connection**, see [Integrations](../integrations.md). |
| **Modules** | Switch features on and off, see [Modules](#modules). |
| **Log** | Who changed which setting, Discord assignment, module, server, permissions or admin permission and blocked whom when, with old and new value, plus first setup and recovery. Members and groups appear by name, permissions by their label. Read-only. |

### Secret values { #secrets }

The panel stores keys and passwords encrypted and never shows them again. You only see “set” and when and by whom
they were last changed. An empty field keeps the value; **Clear** deletes it. An empty normal field, by contrast,
resets to the default. For secrets the log only says “changed”.

!!! warning
    Wrong values under **Servers** or **Discord** cut the panel off from the game server or from Discord. Note down
    the old values first.

## Setup guide { #setup-guide data-rights="admin" }

Under **Settings → Guide** the panel walks through everything it needs to run, one step after the other. Each step
shows the matching fields and says what it is for and what does not work without it. Saving goes through the same
forms as the tabs, with the same checks and the same log. Whether a step is done is read from the settings
themselves; anything you set in a tab counts just the same. More for operators under
[Setup guide](../setup-guide.md).

### Flow { #setup-flow }

- After the first login an owner lands on the guide as long as nothing is set up yet. Afterwards the dashboard shows
  owners and admins the card **Setup: x of y** until everything is done or skipped.
- Every step has **← Back**, **Skip** and **Next →**. An error while saving appears in the step itself. Use
  **Resume** to bring back a skipped step.
- States: **open**, **done**, **skipped**, **Problem** (something is entered but does not work) and **waiting** (an
  earlier step is missing, e.g. the bot).
- Steps of modules that are switched off are left out. Steps marked **owners only** are visible to admins, but only
  owners can change them.
- **Hide guide** removes the card from the dashboard; the guide stays available under Settings.

### Appearance { #setup-appearance }

System language, name, short name and community name of the panel; logos, colours and everything else in the
**Appearance** tab. Without your own values the default name and images apply. Done as soon as something differs
from the default or an image is uploaded.

### Choose modules { #setup-modules }

Switch off what your server does not use. Modules that need their own script on the game server are off on a new
installation; only switch them on when the script is running. ESX, QBCore or Qbox makes no difference; without te_staff,
switch off *IC menu & FiveM rights*, *Queue* and *In-game reports* ([which modules for my server](../modules.md#recommendation)).
Integrations (Grafana, Twitch, Plane, CheaterStats) are off too: switch on the ones you want to use here, only then the
step *Integrations* appears. Done as soon as any module has been switched once.

### Discord bot { #setup-discord-bot }

Bot token and server ID. The step explains what to do in the Discord Developer Portal (token, the intents
*Server Members* and *Message Content*, invite link with the required permissions). Done as soon as the bot is
connected; if the connection fails, the step shows the reason as a problem. The same form holds **This instance
sends to Discord**: if a second panel instance (e.g. a test system) uses the same bot, switch it off there before you
save; that instance then only reads. For your only panel, leave it on.

### Roles { #setup-discord-roles }

Which Discord roles count as team and what further roles are for (pings, whitelist, streamers). Waits for the bot.
Done as soon as a team role is chosen; a problem if **Whitelist required** is on but cannot be checked.

### Channels { #setup-discord-channels }

Which channels the panel posts bans, observations, security notices and announcements to. None of them is required;
whatever is missing is not sent. Waits for the bot, done with the first assigned channel.

### FiveM servers { #setup-servers }

Your servers with file access, txAdmin, game database and bridge, each with **Test connection** (the result is not
stored). Below them the jobs **Workshop server** and **Default target**. Done as soon as a server is entered, the
main server has a game database and no job is ambiguous; a problem while an SSH server's host key is not confirmed.
**Generate key** creates the bridge key and shows it once; **Requests of the bridge** shows the last request the
panel refused with its sender address, and **Allow this sender** fixes the usual case of a panel in Docker
([te_bridge](../bridge.md#panel-in-docker-behind-nat-or-a-proxy)). A refused bridge also shows up as a card on the
dashboard.
te_bridge itself comes as `te_bridge-<version>.zip` with the release (before it: the folder `te_bridge` of the
repository). Which address goes into **Bridge: address** and into `te_bridge_url` depends on where panel and game
server run; [te_bridge → Which address goes where](../bridge.md#which-address-goes-where) lists them per setup, with a
checklist for both directions. When the bridge refuses the panel, **Test connection** names the address to add to
`te_bridge_allowed_ips`.

### Integrations { #setup-integrations }

Credentials of the integrations that are switched on (Grafana, Twitch, Plane, CheaterStats), each linking to its page
under **Settings → Integrations**. Only shown when one of them is on. Done as soon as each has at least one stored
value.

### Team and admins { #setup-team }

Who manages the panel besides the owners. Only owners appoint admins, so the step is locked for admins. Done as soon
as there is an admin or an active team member with a team role who is not an owner — the owner alone is no team
yet.

### Further sign-in options { #setup-login-providers }

Optional: signing in through your own login service in addition to Discord. If Discord is enough, skip the step.
Done as soon as a provider is ready; a provider that is switched on but does not work is a problem. Owners only, see
[Further login providers](#login-providers).

## Modules { #modules data-rights="admin" }

Under **Settings → Modules** you switch features of the panel on and off. A module that is switched off disappears
from the sidebar, from the permission pages (team, tool groups) and from the choice of API token scopes; its pages
answer “not found”, and its Discord commands and scheduled jobs pause. Granted permissions stay stored and apply
again once the module is back on.

1. Click **Switch off** or **Switch on** next to the module.
2. If the button is locked, the reason is shown next to it: core modules can never be switched off, a module that
   another one needs only after that one, and one with a prerequisite only once the prerequisite is on.

More under [Modules](../modules.md).

## Appearance { #appearance data-rights="admin" }

In the tab **Settings → Appearance** you set:

- **System language** for everyone who has not chosen their own in the profile, and for pages without login.
- **Name**, short name and community name (browser tab, sidebar, login page), text of the login page.
- **Accent colours**; the panel checks the contrast when saving.
- Links to the **legal notice** and **privacy policy**.
- **Logos and images**, each with its own upload and reset.

Without your own values the default name and images apply.

## Discord templates { #discord-templates data-rights="admin" }

Under **Settings → Discord → Templates** you decide how the panel's messages look in Discord: **Header**, **Title**,
**Text**, **Colour**, **Thumbnail**, **Image** and **Footer**. Lists and buttons are added by the panel itself. The
list shows for each message whether it is **Default** or **customised**.

- **Placeholders** such as `{panel.name}` are filled in by the panel when sending. Only the placeholders listed
  below the template are allowed; saving rejects any others.
- You don't have to type them: `{` in a field or the button **Insert placeholder** opens the list of allowed ones,
  typing on filters, `Enter` inserts. Unknown ones are marked in the field at once.
- A line in which a placeholder stays empty is left out entirely.
- The **Preview** shows the message with sample values.
- **Reset to default** deletes your own template.

The **texts in the game** are there too: the cards in the connection window (banned, not approved, maintenance …),
the lines and buttons of the queue, and the kick reasons. They have no colour, no images and no preview. Texts the
game server shows without asking the panel are fetched every five minutes, so a change takes effect within five
minutes.

## Owners and admins { #owners-admins data-rights="admin" }

**Owners** are set by the operator in the server's configuration, never in the database. They have all
permissions, need no team role and carry the badge **Owner** in the team list. In the panel they cannot be blocked,
stripped of permissions or demoted.

**Admins** also have all permissions. **Only owners** grant and revoke the admin permission: on the team member's page
under **Administrator** with **Make admin** or **Revoke**. Admins see the button
locked. Every grant is recorded in the settings log. More under [Owners and permissions](../owner-and-permissions.md).

### First setup and recovery { #first-setup }

On the first start without a Discord login the panel shows the setup page `/setup` with a one-time code from the
server log. If later no owner can get in any more, someone with access to the server can set up the login anew
through a recovery; all other settings stay. Both are described in
[Owners and permissions](../owner-and-permissions.md).

### Further login providers { #login-providers }

Under **Settings → Login → Add login provider** owners set up additional ways to sign in: **OpenID Connect**
(Keycloak, Authentik, Entra …) or **OAuth2** (e.g. GitHub). Every active provider gets a button on the login page.

**Discord stays mandatory:** on the first login through a provider each person links their Discord account once;
owner status, the admin permission and all permissions stay tied to the Discord ID. Per provider, team membership and the
tool group can be taken from the provider's groups. An owner removes old links on the provider's page under
**Linked accounts**. Setup in detail: [Login providers](../login-providers.md).

## Quick links { #quick-links data-rights="canManageQuickLinks admin" }

You maintain the column of links on the right of the dashboard under **Administration → Quick links**. Each link has
a **label**, an **address**, an **icon (emoji)** and an **order** (a smaller number comes first).

- **Global — visible to everyone:** the link appears for all team members.
- **Visible to these tool groups:** the link appears only for members of the chosen groups (several possible).
  Without a choice only admins see it.
- Admins always see all links.

Allowed are full addresses with `http://` or `https://` and pages in the panel starting with `/` (for example
`/docs`). Every link opens in a new tab.

## Grafana groups { #grafana-groups data-rights="canManageGrafana admin" }

Under **Administration → Grafana groups** you create groups that see only part of the logs in Grafana. Each group is
an organisation of its own in Grafana; its only data source goes through a filter of the panel. The Main Org stays
unfiltered and is meant for admins. This requires the Grafana integration including the log filter (see
[Integrations](../integrations.md)).

| Area | What you do |
|---|---|
| **Log filter** | Allow at least one job (without a job the group sees nothing). Categories, resources and levels narrow it down further. Once a category is set, all logs without a category drop out. **Save filter**. |
| **Assignment via tool groups** | Tool groups whose members belong to it, and the role (Viewer or Editor; Editor may use Explore but sees only filtered logs there too). **Save assignment** does not change Grafana yet. |
| **Sync: show preview** | Lists who will be added, whose role changes and who drops out. **Run sync** changes only the ticked accounts. Anyone without a Grafana account is listed below; you create the account in the “Grafana” tab of the team member. |
| **Dashboards** | Pick dashboards from the Main Org and **Transfer**: the group gets copies using the filtered data source; panels with server metrics are dropped. When a dashboard changes, transfer it again. |
| **Delete group** | Type the group name. Deletes the organisation in Grafana; the members' accounts stay. |

!!! warning
    Anyone who is also in the Main Org still sees everything there. A group only restricts once the team member is
    removed from the Main Org (“Grafana” tab of the team member). The sync deliberately does not do that on its own.

## Importing data { #import data-rights="canImportData admin" }

Under **Administration → Import** you take over players and sanctions from other systems: txAdmin (upload a file or
read it from the server), bans and timeouts of the Discord server, and CSV or JSON files with your own field
mapping – also for bans exported from an anti-cheat.

Every import first shows a **preview**, then runs in the background and can be **undone** as a whole. Players are
found only by their identifiers, never by name; a second run skips what is already there.

!!! note
    The import writes **only to the panel**: no kick, no ban on the game server or in Discord, no notice in the
    sanction channel. Only an admin grants the permission `canImportData`.

Entries the import cannot match to a player are named in the batch log with their identifiers. A saved field
mapping can be downloaded as a file and loaded again on another panel.

All sources and options in detail: [Import](../import.md).

## Queue priorities { #queue-priorities data-rights="admin" }

Under **Administration → Queue priorities** you give Discord roles a priority in the game server's queue (label,
Discord role ID, priority). A lower value goes first; without an entry 500000 applies. If a player has several
roles, the lowest number counts; on a tie, the order of joining.

Whether the game server has a queue at all is set on the game server itself (te_staff). Without a queue players
connect directly and these priorities have no effect.

## Security { #security data-rights="canViewSecurityConfig canEditSecurityConfig canViewSecurityWhitelist" }

The security checks run when a player connects to the game server. They are meant to keep out fresh troll accounts
and known cheaters. With **View security configuration** you see the pages below read-only; changing them needs
**Edit security configuration**.

### Account age { #account-age data-rights="canViewSecurityConfig canEditSecurityConfig" }

Under **Configuration → Security check**:

- **Minimum age (days):** how old a Discord account must be at least (0 to 365).
- **Account age check enabled:** switches the check on or off.
- **Automatic ban for too young accounts:** bans accounts that are too young automatically instead of just turning
  them away.
- **Discord ban for too young accounts:** whoever joins the Discord server with a too young account is banned there
  (their messages of the last 7 days are deleted). Off: they stay on Discord and are greeted as usual; the check when
  connecting to the game server is not affected.

If the panel cannot be reached while someone connects, the game server runs a fallback check of its own. It uses the
minimum age set here (and skips the age check while it is switched off here).

Changes apply at once to all new connections.

### CheaterStats { #cheaterstats data-rights="canViewSecurityConfig canEditSecurityConfig" }

CheaterStats is an external service that checks Discord accounts against known cheater data. Every query costs
tokens. Under **Configuration → CheaterStats** (only with the module switched on) you set for each endpoint when it
runs: **not available**, **manual only** (button in the player file), **only on first connect** or **automatically
on connect**. For each stage you set thresholds:

| Stage | Consequence |
|---|---|
| **Report only** | The player gets onto the server, the team gets a Discord notice. |
| **Refuse to join** | The player does not get onto the server but is not banned. |
| **Security ban** | The player is banned permanently and reported to the anti-cheat. |

There are also budgets and ban logic, ignored servers, token usage and an error list. An admin sets up access to
the service under **Settings → Integrations → CheaterStats** ([Integrations](../integrations.md)). Only team members
with `canRunCheaterStatsChecks` may trigger checks by hand.

### Security whitelist { #security-whitelist data-rights="canViewSecurityWhitelist" }

The **security whitelist** exempts individual accounts from the checks, for example test accounts or team members
with a young Discord account.

1. Open **Administration → Security whitelist** and click **+ Add**.
2. Enter the **Discord ID** and a **reason**.
3. Choose what is exempted: **ignore account age** and/or **ignore CheaterStats**.
4. **Add**. Editing and removing work from the list.

Adding, editing and removing need `canEditSecurityWhitelist`; viewing needs `canViewSecurityWhitelist`. Use the
whitelist sparingly: once an entry is removed, the next check treats the player normally again.
