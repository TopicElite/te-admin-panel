# Windows

What works with Windows today, both for the panel itself and for game servers (FXServer) on Windows.
This page only calls something "tested" when we ran it. Everything else is marked as **untested** or
**not supported**. Since 1.1.0 the panel can run as a Windows service, reaches files over SFTP instead of
shell scripts, and carries out deploy requests without `rsync`. We tested this on **Windows 11** (panel as a
service, file access locally and over SSH to the OpenSSH server of Windows, a deploy request with rollback);
Windows Server and an FXServer with te_bridge on Windows have **not** been tested yet. Each section says what
exactly ran.

## In short

| Setup | State |
|---|---|
| Panel in **Docker Desktop** on Windows 10/11 | Tested (Windows 11, WSL 2 backend) |
| Panel as a **Windows service** (JAR with WinSW), Windows Server or 10/11 | New in 1.1.0, **tested on Windows 11** (install, start, login, file access, deploy request with rollback); Windows Server untested; deploy requests copy without `rsync` ([below](#panel-as-a-windows-service)) |
| Panel on **Windows Server** in a Linux VM or WSL 2 | Untested ([below](#panel-on-windows-server)) |
| **FXServer on Windows**, panel elsewhere | Everything without file access works the same as on Linux; file access over SSH (SFTP) and deploy requests are new in 1.1.0, **tested on Windows 11** with folders of a test server (no running FXServer); the other file functions untested ([table](#game-servers-on-windows)) |

## Panel on Windows 10/11 (Docker Desktop)

Our Windows tests ran the panel image in Docker Desktop with the WSL 2 backend on Windows 11. Install it
as described under [installation with Docker](installation.md#with-docker). The notes on PowerShell, Git
Bash and ports in [development → Windows](development.md#windows) apply as well.

Inside the container the panel runs on Linux and brings its own `ssh` and `rsync`. Game servers on
other hosts work over SSH as described in [servers → SSH](servers.md#ssh); a game server on Windows needs
the OpenSSH server ([below](#folder-access-over-ssh)).

## Panel on Windows Server

Docker Desktop does not support Windows Server, so the container route above is not available there.
The options we know of, **none of them tested by us**:

- **The panel as a Windows service**, [next section](#panel-as-a-windows-service).

- **A Linux VM** (for example Hyper-V with Debian or Ubuntu) and inside it the panel with Docker or as a
  JAR with systemd, exactly as on any Linux host. For the panel this is an ordinary Linux installation; what
  is open is only the way to the game server's files (see below).
- **WSL 2 with Docker Engine** inside the Linux distribution, on Windows Server versions that offer WSL 2.

## Panel as a Windows service

New in 1.1.0 and **tested on Windows 11** (details below): the JAR with Java 25, started by
`deploy/jar/start.ps1` (the counterpart of `start.sh`) under the service wrapper
[WinSW](https://github.com/winsw/winsw) with the template `deploy/windows/te-admin-panel.xml`, running as
its own virtual account. Step by step: [installation → as a Windows service](installation.md#as-a-windows-service).
The server form suggests Windows example paths (`C:/FXServer/…`, `C:/te-panel/data/keys/…`).

**Tested** on Windows 11 (Insider build 26300) with WinSW 2.12.0, set up exactly as in the installation
guide (`install`, `sc.exe config … obj= "NT SERVICE\te-admin-panel"`, `icacls` as documented): the service
starts (44 s to the login page), runs as `NT SERVICE\te-admin-panel`, `start.ps1` gives no warning, Discord
login works. **Query host key** from the service account works and shows the same fingerprints as a local
`ssh-keyscan`; local folders (`C:/FXServer-test/dev/resources`) pass **Test connection** and show up in the
file tree of the deploy form; a deploy request from a local folder to a server over SSH copies without
`rsync` (target identical, backup in `C:\te-panel\data\deploy-backups`, status "Deployed"), and its
rollback restores the target exactly.

**Not tested yet:** stopping and restarting the service (Ctrl+C, `stoptimeout`), Windows Server 2022/2025,
the direction SSH → local, deleting and uploading again within a deploy request, symlinks and junctions,
upper and lower case in paths.

How it differs from Linux:

- deploy requests never use `rsync` there (Windows does not ship it, and rsync would read `C:/fivem` as
  host `C`). The panel copies file by file through its own file access instead — locally with Java,
  remotely over SFTP. The result is the same, it only takes longer for large paths
  ([servers → deploy requests](servers.md#deploy-requests));
- file access over SSH runs in Java (SFTP) and needs no `ssh` program. **Query host key** still starts
  `ssh-keyscan` of the Windows OpenSSH client;
- copying symlinks needs Developer Mode or the right to create symbolic links for the service account;
- the Grafana account linking calls a helper through `sudo` ([integrations](integrations.md)) and does not
  work.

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
| Deploy requests: transfer, backup, rollback | folder access (`rsync` only if both sides have it) | New in 1.1.0: copied file by file over SFTP or locally; **tested on Windows 11** local → SSH with backup and rollback, SSH → local untested |
| txAdmin tab "Configs" (`server.cfg`, `configs/*.cfg`) | folder access | New in 1.1.0 over SSH (SFTP), **untested**; untested locally |
| Items, shops, crafting: generate the Lua files on a server | folder access | New in 1.1.0 over SSH (SFTP), **untested**; untested locally |
| Item images uploaded into the inventory resource | folder access | New in 1.1.0 over SSH (SFTP), **untested**; untested locally |
| Import from txAdmin **from the server** | folder access (txAdmin profile) | New in 1.1.0 over SSH (SFTP), **untested**; untested locally — or upload the file |
| "Test connection": folder check | folder access | New in 1.1.0, **tested on Windows 11** over SSH (SFTP) and locally |

### Folder access over SSH

New in 1.1.0, **tested on Windows 11** against the OpenSSH server of Windows (Win32-OpenSSH, SSH user in the
Administrators group): host key, **Test connection** on `/C:/…` folders and a deploy request with rollback
worked. Untested: an SSH user **without** administrator rights, Windows Server. The panel reads and writes files over SFTP and runs
no shell command for that, so the OpenSSH server of Windows (an optional Windows feature) is all the game
server needs; no bash, no GNU tools, no `rsync` ([servers → SSH](servers.md#ssh)). Enter the folders as
`C:/FXServer/resources` or `/C:/FXServer/resources`. Windows has no POSIX owners and modes: new files take
the permissions of their folder, and the panel leaves permissions as they are. Deploy requests to and from
such a server copy file by file over SFTP.

Not yet checked on Windows: upper and lower case in paths, what the server reports for junctions, the error
codes when a file is renamed, and whether the SSH user may create symlinks.

#### Set up the OpenSSH server

In PowerShell as administrator on the game server:

```powershell
Add-WindowsCapability -Online -Name OpenSSH.Server~~~~0.0.1.0
Start-Service sshd
Set-Service sshd -StartupType Automatic
```

On Insider builds of Windows (and on systems without access to Windows Update) `Add-WindowsCapability`
can fail with "source files could not be found". Install the OpenSSH release from Microsoft with winget
instead, then start the service the same way:

```powershell
winget install --id Microsoft.OpenSSH.Preview -e
Start-Service sshd
Set-Service sshd -StartupType Automatic
```

Check that the Windows Firewall lets port 22 in (`Get-NetFirewallRule -Name *OpenSSH*`).

**The panel's public key:** for an account in the Administrators group, the OpenSSH server of Windows does
**not** read `~/.ssh/authorized_keys` but `C:\ProgramData\ssh\administrators_authorized_keys`, and only if
nobody but Administrators and SYSTEM has access to the file:

```powershell
Add-Content -Path C:\ProgramData\ssh\administrators_authorized_keys -Value 'ssh-ed25519 AAAA… te-panel'
icacls.exe C:\ProgramData\ssh\administrators_authorized_keys /inheritance:r /grant '*S-1-5-32-544:F' /grant 'SYSTEM:F'
```

(`*S-1-5-32-544` is the Administrators group in every Windows language.) An account without administrator
rights uses `C:\Users\<name>\.ssh\authorized_keys` as on Linux; that way is untested. Compare the host key
as described in [servers → SSH](servers.md#ssh), on Windows from `C:\ProgramData\ssh\ssh_host_*_key.pub`.

### Folder access "local" (panel on the same Windows machine)

The second way below is **tested on Windows 11**, the first one is not:

- **Panel in Docker Desktop on the same Windows 10/11 machine**, the FXServer folder mounted into the
  container as in [game servers on the same host](installation.md#game-servers-on-the-same-host). The panel
  then sees a Linux path and uses its own `rsync`, so deploy requests take the usual way. Our tests
  used a Docker volume of an FXServer running in a container, not a Windows folder. Not possible on
  Windows Server (no Docker Desktop).
- **Panel as a Windows service on the same machine**: the panel reads and writes local folders with Java
  only, and accepts folders such as `C:/fivem/server/resources` (forward slashes); the service account
  needs rights on them ([installation](installation.md#folders-and-ssh-keys-for-the-service)). Tested:
  **Test connection**, the file tree of the deploy form, and a deploy request from such a folder to a server
  over SSH, with rollback ([above](#panel-as-a-windows-service)). A local folder as the **target** of a
  deploy request is untested.

### Panel on Linux, FXServer on Windows

Everything in the table that needs no folder access works. For the rest, use folder access over SSH with
the OpenSSH server of Windows ([above](#folder-access-over-ssh), tested on Windows 11 with the panel as a
Windows service; a Linux panel against it is untested), or set file access to **No file
access** in the server settings: that server then is neither source nor target of deploy requests, and you
copy files to it yourself. Mounting the Windows folder on the Linux panel host (for example over SMB) and
using it as a local folder has not been tested.
