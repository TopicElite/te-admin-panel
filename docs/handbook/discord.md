# Discord

The panel comes with its own Discord bot: tickets, voice support, Discord sanctions, welcome messages and role
assignment, and a log of the server. This page describes how the team works with it. How the bot is set up (token,
roles, channels) is described for operators under [Discord setup](../discord.md).

!!! note "Only active modules, only the sending instance"
    Commands and buttons exist only for modules that are switched on. If two panels share one bot, only the one
    with “This instance sends to Discord” switched on under **Settings → Discord** answers. Commands and context
    menus follow the language of each member's Discord client (English, or German for a German client); buttons,
    forms and replies use the panel's system language. Some messages (voice support, ratings, logs) are still
    German; their labels below are quoted as the bot shows them.

## Ticket system { #tickets }

Players open tickets with a button in the ticket message. The bot creates a channel of its own for each ticket. None
of the `/ticket` commands has **options**: they always apply to the ticket whose channel you use them in. Outside a
ticket channel you only get a notice. Where input is needed, a form opens; commands without a form act at once.

Anyone with one of the roles of the ticket category may use the commands. The creator may also close the ticket.
If a category has **no** role, that is only Discord admins and the server owner: then no team member sees the
tickets of that category either. Anyone who sees the button may open a ticket.

### Managing a ticket { #ticket-manage }

| Command | Form | What happens |
|---|---|---|
| `/ticket claim` | User (optional), reason (optional) | Claims the ticket for you or the chosen user. The channel name gets the name added, the reason appears in the claim message. |
| `/ticket unclaim` | — | Releases the ticket, the channel name goes back. |
| `/ticket close` | Closing reason (required), addition | Closes the ticket and moves the channel into the category for closed tickets. Reasons: solved, no response, duplicate, wrong category, other (then the addition is required); after a Plane handover also “handed to development”. |
| `/ticket reopen` | Reason (optional) | Reopens a closed ticket. |
| `/ticket delete` | Confirmation tick (required), reason | Deletes the channel for good. A transcript is saved first. |

### Managing members { #ticket-members }

| Command | Form | What happens |
|---|---|---|
| `/ticket add` | Users and/or roles (up to 25 each, at least one choice) | Gives them read and write access to the channel. `@everyone` as well as bot and integration roles are refused. |
| `/ticket remove` | Choice from the users and roles added | Removes them again. The list shows at most 25 entries. |

### Close request and autoclose { #ticket-close-request }

| Command | Form | What happens |
|---|---|---|
| `/ticket closerequest` | Reason (required) | Asks the creator whether the ticket may be closed. They confirm (the ticket closes) or decline and write what is still open; the ticket then stays open. |
| `/ticket cancelcloserequest` | — | Cancels the close request. |
| `/ticket autoclose` | Preset (30 minutes, 6 hours, 1 day, 2 days) or “own date” | Closes the ticket at the chosen time. Own input only together with “own date”: `2d`, `6h`, `30m` or a date such as `23.06.2026` (then 23:59). A new message in the channel cancels the autoclose. |
| `/ticket cancelautoclose` | — | Cancels the autoclose. |

### Further ticket commands { #ticket-other }

| Command | Form | What happens |
|---|---|---|
| `/ticket rename` | New name (prefilled) | Renames the channel. Discord allows at most two renames in ten minutes; beyond that the bot waits a little. |
| `/ticket transfer` | Target category | Moves the ticket into another ticket category; permissions follow the new category. |
| `/ticket internal` | — | Creates the private thread “🔒 Intern” for team discussions. There is only one per ticket: if it exists, you are added and get the link; an archived thread reopens, a deleted one is created anew. |
| `/ticket plane` | see [Hand over to Plane](#plane-handover) | Hands the ticket to development. Only with the Plane module switched on. |

About the internal thread: all roles of the ticket category can see it without being pinged (through the thread
icon at the top of the channel). The creator and anyone added with `/ticket add` cannot see it, and the creator
cannot use the command either. When the ticket is deleted, the thread goes into the transcript.

!!! tip
    `/help` shows you a short overview of all commands in Discord, visible only to you.

### Ticket form { #ticket-form }

When opening a ticket, the player fills in a form set up per category (at most five fields). The answers appear in
the first message of the ticket; long answers follow in full in a separate message.

| Field type | What the player sees |
|---|---|
| Short / long text | Free input, optionally with a placeholder |
| Select list | Up to 25 options, one or several selectable |
| Single choice | 2 to 10 options, exactly one |
| Multiple choice | 1 to 10 checkboxes |
| Single checkbox | Yes/no; as a required field it must be ticked |
| Discord user | Pick members of the server (named in the ticket, not pinged) |
| File upload | Up to 10 files, optionally limited to images, videos or extensions; the bot uploads them into the ticket |
| Info text | Just a note in the form, without an answer |

### Buttons in the ticket { #ticket-buttons }

| Button | Where | Same as |
|---|---|---|
| **🔒 Close** | first message | `/ticket close` (also for the creator) |
| **📋 Claim** | first message | `/ticket claim` for you |
| **🛠️ Hand over to Plane** | first message, only in categories with a Plane project | `/ticket plane` |
| **🔓 Reopen** | message after closing | `/ticket reopen` |
| **🗑️ Delete** | message after closing | `/ticket delete` |
| **✅ Confirm**, **✋ Decline** | close request, only for the creator | close the ticket, or decline with an explanation |
| **❌ Cancel** | close request | `/ticket cancelcloserequest` |

### Hand over to Plane { #plane-handover }

If a ticket is work for development (bug, crash, mapping …), hand it over to the task tracker Plane with
**🛠️ Hand over to Plane** or `/ticket plane`. This only works while the Plane module is on and connected; the button
exists in categories that have a Plane project assigned. Anyone with access to the category may hand over.

| Step | What happens |
|---|---|
| Form | Project (prefilled from the category), title and summary (prefilled from the player's answers; please leave out names and Discord IDs), possible duplicates to attach to, tick “take over screenshots”. |
| In Plane | New item in the backlog with the ticket label, you are the creator. If you attach to an existing item, it only gets a comment. Several tickets can hang on the same item. |
| In the ticket | The player reads that their request is with development. The link to Plane is only in the internal thread, which is created if needed. |
| Feedback | State changes, assignments and comments from Plane appear as a line in the internal thread. The player sees none of it. |
| Reply proposal | When the item reaches the state for “deployed” or “live”, or is rejected, the bot puts a ready-made text into the internal thread: **Send**, **Send + close request**, **Edit** or **Discard**. A rejection only goes out through **Edit** with an explanation. |
| Ticket closed | If the ticket is closed, **Send** goes to the player as a private message. If the channel is already deleted, the player only gets the live message automatically. |
| Follow-up | Right-click a message in the ticket → **Apps → Attach to Plane** attaches text and images to the item as a comment. |
| In the panel | The ticket page (`/tickets/<number>`) shows the form, the assignee and the Plane state. It needs the permission `canViewTickets` and a role of the ticket category. Plane shows the link to it instead of player data. |

### Appeal against a sanction { #appeal }

If an **appeal category** is chosen in the ticket configuration, the sanction notice sent to the player has an
**Einspruch** (appeal) button. The player writes an explanation (20 to 2000 characters) and can attach up to five
evidence files. This creates a ticket in that category with the sanction, the explanation and the files. Each player
can have only one open appeal. Without a chosen category there is no button.

### Rating after the ticket { #ticket-rating }

Per category you can set whether the player is asked to rate the ticket with stars after it is closed (**off**,
**personal** or **team**). With **personal**, the first reply of a team member assigns the ticket to them
automatically and the rating counts for that person. Autoclose and tickets without a team reply never ask for a
rating. The results are under **Activity → Ratings**, see [Team](team.md).

### Ticket configuration { #ticket-config data-rights="canManageTicketConfig admin" }

Under **Administration → Ticket configuration** you set:

- **System configuration:** channel of the ticket message, Discord category for closed tickets, appeal category,
  title, text, images and footer of the ticket message. Channel, title and text may stay empty; without a channel
  there is no ticket message.
- **Ticket message in Discord:** **saving never sends anything.** If a message is already in the channel, saving
  (also changing a category) brings it up to date. A new message is posted only by **📨 Send message**, after a
  confirmation that names the channel. Once a message exists the button reads **🔄 Update message**; if the message
  was deleted in Discord, it sends a new one. After a channel change the old message stays in the old channel,
  delete it there by hand.
- **Reports from the game and internal thread:** report category, radius, maximum number of players, cooldown,
  hourly limit, how long images are kept, the screenshot switches and **Notify captured players** (see [Reports](#reports)).
- **Categories:** button text and emoji, Discord category, opening message (`{user}` = mention of the player),
  **team roles** (see and handle the tickets, empty = Discord admins only), ping role, images, rating, Plane
  project and **hidden category** (no button in the ticket message, only reachable through `/ticket transfer`).
  **Fields** opens the form fields of the category below (see [Ticket form](#ticket-form)).
- **Log:** every change (system, reports, categories, roles, form fields, message sent) is listed under
  **Settings → Log**, kind “Ticket configuration”, with person, time and the changed fields.

## Reports from the game { #reports }

Players type `/report <topic>` in the game (with the language `de` also `/melden <topic>`). The panel captures the reporter and every player within the configured
radius (same dimension), each with a screenshot, and opens a ticket in the report category. Screenshots need the
resource `screenshot-basic` on the game server; without it the report arrives without pictures.

### What the ticket contains { #report-ticket }

- **In the ticket** the reporter only sees the topic, the time and a sentence saying that all nearby players were
  reported along with them. They see neither names nor the number of players.
- **In the internal thread**, for each player: server ID, character, FiveM and Discord name, job, distance, state,
  vehicle (type and plate), weapon and buttons to the player file and the character, followed by the screenshots.
  Images arrive after about 20 seconds, late ones up to 60 seconds; anyone without an image is listed with the
  reason in the last image message.
- The captured players get **no** notice, unless an admin switched on **Notify captured players** in the ticket
  configuration: then everyone captured except the reporter gets a short message in the game that names nobody.
  A player may have several open reports, each with its own ticket.

!!! warning "Never mention captured players in the internal thread"
    An `@` mention in a private thread adds the person to the thread, and they would see everything. Refer to
    captured players by name only.

### Abuse and report ban { #report-ban }

Against abuse there is a cooldown per reporter, a maximum per hour for everyone together, and the **report ban**.
Anyone with a ban only gets a notice at `/report` to open a ticket in Discord instead. You set and lift it in the
player file (tab **Reports**) and on the Reports page, with the permission `canBlockReports`.

### Reports page { #report-page data-rights="canViewIngameReports canBlockReports" }

**Activity → Reports** lists all reports, including rejected ones (cooldown, limit, ban) with the reason. Filters:
status (**Ticket opened**, **Saved**, **Ticket failed**,
**Rejected**) and reporter. A report shows every captured player with their images (permission
`canViewIngameReports`). Below is the list of **report bans** with **Set ban** and **Lift**
(permission `canBlockReports`).

A panel that does not send to Discord opens no tickets; there, reports exist only on this page (status
**Saved**). Images are deleted a configurable time after the ticket is closed.

## Voice support { #voice-support }

When a player enters the support or analysis waiting room, the bot creates a temporary voice channel for them and
posts a notice in the team's notice channel.

### Flow { #voice-flow }

1. The player enters the **waiting room**. The bot creates the channel “Support | name” (or “Analysis | name”) and
   pings the configured role with a message.
2. On that message: **Join channel** takes you into the new channel, **Move user** moves the waiting player there
   from the waiting room, **User in panel** opens their player file.
3. If the player is still in the waiting room after five minutes (setting `voice-support.wait-reminder-minutes`), the
   bot pings a second time.
4. Optional: `/voice close` locks the channel for further team members while the conversation runs.
5. After the conversation, click **Doku** on the message. In the form you pick the topic and the result, describe
   the details and check the players involved (preselected: the waiting player and the players detected in the
   channel). Every chosen player gets the documentation as a note in their player file. Only team members can
   document.
6. Once the channel is empty, the bot deletes it. A support conversation counts towards the support activity of the
   team members involved, and the player is asked for a rating.

### Commands { #voice-commands }

| Command | What happens |
|---|---|
| `/voice close` | Locks the channel for further team members. Whoever is inside, and the roles with “Voice support: always access”, keep access. |
| `/voice open` | Opens the channel again; its permissions sync back to the category. |

The commands only work in a temporary support channel and only for members with a team role.

## Discord sanctions { #discord-sanctions }

You give and lift timeouts and bans on the Discord server with a command, through the right-click menu or in the
player file (see [Sanctions](sanctions.md)). Each action is recorded in the player file (tab “Discord”) and in the
sanction channel. This only affects Discord, not the game server.

### Commands { #mod-commands }

| Command | What happens | Permission |
|---|---|---|
| `/mod timeout <user>` | Timeout from 10 minutes to 28 days (7 days preselected). The user can neither write nor speak meanwhile. | `canDiscordTimeout` |
| `/mod timeout-remove <user>` | Ends a running timeout at once. | `canRevokeDiscordTimeout` |
| `/mod ban <user>` | Bans from the Discord server after the required tick “Yes, ban”. Optionally the bot deletes the user's messages of the last hour, 24 hours or 7 days. Also works for users who have already left (enter the Discord ID). | `canDiscordBan` |
| `/mod unban <user>` | Lifts a Discord ban (enter the Discord ID). | `canRevokeDiscordBan` |

In the command you only give the user, then a form opens: **reason** from a list (with “other”, the details are
required), optional **details**, the **duration** for a timeout, “delete messages” and the confirmation for a ban,
plus up to ten pieces of **evidence** (images, videos). The bot uploads the evidence to the sanction channel; the
links are stored in the player file. Lifting only asks for a reason.

### Right-click menu { #context-menu }

| Entry | What happens | Permission |
|---|---|---|
| User → **Apps → Discord sanction** | Form as with `/mod`; you pick the timeout duration or a ban from a list. For a ban, “Yes, ban” must be ticked. | `canDiscordTimeout` / `canDiscordBan` |
| User → **Apps → Add note** | Note in the player file, optionally with images or videos. Analysis notes only with the permission for them. | `canCreateUserNotes` (analysis: `canViewAndCreateAnalyzeNotes`) |
| Message → **Apps → Sanction** | Sanctions the author. The message is shown at the top of the form and copied with its attachments into the sanction channel as evidence, even if it has been deleted meanwhile. | `canDiscordTimeout` / `canDiscordBan` |

!!! warning "Panel permissions count"
    What matters are the permissions in the panel, not Discord roles. Anyone who is not active in the panel or lacks
    the permission is refused. The bot cannot sanction members whose role is equal to or above the bot's role. Each
    person can give at most five sanctions per minute.

### Recorded automatically { #auto-recorded }

- **Given directly in Discord:** timeouts and bans that someone gives or lifts through Discord's own menu are
  recorded in the player file with author and reason.
- **Back-filled:** whatever is active in Discord but missing in the panel is added when the player file is opened,
  at start-up and every night. Such entries are marked as back-filled and can be lifted as usual.
- **Spam trap:** anyone who writes in the spam trap channel automatically gets a 7-day timeout, and their messages
  of the last 24 hours are deleted. This applies **to team members too**, because hijacked team accounts also send
  advertising. Never write in that channel yourself.

## Welcome, verification and role assignment { #community }

The bot welcomes new members, assigns roles automatically and provides buttons for verification and choosing roles.

### What players see { #community-players }

| Part | What happens |
|---|---|
| Welcome | On joining (or only after accepting Discord's server rules) a message with a mention and a box with title, text, image and banner appears in the welcome channel. Optionally also a private message. |
| Farewell | Optionally a short line when someone leaves the server. |
| Auto roles | Roles every new member gets, immediately or after accepting the server rules. |
| Verification | A message with one button; a click gives or removes the configured roles, optionally only above a minimum age of the Discord account. With the **rules window**, the click first opens a window with a short version of the rules, a required tick and optionally a control question; the roles come only after submitting. For older Discord apps there is optionally a button “Formular lädt nicht?” (form does not load?), which sends the rules as a private message instead. |
| Role assignment | Panels with up to 20 roles. Modes: **toggle**, **only one**, **add only**, **remove only** (one button per role) or **selection dialog** (one button “Rollen anpassen” opens a window with all roles, the member's own already ticked), also as “only one”. Optionally only for members with certain roles. |

If an account is too young and the automatic ban applies, it gets neither a welcome nor auto roles.

### Setting it up in the panel { #community-setup data-rights="canManageDiscordCommunity admin" }

Under **Administration → Discord community**, tabs **Welcome & auto roles**,
**Verification** and **Role panels**:

- Next to each form a **preview** shows how the message looks in Discord. Placeholders such as `{user}`,
  `{user_name}`, `{server}` or `{member_count}` are replaced by the bot when sending; the full list is on the page.
- You post verification and role panels with **Send**. Later changes update the existing message,
  **Send again** posts it anew.
- If a message was deleted in Discord, the page shows it as **Not sent** or **Missing – deleted in Discord**
  again. It is only posted again through **Send**, never automatically.
- The latest confirmations of the rules window are at the bottom of the verification page under
  **Rules accepted**.
- Roles above the bot's role, team roles, roles with moderation permissions and roles managed by integrations
  cannot be assigned; the page marks them.

!!! warning
    Clicks on a button always go to the bot of the instance that sent the message. On an instance that does not
    send to Discord you can change the settings, but nothing is sent, welcomed or assigned.

## Discord logs { #discord-logs }

The bot writes a log of the Discord server into log channels.

| Area | Examples |
|---|---|
| Members | join (with account age and the invite used), leave (with roles), role, nickname and name changes, boosts |
| Messages | edited (old and new text), deleted (with content), bulk deletions |
| Moderation | ban, unban, kick, timeout, AutoMod, each with author and reason |
| Voice channels | join, leave, switch |
| Channels, roles, server | create, change, delete, permissions, emojis, stickers, webhooks, integrations |
| Invites | new invites |
| Verification and role assignment | verifications and errors of the community features |

Authors of bans, kicks, role and channel changes come from Discord's audit log. Who deleted a message or moved
someone in a voice channel often cannot be determined; then the log says “unknown”.

!!! warning "Privacy"
    So that edited and deleted messages show their text, the panel stores message contents for a configurable time
    (1 to 30 days, default 7). They appear only in the log channels, never in the panel. Ticket and team
    categories should be excluded, and only few people should see the log channels.

### Setting it up { #discord-logs-setup data-rights="canManageDiscordLogs admin" }

Under **Administration → Discord logs** you switch each event on or off, choose its own channel or the default
channel, and decide whether actions of the panel's bot are logged too. Logging only happens when the instance sends
to Discord.

## Further commands { #more-commands }

| Command | What happens |
|---|---|
| `/help` | Short overview of all commands, visible only to you. |
| User → **Apps → Open in panel** | Link to this user's player file in the panel. Who sees the entry is decided by the Discord server (server settings → Integrations); only someone allowed to view player files in the panel can open the link. |
| `/plane todo` | Creates a task in Plane: project, title, description, priority and up to five screenshots. Only with a team role and the Plane module switched on. |
| `/template-post` | Sends a template from the embed builder into a channel, see [Embed builder](embed-builder.md). |
