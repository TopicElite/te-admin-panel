# txAdmin

Under **txAdmin** you control the FiveM servers and edit their configs without logging in to txAdmin
yourself. At the top you pick the server; every server an admin has set up under **Settings → Servers**
is available ([Servers](../servers.md)). Below it the live status is always shown: **Connection to txAdmin**
("Connected (real time)" when the panel reaches txAdmin), **Server** (is it running), **Uptime** and **Next
restart**. All times of the panel are in its system time zone; lines that txAdmin writes into the console itself
(for example "FXServer Starting - …") keep txAdmin's time format.

For a live server a notice at the top reminds you: everything on this page takes effect immediately on the
server people are playing on.

## Permissions per server kind { #rights }

Every area has its own permission, separate for **test servers** and **live servers**. Being allowed to restart
a test server does not mean you may restart a live server. Whether a server is test or live is set by an
admin in the server settings. Tabs and servers you have no permission for do not appear at all.

| Permission | Test server | Live server |
|---|---|---|
| Start, stop, restart the server | yes | yes |
| Change the restart schedule | yes | yes |
| View resources | yes | yes |
| Control resources | yes | does not exist |
| Watch the live console | yes | yes |
| Enter commands in the console | yes | yes |
| View logs & panel log | yes | yes |
| Configs: all files, create, grant access (only an admin grants it) | yes | yes |

On top of that, **Manage maintenance mode** for the maintenance tab. With the same permissions, test servers can
also be operated through a personal [API token](api-tokens.md), live servers never.

!!! warning "txAdmin does not see who you are"
    The panel logs in with its own txAdmin account. Who triggered what is therefore only recorded in the
    **panel log** (Logs tab). Every action ends up there with your name, even when it fails.

## Overview { #overview }

The first tab combines server, restart schedule and the list **Players online**: server ID, player name,
Discord name and the character someone is currently playing. Clicking the Discord name opens the player
file, clicking the character opens the character page, provided you have the permissions for them. The list
refreshes every 30 seconds and can be filtered at the top.

!!! note "Names and characters only for the main server"
    For other servers only the count is shown. The main server is the server whose game data the panel
    uses.

### Start, stop, restart the server { #server-control }

**Start** asks once. For **Restart** and **Stop** the dialog shows who is on the server right now (with
names on the main server, otherwise only the count), and you have to **type the server name**. Both kick
all players from the server. txAdmin itself stays online; only the FiveM process is stopped or restarted. If
txAdmin refuses, its own reply is set apart in the message as "txAdmin replied: …".

!!! warning "A stopped server stays off"
    It only runs again once someone starts it. Not even the next scheduled restart starts it.

### Restart schedule { #schedule }

The regular restart times live in the txAdmin settings and are not changed here. You can:

- **Skip the next restart**: it is left out once, then the schedule applies again. Undo with **Re-enable
  skipped restart**.
- **Set** a **one-time restart at** a time. If that time has already passed today, tomorrow is meant. It
  must lie **before** the next regular restart, otherwise txAdmin refuses. Cancel it with **Cancel one-time
  restart**.

## Maintenance mode { #maintenance }

The **Maintenance mode** tab locks the server for everyone without clearance: they wait in the connection
screen and connect automatically as soon as maintenance ends. Here you:

- **Start maintenance** / **End maintenance**,
- **Kick players without a release**,
- edit the text **Shown on the connection screen** (heading and message) and **Save texts**,
- manage **Released Discord roles** (**+ Role**) and **Released users** (**+ User**, with a note).

Permission: **Manage maintenance mode**. The tab only exists for the main server; it needs no txAdmin access.

## Resources { #resources }

The list shows every resource with folder, status and version; at the top you search and filter by status.
The list is only available while the server is running.

On **test servers**, with **Control resources** you can start, stop, restart or `ensure` single resources
and use **refresh (read new resources)** to pick up newly added ones. The new status appears after one or
two seconds.

!!! note "Read-only on live servers"
    There, resources are controlled through the live console only.

## Live console { #console }

The server console runs live, as in txAdmin, with colours and time stamps. **Scroll automatically** keeps
the view at the end; if you scroll up, it stays put. **Clear display** only clears your own view. With **Enter
commands in the console** an input field appears below: `Enter` sends, `↑` / `↓` bring back the last
commands.

!!! danger "Console commands run without confirmation"
    They take effect immediately on the server and can do anything there, including stopping resources on
    a live server. Every command is recorded with your name in the panel log.

If a note says the panel's txAdmin account may not send commands on this server, the input field stays
locked: the account lacks the txAdmin permission *Console: Write*, and txAdmin would drop every command
without a reply. You can still read the console. An administrator grants the permission in txAdmin
([txAdmin account](../servers.md#txadmin-account)).

## Logs { #logs }

| Tab | Content |
|---|---|
| Server log | Events from the server: connections, chat, deaths, menu actions. Runs live, **Load older** goes further back |
| txAdmin actions | What was triggered in txAdmin; actions from the panel appear under the panel account |
| txAdmin system | Messages from txAdmin itself, for example on crashes and restarts |
| Panel log | The last 200 actions from the panel with name, target and result, including config changes (only the path, never the content) |

## Configs { #configs }

The **Configs** tab shows `server.cfg` and all files under `configs/` in the data folder of the selected
server, for example for secrets, permissions (`add_ace`) or settings that should be the same on several
servers. Clicking a file opens the editor. The tab needs no txAdmin access, but file access to the server.

- **Edit and save:** the editor colours commands, setting names, resources, values and comments; `Ctrl` +
  `S` saves, a **comment for the history** is optional. Saving only works if the file has not changed since
  you opened it. If someone changed it in the meantime over SFTP or in the txAdmin editor, the panel refuses
  and keeps your draft. On a live server it asks first.
- **History:** every change with person, comment and line count. **View** shows the difference or the
  whole file, **Roll back** puts the file back to an older state. Changes made outside the panel are saved
  as a separate state before the next save.
- **Compare with another server:** **Load difference** shows what differs in the same file on the selected
  server; **Copy content from …** copies it. That way you test a change on the test server and then
  bring it to the live server.
- **New config:** creates a file under `configs/` (lower-case letters, digits, “-” and “_”). It only takes
  effect once `server.cfg` includes it with `exec configs/<name>.cfg`.

!!! warning "Changes only take effect at the next restart"
    The panel runs nothing. A mistake in `server.cfg` can prevent the start. That is why the panel refuses
    when `endpoint_add_tcp` or `endpoint_add_udp` is missing or an `exec` points to a file under `configs/`
    that does not exist.

### Access per file { #config-access }

The **Configs** right of the respective server (only an admin grants it) allows all files, creating files
and granting access. In the editor under **Access** you additionally open a file to **tool groups** or
**Discord roles** and save with **Save access**. Whoever is listed there may see and edit the file,
including its history. Whoever has no access to a file does not even see it in the list. Files without
extra access show “managers only” in the list.

!!! note "Secrets in the history"
    The history stores the full content, including passwords and keys. It is only shown to people with
    access to the file.

## Updates of te resources { #updates data-rights="canUpdateResourcesTest canUpdateResourcesLive admin" }

Under **Updates** (in the menu next to txAdmin) the panel compares the te resources running on a server with
their official releases. A resource that is behind gets an **Update** button on a test server. The update runs
in steps, and the page follows them:

1. **Plan:** the panel downloads the release, checks its SHA-256 and its build attestation (the proof that GitHub
   built it from the official repository) and compares it with the folder on the server. Nothing is written yet.
2. **Check the plan:** which files are new, replaced or removed, which stay. Your own files, `config.lua`, files
   ending in `.local.lua` and what the panel generates are never touched. A shipped file you changed yourself is
   a **conflict**: it stays unless you tick **take the new file**.
3. **Install:** the panel makes a backup of the whole folder, writes the plan and loads the new version **now**
   (refresh and ensure through txAdmin, needs *Control resources* as well) or at the **next restart** of the server.
4. **Active** once te_bridge reports the new version. If it does not within two minutes after a restart, the
   update counts as failed: look at the console.

**Take back** puts the folder back as it was before the update, from its backup. If an update stops with "update
te_bridge first", update te_bridge on the same page first.

**Live servers** never update by themselves. Once an update is **active** on a test server, the same release shows
**Take over to live** on the live server (permission *Take te resource updates to live*): the panel uses the very archive that
ran on the test server, makes a plan of its own against the live folder, and the new files become active at the
**next restart** of the live server. Until then the old code runs. Without a test, only an owner can take an update
over, with a reason that goes into the log.

## When something is stuck { #troubleshooting }

| What you see | Cause |
|---|---|
| “The file was changed since you opened it” | Someone changed the config in the meantime. Compare with the history and make your change again; your draft is still in the editor |
| Connection “Disconnected” | The panel cannot reach txAdmin. It retries every few seconds; the message below gives the reason |
| “The resource list is only available while the server is running” | The server is stopped; start it first |
| “The txAdmin password is still marked as temporary” | The panel account has to log in to txAdmin once itself and set a permanent password; the operator takes care of that |
