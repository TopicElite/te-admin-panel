# Servers

The panel works with any number of FiveM servers: one live server, a live and a test server, several
servers on one host, or servers on other hosts over SSH. They are set up under **Settings → Servers**
(`/settings/servers`, administrators only).

## Fields

| Field | Meaning |
|---|---|
| Name | Shown everywhere; typed in to confirm stopping, restarting and deleting. Unique |
| Key | Derived from the name when the server is created (`Test Server` → `test-server`), then fixed. Used in URLs and in the API |
| Kind | `TEST` or `LIVE`: warnings, confirmations and which set of txAdmin permissions applies |
| Order | Order in lists and in the server switch |
| Main server | The server whose game database and bridge the panel uses for players, characters, vehicles and everything else that reads or writes game data. Only for it the panel knows the players online by name and the maintenance mode, and only its bridge may report to the panel. Exactly one; choose another one to hand it over (the page asks before it changes). To only look at another server's characters, vehicles and stashes, use the [server picker](#game-data-of-another-server) instead. Independent of the kind: a single server is the main server and still a test or live server |
| File access | None, local folder, or SSH |
| `resources/` folder | Absolute path of the resources folder |
| Data folder | FXServer data folder with `server.cfg`; empty = parent folder of `resources/` |
| txAdmin profile | txAdmin's profile folder with `admins.json` and `data/playersDB.json`, read only by the [import](import.md); empty = `default` next to the data folder when that lies directly in a folder named `txData` |
| SSH host, port, user, key | Only for SSH. The key is a **path on the panel host** (Docker: `/ssh/…`); the private key itself is never stored |
| txAdmin URL, user, password | Own txAdmin account with exactly the permissions the panel needs ([txAdmin account](#txadmin-account)) |
| FXServer URL | The FXServer itself; serves `players.json` (number of players) |
| Game database | MySQL/MariaDB of the server. Each server gets its own connection pool, built on first use and rebuilt after every change of the server |
| Game database time zone | The time zone the game database writes its times in, usually that of the game server (`Europe/Berlin`). Empty = the [system time zone](configuration.md#time-zone) of the panel. The panel converts every time it reads or writes there, so pages show them in the system time zone |
| Bridge | URL (`http://<host>:30120/te_bridge`) and key of the [te_bridge](bridge.md) resource. Every server gets its own key; it is set as `te_bridge_key` on the game server and never sent, both sides sign each request with it; **Generate key** makes one and shows it once. The panel sends to the bridge of the main server and accepts reports only from the main server's bridge, from its host or a **further allowed sender** (addresses or networks, for a panel in Docker, behind NAT or a proxy: [te_bridge](bridge.md#panel-in-docker-behind-nat-or-a-proxy)) |
| Framework | Reported by te_bridge (ESX, QBCore, Qbox) when you press **Test connection**; read-only. Picks the framework profile of the [game database mapping](game-database.md) unless you choose one there |
| Detected in game | Reported by te_bridge with the same test: per [integration area](bridge-api.md#integrations) (framework, inventory, fuel, keys …) the setting, the script in use with its version, and whether the built-in fallback answers and why. Read-only; it is changed on the game server in `te_bridge/config/config.lua`. Below it, from a te_bridge that checks them: resources that need a newer te_bridge, and newer releases of the running resources ([update check](configuration.md#update-check)); **Updates** in the menu installs them ([updating te resources](installation.md#updating-resources)) |

Passwords and keys are encrypted with `panel.secret-key` ([configuration](configuration.md#secret-key)).
They never go back to the browser: the form only shows whether a value is set, an empty field keeps it.
If the address a secret belongs to changes (txAdmin URL, database host or port, bridge URL) and no new
secret is entered, the stored one is dropped. Otherwise pointing a server to another host would be
enough to read it out.

**Test connection** reads the folders, signs in to txAdmin, connects to the game database and asks the
bridge; then the bridge calls the panel back (**Bridge to panel**), which finds a wrong `te_bridge_url`
and a refused sender address. It changes nothing except the reported framework and integrations.

Each line ends in **OK**, **Error** or **Not checked**. **Not checked** is no fault of the connection: the test could
not run. Today that is **Bridge to panel** with a te_bridge older than the panel (it does not know the route
`/v1/server/panel-check` yet); install the te_bridge from the same release as the panel, the line names the version
the server runs. A failed game database connection is said in plain words (user or password wrong, database
missing, user without rights on it, server unreachable); anything else shows the driver's message.

**Requests of the bridge** shows the last request the panel took from this server's bridge and the last
one it refused, with time, sender address and reason (since the last start of the panel; only requests
with a valid signature are listed). When the sender address was the reason, **Allow this sender** adds it
to the further allowed senders. A refusal also shows up as a card on the dashboard of owners and
administrators. Refused because the server is not the main server is a note, not an error.

**Deleting** a server removes its connection data, its config files in the panel and their history.
Nothing changes on the server itself; the txAdmin action log stays in the database with the server's name.

Every change is written to the audit log (Settings → Log) with old and new value, secrets only as
"changed". SSH and database ports count only once their host is set, so a server without SSH or database logs no
default port.

## txAdmin account { #txadmin-account }

The panel signs in to txAdmin with an account of its own, not with yours or the master account: its
actions then appear under that name in txAdmin, and its rights can be narrowed without touching anyone
else. Create it per server in txAdmin under **Admins → Add Admin**: a name such as `te-panel`; Discord and
Cfx.re IDs are not needed. Tick these permissions (names as txAdmin 8 shows them):

| txAdmin permission | Used for | Give it |
|---|---|---|
| `control.server` (Start/Stop Server + Scheduler) | start, stop, restart, restart schedule | always |
| `console.view` (Console: View) | live console | if anybody reads the console in the panel |
| `console.write` (Console: Write) | typing into the console | only if anybody may type in the panel |
| `server.log.view` (View Server Logs) | server log | for the logs tab |
| `txadmin.log.view` (View System Logs) | system and action log | for the logs tab |
| `commands.resources` (Start/Stop Resources) | resource buttons | **test servers only**; the panel never controls resources on a live server, leave it off there |

Nothing else: no *All permissions*, no admin management, no settings, no player actions (ban, warn, kick …)
and no *server.cfg* editor (config files go through the
[file access](#file-access)). Status and the resource list need no permission. The
[import](import.md) reads txAdmin's files, not through this account.

Without `console.write` the console tab of that server stays read-only: the panel asks txAdmin for the
account's permissions and locks the input with a note, and a command sent anyway (also through the API) is
refused and logged as failed. txAdmin itself would drop such a command without a reply. After granting the
permission in txAdmin, reload the page.

txAdmin shows a temporary password for a new account. Sign in with it once in the browser and set the
final password, then enter that one in the panel; with the temporary one the panel's login stops with a
note. After several wrong passwords txAdmin blocks logins from the panel's address for 15 minutes.

## Permissions

Permissions are granted **per kind, not per server**: one set for test servers, one for live servers.

| Permission | Test | Live |
|---|---|---|
| Start, stop, restart the server | `canControlTxAdminTest` | `canControlTxAdminLive` |
| Change the restart schedule | `canManageTxAdminScheduleTest` | `canManageTxAdminScheduleLive` |
| See resources | `canViewTxAdminResourcesTest` | `canViewTxAdminResourcesLive` |
| Control resources | `canManageTxAdminResourcesTest` | — (console only) |
| Read the console | `canViewTxAdminConsoleTest` | `canViewTxAdminConsoleLive` |
| Type into the console | `canUseTxAdminConsoleTest` | `canUseTxAdminConsoleLive` |
| See logs | `canViewTxAdminLogsTest` | `canViewTxAdminLogsLive` |
| All config files | `canManageTxAdminConfigsTest` | `canManageTxAdminConfigsLive` |

Why per kind: what separates trust is whether people are playing on a server, not which of three test
servers it is. The set of permissions stays the same size however many servers there are, a new server needs
no new grants, and changing the kind of a server moves it to the other set at once. Single config files
can still be shared per server and file.

## File access

The panel only touches files **below the two folders** of a server. Every path is checked in one place,
for local folders and SSH alike, before anything happens:

- no `..`, no backslashes, no drive letters, no control characters;
- symlinks are resolved first; a path that leaves the folder is refused, so is a dangling symlink;
- config files (`server.cfg`, `configs/*.cfg`) allow no symlink at all;
- the folder itself cannot be overwritten or deleted.

Writing is all or nothing: the content goes to a temporary file, is compared by SHA-256 and only then
replaces the target. An existing file keeps its owner, mode and inode. A new file takes owner and mode
from its folder, a new config file from `server.cfg`. Passing on the owner needs root; without it, new
files belong to the panel user, so run FXServer as the same user or share a group.

Not allowed as a folder: whole drives and top-level folders, `/etc`, `/proc`, `/sys`, `/dev`, `/boot`,
on Windows `Windows`, `Program Files` and `ProgramData`, and (local) anything that overlaps the panel's own
data folder.

## SSH

Requirements on the server: an SSH user with access to the folders and the SFTP subsystem of the SSH
server (on by default in OpenSSH). The panel reads and writes files over SFTP and runs no command on the
server for that, so neither a particular shell nor any tool is needed. `rsync` on the server is optional:
deploy requests use it when it is there and copy file by file over SFTP otherwise, see
[deploy requests](#deploy-requests). The panel host needs `ssh-keyscan` for **Query host key**, and `ssh` and
`rsync` only for the faster rsync way (all included in the Docker image).

On a game server running Windows with the OpenSSH server, enter the folders as `C:/FXServer/resources` (or
`/C:/FXServer/resources`, the form SFTP uses). Windows has no POSIX owners and modes: new files take the
permissions of their folder. This is new in 1.1.0 and tested on Windows 11, not yet on Windows Server, see
[Windows](windows.md#game-servers-on-windows).

1. Create a key pair without passphrase for the panel and put the private key where the panel can read
   it (Docker: the folder mounted at `/ssh`, readable for `PUID`).
2. Add the public key to `~/.ssh/authorized_keys` of the SSH user (Windows, account in the Administrators
   group: `C:\ProgramData\ssh\administrators_authorized_keys`, see
   [Windows](windows.md#set-up-the-openssh-server)).
3. Save the server in the panel with file access **SSH**.
4. **Query host key** shows the fingerprints the server presents. Compare at least one of them **on the
   server itself**. This lists the fingerprints of all host keys, wherever the server keeps them. The port is
   the one sshd listens on **on the server itself** (`sudo sshd -T | grep -i '^port'`), usually 22. It is
   only the port entered in the panel when no port forwarding or NAT is in between; the panel page shows
   the command with the entered port and, if that is not 22, also with 22:

   ```bash
   ssh-keyscan -p 22 127.0.0.1 | ssh-keygen -lf -
   ```

   Or from the key files: `sudo sshd -T | grep -i '^hostkey'` names them (usually
   `/etc/ssh/ssh_host_*_key`, on some systems elsewhere), then `ssh-keygen -lf <file>.pub` for each.
   The panel shows SHA-256 fingerprints, as current OpenSSH does by default.

   On a **Windows server** with OpenSSH there is no `sudo` and no `sshd -T`. The `ssh-keyscan` command above
   works in PowerShell as well; the key files are in `C:\ProgramData\ssh` and only readable for
   administrators, so in PowerShell as administrator:

   ```powershell
   ssh-keygen -lf C:\ProgramData\ssh\ssh_host_ed25519_key.pub
   ```

5. **Confirm** them. Without confirmed host keys the panel does not connect.

From then on only exactly these keys are accepted (`StrictHostKeyChecking=yes`, one `known_hosts` file
per server below `<panel.data-dir>/ssh`, written from the database). Your own `~/.ssh/config` and
`known_hosts` are not used. If a server presents another key, every access stops with an error: after a
reinstallation, compare and confirm the new key; otherwise somebody may be in between. Changing the host
or the port drops the confirmed keys.

The panel sends fixed scripts over SSH. Paths and contents travel on standard input, never as part of a
command line.

## Roles

Two jobs are assigned on the server list under **Roles**. Left on "Automatic", the only server of the
matching kind takes the job; with two candidates nobody does until you choose.

| Role | Usual kind | What it does |
|---|---|---|
| Workshop server | test | The panel writes generated files here (items, shops, garages, economy). Default source of new deploy requests. The restart buttons of the inventory pages act on it |
| Default target | live | Preselected target of new deploy requests. Publishing items, shops, crafting or garages creates a request from the workshop server to this server. Only a transfer to this server counts as published |

## Which server is used for what

| Feature | Server |
|---|---|
| txAdmin (`/fivem/txadmin`) | every server with txAdmin access, switched by `?server=<key>` |
| Configs | every server with file access and a data folder |
| Players online by name, maintenance mode | the main server |
| Weapon catalog (`weapons.lua`) | the main server |
| Game data (players, characters, vehicles, jobs …), bridge | the main server; on the character, vehicle and stash pages the server you picked there ([below](#game-data-of-another-server)) |
| Generated Lua files, restart buttons of the inventory pages | the workshop server |
| Deploy requests | source and target chosen per request; preselected from the roles |
| API `/api/v1/txadmin/{server}/…` | test servers only, `GET /api/v1/txadmin/servers` lists them |
| API deploy requests | source: test servers only; target: any server with file access (`GET /api/v1/deploy-servers`) |

## Game data of another server

With two servers that both have a game database, for example two live servers or a live and a test server, you
can look at the second one without changing the main server. Below the heading of **Characters**, **Vehicles**
and **Stashes** there is **Game data from [server] Switch**; it lists every server with a game database.

- The choice is yours alone and lasts until you sign out; everybody else keeps seeing the main server.
- It applies to every game data page: the lists, a character, its jobs and phone, a vehicle, a stash. Changes
  on these pages go to the chosen server as well, through its game database and its bridge, so a page never shows
  one server and changes another.
- The detail pages (character, vehicle, stash, phone) name the server below their heading.
- While another server is chosen, every game data page shows a warning with **Back to the main server**. On a
  detail page it stays on that page and shows the same character, vehicle or stash on the main server; if it does
  not exist there, you land on the list.
- It grants nothing: each page needs the same permissions as before, and the pages only exist while their module
  is on. The player record (`/user/…`), the live map, players online and reports stay on the main server.

Making another server the **main server** changes all of this for everybody; the server page asks before saving.

## Several servers { #several-servers }

One panel can hold the permissions of a live and a test server. Every configured server with a bridge key
may call the panel.

- **Permissions and settings** reach every server: tool, IC menu and FiveM groups, the team list, the
  maintenance kick filter, the ban check on connect, bans and warnings from the staff menu, team actions.
- **Player data** comes only from the main server: players online, playtime, joins and characters, duty,
  reports, anti-cheat events. Another server's reports of this kind are accepted with `204` and dropped,
  without an entry under *Requests of the bridge* and without a dashboard card.
- **Where a group applies**: each tool, IC menu and FiveM group has *Applies on* with *All servers* (the
  default), *Live servers only*, *Test servers only* or *Selected servers*. On a server outside its scope the
  group does not count: a tool group outside makes the member no team member in the game there, an IC group
  leaves only the member's own IC permissions, a FiveM group is not granted. The default FiveM group always
  applies. Admins and owners count everywhere. Panel permissions in the browser are not affected.
- **Switches per server** (server page, card *Other servers*, not shown for the main server):
  *Check bans* (on by default) checks panel bans and ban evasion when a player connects to this server;
  *Record team actions* (on by default) keeps team actions of this server in the team action log, marked
  with the server. The main server always does both.
- The maintenance mode only applies to the main server. The panel still sends its own pushes (permission
  refresh, group changes, maintenance, UI theme) only to the main server; another server fetches permissions
  when a player connects or loads a character, and groups when te_bridge starts.

## Deploy requests

A deploy request names its **source** and **target** server: any two different servers with access to
their `resources/` folder, local or over SSH, test or live in any direction. "Delete only" has no source.

| Source | Target | Way |
|---|---|---|
| local | local | one `rsync` on the panel host |
| local | SSH, or SSH → local | one `rsync` over SSH |
| SSH | SSH | through the panel: everything is pulled into `<panel.data-dir>/transfer` first, then pushed; the two servers need not reach each other. Needs free disk space for the largest path |

`rsync` is used when the panel host has it (never when the panel runs directly on Windows) and every
server reached over SSH offers it: the panel asks such a server once (`rsync --version` over SSH, the answer is
kept for ten minutes), a game server on Windows never counts. It compares files by content, not by size and time. Otherwise the panel copies the path itself, file
by file over SFTP or its local file access, the same ways as in the table: the result is the same (files only
the target has stay, symlinks stay symlinks), only every file is written anew instead of skipping unchanged
ones, so large paths take longer. Files of any size are streamed, never held in memory as a whole. Creating
symlinks on Windows, on the panel host or on a game server, needs Developer Mode or the right to create
symbolic links. Backup, restore and rollback
take the same way as the transfer.

A request whose source and target are the same folder or lie inside each other is refused when it is
created or edited, and the deploy list offers no transfer for such a request. Before anything changes, the
panel checks every path on both sides and that rule again. Each path that exists on the target is backed up first, always on
the panel host (`<panel.data-dir>/deploy-backups`, kept for `deploy.backup-retention-days` days, a
setting on the tab "Operations"). If a path
fails, every path with a backup is put back. A later rollback deletes each path on the target and copies the
backup back; paths that were new are removed, and so are the folders the transfer created for them once they
are empty. A rollback is refused once the target server points to another host or folder than at the time of
the backup. Who rolled back, when, and the log per path stay on the request. Backup folders are named by the
date and time in the panel's time zone.

After copying, files get the owner of the `resources/` folder (with the permission to give files away) and
plain modes: folders `755`-like, no file executable, everybody may read.

Transferring, rolling back and marking a request as done need **Manage deploy requests** plus the permission for
the kind of the target server:

| Permission | Test | Live |
|---|---|---|
| Carry out deploy requests | `canTransferDeployRequestsTest` | `canTransferDeployRequestsLive` |

There is no separate approval step: starting the transfer is the approval, so this permission for the target
server decides who may deploy there. How to submit, transfer and roll back a request is in the user guide under
[Deploy requests](handbook/deploy.md).
