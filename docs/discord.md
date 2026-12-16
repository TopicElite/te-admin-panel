# Discord

The panel talks to one Discord server (guild) through a bot of your own Discord application. The
bot is optional: the panel starts without it, and every Discord feature stays off until it is
connected. Pages that need the bot say "Discord bot not set up" with a link to "Settings → Discord" instead of failing.

## Connect the bot

Setting up Discord for the first time? [Setting up Discord step by step](discord-setup.md) covers the
whole way from the application to roles and channels. The short version:

The step **Discord bot** of the [setup guide](setup-guide.md) shows these instructions next to the
fields and builds the invite link with the needed permissions from the login's client ID.

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) and use the same
   application as for the login (or a new one).
2. **Bot → Reset Token** and copy the token.
3. **Bot → Privileged Gateway Intents:** turn on **Server Members Intent** and **Message Content
   Intent**. Without them Discord refuses the connection and the status shows "failed".
4. **OAuth2 → URL Generator:** scopes `bot` and `applications.commands`, then invite the bot to your
   server.
5. In the panel: **Settings → Discord**, enter the token and the server ID (right-click the server
   in Discord → *Copy Server ID*, developer mode must be on).

The panel connects as soon as both values are set and reconnects whenever one of them changes. No
restart is needed.

Pre-fill for automated setups (first start only, afterwards the settings page wins):

```bash
PANEL_SETTING_DISCORD_BOT_TOKEN=your-bot-token
PANEL_SETTING_DISCORD_GUILD_ID=123456789012345678
```

## Status

| Status | Meaning |
|---|---|
| not set up | token or server ID missing |
| connecting | the panel is connecting |
| connected | the bot is a member of the server |
| failed | token invalid, an intent is not enabled in the portal, or the bot is not on the server — the settings page shows the reason |

## Roles and channels

Once the bot is connected, **Settings → Discord** lists what the panel uses roles and channels for.
Every entry is a dropdown with the roles or channels of your server; there are no IDs to type. What
belongs to a module that is switched off is hidden and keeps its value. Role dropdowns only offer
roles a person can hold: `@everyone` and roles Discord manages (the bot's own role, integrations,
the booster role) are left out. Channels read `#name · Category`, categories `📁 Name`, so a category
is never mistaken for a channel.

**Nothing is required.** An entry without a choice switches that function off; the panel logs it
once. The same happens when a chosen role or channel is deleted in Discord. The one exception is a
required [whitelist](#whitelist).

Important roles:

| Entry | Effect |
|---|---|
| Team | Members with one of these roles may log in and count as team members. Without a choice only owners and admins can log in. Names, colors and order come from Discord (highest position first). |
| Whitelist proof | The role players need to join the FiveM server. Only checked while **Whitelist required** is on, see [Whitelist](#whitelist). |
| Grant whitelist | Granted and removed together with the whitelist in the panel. |
| Streamer, Donator | Shown on the player's page. |
| … ping | Mentioned in the matching message. |

Whoever loses the last team role in Discord is blocked in the panel, and their sessions and API
tokens end. Changing the choice on the settings page never blocks anyone: the panel only re-reads
who belongs to the team, so a wrong choice can be corrected.

Every change is recorded in the audit log.

The spam trap is a channel that bots fall for: whoever writes there gets a seven-day timeout and
loses the messages of the last 24 hours. Never choose a normal channel.

## Whitelist

The switch **"Whitelist required"** (Settings → Discord, off by default) decides whether players
need the role "Whitelist proof" to join the FiveM server. It takes effect with the next join.

| Switch | Situation | Join |
|---|---|---|
| off | any, even with a role chosen | no whitelist check |
| on | role chosen | only players with the role |
| on | no role chosen, the role was deleted in Discord, or the bot is not connected | **nobody** |

A required whitelist that cannot be checked rejects everyone instead of letting everyone in. The
player is told that the whitelist cannot be checked right now, the panel logs the reason once, and
the Discord tab shows a warning until it is fixed or the switch is turned off. You may turn the switch
on before choosing the role.

## Discord membership { #discord-membership }

The switch **"Discord membership required"** (Settings → Discord, on by default) decides whether
players must be members of the Discord server to join the FiveM server. It takes effect with the next
join.

| Switch | Join |
|---|---|
| on | only members of the Discord server; without a connected bot membership cannot be confirmed, so **nobody** gets in |
| off | membership is not checked, also without a connected bot |

Either way a player needs a linked Discord account: the panel knows players by their Discord ID, and
the game server turns away anyone whose FiveM connection carries no Discord identifier. A required
whitelist still applies when the switch is off (and still needs the bot), and so do bans and the
security checks.

## Message templates

**Settings → Discord → Templates** decides how the messages of the panel look in Discord: team
notifications (bans, warnings, Discord sanctions, security, observation, voice support, deploy
requests, maintenance), the private notices to players, the changelog post, every ticket message
(opened, claimed, transferred, auto-close, close request, closed, deleted …), the rating thread,
`/help`, Plane hand-overs, in-game reports, the Twitch live post and the drafts of the faction
announcements (warning, dissolution, test phase, alliance: title and text prefill the announcement dialog,
the team can still change them before saving). Each kind has one template per language:

| Field | Where it shows |
|---|---|
| Header | small line above the title, e.g. `{ping}` or `{panel.name}` |
| Title, Text | heading and text; Discord markdown |
| Colour | color bar of the message |
| Thumbnail, Image | thumbnail beside the title, image below the text: an `https` address or a placeholder such as `{panel.logo}` |
| Footer, Timestamp in the footer | footer lines and, if on, the time of the message |

Lists, code blocks and buttons are added by the panel between the image and the footer; they are not
part of the template. Discord's newer message layout has no icons in header or footer, so use the
thumbnail instead.

**Placeholders** are written as `{name}`. Every template offers the global ones — `{panel.name}`,
`{panel.url}`, `{panel.logo}` (your uploaded logo, only when the panel runs under `https`),
`{server.name}` (community name from Settings → Appearance, otherwise the Discord server's name),
`{date}`, `{time}` — plus the ones of its kind, listed on its page (for example `{player.mention}`,
`{reason}`, `{until}`). Saving rejects unknown placeholders, invalid colors and addresses, and texts
that exceed Discord's limits.

You do not have to type them: enter `{` in any field and a list of the placeholders this template
allows opens at the cursor, with a short description and an example value. Keep typing to filter,
choose with the arrow keys and press Enter or Tab (or click), Esc closes it. The button
"Insert placeholder" below each field (or Ctrl+Space) opens the same list. An unknown placeholder
is flagged below its field while you type.

**Optional values:** a line in which a placeholder stays empty is left out. `**Until:** {until}`
disappears for a permanent ban, `{ping}` for an unassigned role. Keep optional values on a line of
their own.

The Twitch live post stays a classic embed: the header becomes its author line, the thumbnail its
icon. The text above the embed is set in the Twitch integration.

**In-game texts** live on the same page: the cards of the FiveM connect window (not on Discord, not
whitelisted, banned, temporarily banned, security check, …) with upper line, title, text and footer,
and the kick reasons (ban, temporary ban, maintenance, …) as one text, plus the messages in the game (title
of the message after a warn or ban from the staff menu, the notice to players captured by a `/report` when
"Notify captured players" is on). They have no color, images or
preview; `{date}` and `{time}` are plain text there. Kick reasons and connect cards sent by the
panel take effect at once. The texts the staff menu `te_staff` shows without asking the panel (missing
Discord id, waiting queue, maintenance card, button labels, kicks from the staff menu) are fetched by
the game server every five minutes. The addresses behind the buttons and the logo of the cards are set
on the game server, in `te_staff/config/config.lua`: `discordInvite`, `unbanUrl`, `cardLogo` (empty = no
button, no logo).

**Languages:** every template exists in English and German, each with its own neutral default. Discord
and the game always get the version in the panel's **system language** (Settings → Appearance), not the
language of the person who reads it. The editor has a tab per language (the system language is marked as
"sent"); each tab keeps its own text, is saved and reset on its own, and the list shows which language
you changed. When you switch the system language, the panel sends the other version from then on, so
check its tab first. Dates and numbers the panel writes as plain text (in-game `{date}`/`{time}`,
durations, the CheaterStats quota) follow the system language too; Discord timestamps are shown by
Discord in each reader's own language and time zone.

The page shows a live preview with sample values. Without changes the neutral default applies;
**Reset to default** brings it back for the language of the tab. Every change is recorded in the
audit log, with its language. Only administrators can change templates.

## Ticket message

The ticket message with the category buttons is set up under **Administration → Ticket configuration**.
Saving there never posts anything: an existing ticket message is updated, a new one is posted only by
**Send message**, after a confirmation that names the channel. Channel, title and text may be left empty.
Every change of the ticket configuration is recorded in the audit log (kind *Ticket configuration*).
Details for the team: handbook page Discord, section *Ticket configuration*.

## Two instances, one bot

A test system may use the same bot as the live panel. Discord then delivers every event to both. Turn
off **"Diese Instanz sendet an Discord"** on one of them: that instance still reads members and
roles, but posts nothing, grants no roles, answers no buttons or commands and does not register
slash commands. It is on by default.

## Without a bot

- Owners and admins can log in; other team members only once the bot runs, because their team
  role cannot be checked before.
- Background jobs that need Discord are skipped and logged once.
- Notifications are not sent.
- Roles and channels cannot be chosen; saved choices stay.
