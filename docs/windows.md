# Windows

What works with Windows today, both for the panel itself and for game servers (FXServer) on Windows.
This page only calls something "tested" when we ran it. Everything else is marked as **untested** or
**not supported**; full Windows support is planned for a later version.

## In short

| Setup | State |
|---|---|
| Panel in **Docker Desktop** on Windows 10/11 | Tested (Windows 11, WSL 2 backend) |
| Panel on **Windows Server** | No supported way yet; a Linux VM on the server is the closest option ([below](#panel-on-windows-server)) |
| Panel as a **JAR directly on Windows** | Not supported |
| **FXServer on Windows**, panel elsewhere | Everything without file access works the same as on Linux; file access and deploy requests do not ([table](#game-servers-on-windows)) |

## Panel on Windows 10/11 (Docker Desktop)

Our Windows tests ran the panel image in Docker Desktop with the WSL 2 backend on Windows 11. Install it
as described under [installation with Docker](installation.md#with-docker). The notes on PowerShell, Git
Bash and ports in [development → Windows](development.md#windows) apply as well.

Inside the container the panel runs on Linux and brings its own `ssh` and `rsync`. Game servers on
other hosts work over SSH as described in [servers → SSH](servers.md#ssh), as long as **they** run Linux.

## Panel on Windows Server

Docker Desktop does not support Windows Server, so the container route above is not available there.
The options we know of, **none of them tested by us**:

- **A Linux VM** (for example Hyper-V with Debian or Ubuntu) and inside it the panel with Docker or as a
  JAR with systemd, exactly as on any Linux host. For the panel this is an ordinary Linux installation; what
  is open is only the way to the game server's files (see below).
- **WSL 2 with Docker Engine** inside the Linux distribution, on Windows Server versions that offer WSL 2.

## Panel as a JAR directly on Windows

Not supported in this version. The panel needs Java 25, which exists for Windows, but:

- the supplied start files are Linux only: `deploy/jar/start.sh` (POSIX shell) and the systemd unit;
  there is no Windows service wrapper;
- deploy requests start `rsync`, which Windows does not ship, and rsync reads a path such as
  `C:/fivem/resources` as host `C` — so even a copy between two folders on the same machine fails;
- file access over SSH starts `ssh` and `ssh-keyscan` with options that were only tried with OpenSSH on
  Linux and macOS;
- the Grafana account linking calls a helper through `sudo` ([integrations](integrations.md)).

## Game servers on Windows

For the panel, a game server is a set of connections (txAdmin, game database, te_bridge) plus,
optionally, access to its folders ([servers](servers.md)). Only the folder access depends on the
operating system of the game server.

| Function | Needs | FXServer on Windows |
|---|---|---|
| txAdmin: start, stop, restart plan, maintenance mode, resources, live console | txAdmin over HTTP | Not affected by the OS (tested with Linux FXServers) |
| Game database: player pages, characters, vehicles, factions, jobs, items from the database | MySQL/MariaDB connection | Not affected by the OS (tested with databases in Linux containers) |
| te_bridge, te_staff, te_jobs, te_world: in-game menu, reports, team actions, jobs, world | the resources in FXServer, HTTP both ways | Not affected by the OS (tested with Linux FXServers) |
| Import from txAdmin by **upload** | a file you upload | Works (does not touch the server) |
| Deploy requests: transfer, backup, rollback | folder access **and** `rsync` | **Not supported** — copy the files yourself |
| txAdmin tab "Configs" (`server.cfg`, `configs/*.cfg`) | folder access | Not supported over SSH; untested locally |
| Items, shops, crafting: generate the Lua files on a server | folder access | Not supported over SSH; untested locally |
| Item images uploaded into the inventory resource | folder access | Not supported over SSH; untested locally |
| Import from txAdmin **from the server** | folder access (txAdmin profile) | Not supported over SSH; untested locally — upload the file instead |
| "Test connection": folder check | folder access | Not supported over SSH; untested locally |

### Folder access over SSH

**Not supported** for a Windows FXServer. The panel sends small `bash` scripts over SSH that use GNU
coreutils and findutils (`realpath`, `stat`, `find -printf`, `sha256sum`), and deploy requests need
`rsync` on the server ([servers → SSH](servers.md#ssh)). The OpenSSH server of Windows starts `cmd` or
PowerShell instead. A Windows machine that has bash, the GNU tools and rsync installed has not been tried.

### Folder access "local" (panel on the same Windows machine)

**Untested.** Two ways could work; we have not run either:

- **Panel in Docker Desktop on the same Windows 10/11 machine**, the FXServer folder mounted into the
  container as in [game servers on the same host](installation.md#game-servers-on-the-same-host). The panel
  then sees a Linux path and uses its own `rsync`, so deploy requests would take the usual way. Our tests
  used a Docker volume of an FXServer running in a container, not a Windows folder. Not possible on
  Windows Server (no Docker Desktop).
- **Panel as a JAR on the same machine**: the panel reads and writes local folders with Java only, and
  accepts folders such as `C:/fivem/server/resources` (forward slashes). Reading, writing and listing could
  therefore work; **deploy requests do not** (rsync, see [above](#panel-as-a-jar-directly-on-windows)).

### Panel on Linux, FXServer on Windows

Everything in the table that needs no folder access works. For the rest, set file access to **No file
access** in the server settings: that server then is neither source nor target of deploy requests, and you
copy files to it yourself. Mounting the Windows folder on the Linux panel host (for example over SMB) and
using it as a local folder has not been tested.
