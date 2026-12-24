# Installation

The panel ships in two forms built from the same code:

| Form | For | Files |
|---|---|---|
| **Container image** `ghcr.io/topicelite/te-admin-panel:<version>` | Hosts with Docker | [`deploy/docker-compose.yml`](../deploy/docker-compose.yml), [`deploy/.env.example`](../deploy/.env.example) |
| **JAR** `te-admin-panel-<version>.jar` from the release page | Hosts where you run Java yourself | [`deploy/systemd/te-admin-panel.service`](../deploy/systemd/te-admin-panel.service), [`deploy/jar/panel.env.example`](../deploy/jar/panel.env.example), [`deploy/jar/start.sh`](../deploy/jar/start.sh) |

To work on the code, see [development](development.md) instead. Panel or game servers on Windows:
read [Windows](windows.md) first, it lists what works there and what does not.

Whichever you pick, the panel needs:

- a **panel database**: MariaDB 10.6+, MySQL 8.0+ or PostgreSQL 14+ ([databases](database.md)). The
  Compose file brings MariaDB along;
- four values: `PANEL_SECRET_KEY`, `PANEL_OWNERS`, `PANEL_BASE_URL` and the database password
  ([configuration](configuration.md#required-properties));
- a **Discord application** of your own for the login. You enter it in the panel during the first
  start, not in a file ([first start](owner-and-permissions.md#first-start-setup-with-a-one-time-code));
- a **reverse proxy with TLS** in front of it for anything but a test ([below](#reverse-proxy)); a test
  on your own computer runs without one ([address and port](#address-and-port)).

Everything else — bot, roles, channels, game servers, modules, integrations — is set up in the panel;
the [setup guide](setup-guide.md) walks you through it after the first login.

## With Docker

Requirements: Docker Engine 24+ with Compose v2 (on Windows and macOS: Docker Desktop), 2 GB of free
memory. Images exist for `linux/amd64` and `linux/arm64`.

### Which version

Every release is listed on the [releases page](https://github.com/TopicElite/te-admin-panel/releases)
with its notes. Its image is published as `ghcr.io/topicelite/te-admin-panel` with these tags:

| Tag | Points to |
|---|---|
| `<x.y.z>` (for example the version on the releases page, without the leading `v`) | exactly this release; pre-releases (`1.2.0-rc.1`) get only this tag |
| `<x.y>` | the newest bugfix release of that line |
| `latest` | the newest final release |

Take the newest release from the releases page and pin it in `.env` with `PANEL_VERSION`; then an
update only happens when you change that line ([updating](#updating)). `latest` follows every release
by itself, including ones whose notes ask you to do something first.

**Before the first release** the releases page is empty and there is no image yet: everything is still
in development. You can try the development state anyway by building the image yourself from a checkout
of the repository and taking `docker-compose.yml` and `.env.example` from that same checkout:

```bash
git clone https://github.com/TopicElite/te-admin-panel.git && cd te-admin-panel
docker build -t te-admin-panel:dev .
```

Then set `PANEL_IMAGE=te-admin-panel` and `PANEL_VERSION=dev` in `.env`. Such a build reports a
`-SNAPSHOT` version and shows no update notice. Use it to try the panel, not to run a community on it:
to update, you pull and build again, and no release notes tell you what changed.

### Get the files

You need two files from the folder `deploy/` of the release you install (on GitHub: the release's
tag, `v<version>`): `docker-compose.yml` and `.env.example`. **`.env.example` starts with a dot**:
Linux and macOS hide such files (`ls -a` shows them, in Finder ⌘ ⇧ . ), and some download dialogs
drop the dot. Copy it to a file named exactly `.env` next to `docker-compose.yml` — Compose reads only
that name:

```bash
mkdir -p /opt/te-panel && cd /opt/te-panel
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/docker-compose.yml
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/.env.example
cp .env.example .env
chmod 600 .env                   # only you read it: it holds the secret key and the database password
```

On Windows (PowerShell, in the folder with both files):

```powershell
Copy-Item .env.example .env
```

`ls -a` (Linux, macOS) or `Get-ChildItem -Force` (Windows) must now list `.env`. Do not keep the
values in `.env.example`: the panel never reads that file.

### Fill in `.env`

| Value | What to enter |
|---|---|
| `PANEL_SECRET_KEY` | the output of `openssl rand -base64 32` (without OpenSSL: any 32 random bytes in Base64). Back it up with the database ([backups](#backups)) |
| `PANEL_OWNERS` | your Discord user ID (Discord → Settings → Advanced → Developer Mode, then right-click your name → Copy User ID); several separated by commas |
| `PANEL_BASE_URL` | the address you will type into the browser, with `http://` or `https://`, with the port if it is not 80/443, without a trailing slash ([below](#address-and-port)) |
| `SPRING_DATASOURCE_PASSWORD` | **bundled MariaDB:** a password of your choice, the container creates the database with it. **Database you already run:** the password of the user you create for the panel ([existing database](#with-an-existing-database)) |
| `PANEL_VERSION` | the version you picked ([above](#which-version)); remove the `#` in front of the line |

Everything else in `.env.example` is optional and explained there.

### With an existing database

The Compose file starts its own MariaDB. To use a MariaDB, MySQL or PostgreSQL server you already run
instead — on the same host or another one — do these four steps before the first `docker compose up`:

1. **Create a database and a user** with the snippet for your type in [databases](database.md#2-existing-server-new-database-and-own-user).
   The panel connects from inside the container, so the user's host part must match the address of the
   Compose network, not `localhost` (MariaDB/MySQL: `'te_panel'@'172.16.0.0/255.240.0.0'` or `'%'`;
   PostgreSQL: a `pg_hba.conf` line for `172.16.0.0/12`). The database server must also listen on an
   address the container reaches: not only `127.0.0.1` (`bind-address` in MariaDB/MySQL,
   `listen_addresses` in PostgreSQL). [Database on the Docker host](database.md#database-on-the-docker-host)
   has the exact lines.
2. **Fill in three lines in `.env`** (remove the `#` in front of them):

   ```ini
   SPRING_DATASOURCE_URL=jdbc:mysql://host.docker.internal:3306/te_panel
   SPRING_DATASOURCE_USERNAME=te_panel
   SPRING_DATASOURCE_PASSWORD=<password of that user>
   ```

   Inside the container, `127.0.0.1` and `localhost` are the container itself: for a database on the
   Docker host the address is **`host.docker.internal`** (the supplied `docker-compose.yml` provides the
   name on Linux too). A database on another host keeps its own name or IP. Take `jdbc:mariadb://…` for
   MariaDB and `jdbc:postgresql://…:5432/…` for PostgreSQL ([JDBC URLs](database.md#connection-settings)).
   `PANEL_DB_NAME` is then not used.
3. **Remove the bundled MariaDB from `docker-compose.yml`:** the whole `mariadb:` service, the
   `depends_on:` block of the `panel` service and the line `mariadb-data:` under `volumes:` at the end.
   Afterwards the `panel` service ends and `volumes:` begins like this (the comments below stay):

   ```yaml
       logging:
         driver: json-file
         options:
           max-size: "20m"
           max-file: "5"

   volumes:
     panel-data:
   ```

4. **Check the file:** `docker compose config --quiet` prints nothing when it is valid, and
   `docker compose config --services` lists only `panel`.

Started with the bundled MariaDB first? Then its volume stays behind with the old data after the switch.
Once the panel runs on the new database, `docker volume ls` shows it as `<project>_mariadb-data` and
`docker volume rm <project>_mariadb-data` deletes it — only if you do not want to keep what is in it.

### Address and port

Two lines in `.env` decide where the panel can be reached; both are commented out and then use their
defaults:

| Line | Default | Meaning |
|---|---|---|
| `PANEL_BIND` | `127.0.0.1` | the host address the port is published on: `127.0.0.1` = only from this computer |
| `PANEL_PORT` | `8080` | the port on the host; change it if `8080` is taken |

`PANEL_BASE_URL` must match exactly what you open in the browser, because the Discord login sends you
back there. Three common cases:

| Case | `.env` | Open in the browser |
|---|---|---|
| **Server with reverse proxy** (the normal setup) | `PANEL_BASE_URL=https://panel.example.org`, `PANEL_BIND` and `PANEL_PORT` unchanged | `https://panel.example.org`; the proxy points to `127.0.0.1:8080` ([reverse proxy](#reverse-proxy)) |
| **Test on your own computer**, no proxy | `PANEL_BASE_URL=http://localhost:8080` (with your `PANEL_PORT`) | `http://localhost:8080` |
| **Test in your own network**, no proxy | `PANEL_BIND=0.0.0.0`, `PANEL_BASE_URL=http://192.168.1.20:8080` (the host's address), and set `PANEL_TRUSTED_PROXIES=` empty | `http://192.168.1.20:8080` |

Without TLS, logins and secrets cross the network unencrypted: use the last two only for a test and never
publish the port to the internet. Whenever `PANEL_BIND` is not `127.0.0.1`, empty `PANEL_TRUSTED_PROXIES`,
or clients can fake their address ([security](security.md#client-address)).

In the [Discord Developer Portal](https://discord.com/developers/applications), your application needs
`<PANEL_BASE_URL>/login/oauth2/code/discord` as a redirect under **OAuth2 → Redirects**, for example
`http://localhost:8080/login/oauth2/code/discord`. If you change `PANEL_BASE_URL` later, change the
redirect too.

### Start

```bash
docker compose up -d
docker compose logs -f panel     # wait for "Started", note the setup code
```

On the first start, open the panel, enter the setup code from the log (also in the volume as
`/data/setup-code`) and add your Discord application.

**What the first start looks like.** The panel creates its tables first; that usually takes one to one and a
half minutes, on slow machines (Docker Desktop, a database created at the same time) two to three (PostgreSQL is
faster than MySQL). The log only shows `Started` at the end, so wait for it before you give up. Meanwhile the log shows lines that look like errors but are
normal: `SQL Precondition failed. Expected '1' got '0'` (a change meant for another database type is
skipped) and on MariaDB/MySQL a few `WARN … Due to mariadb SQL limitations, … will lose primary key/autoincrement/not null settings`
(`mysql` on MySQL; a general hint of Liquibase; the panel's tables keep their keys). Only a line with `ERROR` and a stack
trace, or no `Started` at all, means something went wrong. The log's times are in **UTC** (`…Z`), whatever
time zone the host or the panel uses; the panel's pages show the
[system time zone](configuration.md#time-zone).

**What is where:**

| Path in the container | Volume / mount | Content |
|---|---|---|
| `/data` | `panel-data` | Everything the panel writes: setup code, uploads, ticket transcripts, backups, confirmed SSH host keys. Back it up |
| `/ssh` | `./ssh`, read-only | Private keys for servers on other hosts ([SSH](#game-servers-on-other-hosts-ssh)) |
| `/servers/<name>` | your FiveM folders | Game servers on the same host ([below](#game-servers-on-the-same-host)) |

The container starts as root only to give the panel user the IDs `PUID`/`PGID` and to own `/data`;
then it drops to that user for good (`PUID=0` is refused). The Compose file removes every other
capability and sets `no-new-privileges` ([security](security.md#docker)). The log goes to stdout (`docker compose logs`), rotated by Docker.

**Another database:** [with an existing database](#with-an-existing-database).

**Limits in the container.** The Grafana account linking runs a helper through `sudo` on the host and
does not work in the container; the rest of the Grafana module does ([integrations](integrations.md#account-linking-optional)).

## As a JAR with systemd

Requirements: Linux with systemd (on Windows see [as a Windows service](#as-a-windows-service)), a Java 25 runtime (newer Java versions should work), and
`ssh-keyscan` (package `openssh-client`) if the panel manages servers over SSH. `rsync` and `ssh` are
optional: with them deploy requests use rsync where the game server has it too, without them they copy file by
file. A headless runtime is
enough; the panel needs no JDK:

| System | Command |
|---|---|
| Debian 13, and Ubuntu where `apt-cache policy openjdk-25-jre-headless` shows a version | `apt install openjdk-25-jre-headless openssh-client rsync` |
| Others | a Java 25 runtime of your distribution, or [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?version=25) (JRE) |

`java -version` must then report 25 or newer.

### Get the files

From the [releases page](https://github.com/TopicElite/te-admin-panel/releases) you need the JAR with its
checksum, and from the folder `deploy/` of the same release (tag `v<version>`) the unit and the settings
template:

```bash
mkdir -p /root/te-panel && cd /root/te-panel
base=https://github.com/TopicElite/te-admin-panel
curl -fsSLO $base/releases/download/v<version>/te-admin-panel-<version>.jar
curl -fsSLO $base/releases/download/v<version>/te-admin-panel-<version>.jar.sha256
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/systemd/te-admin-panel.service
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/jar/panel.env.example
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/jar/start.sh
sha256sum -c te-admin-panel-<version>.jar.sha256      # must say "OK"
```

The unit starts the panel through `start.sh`, which also carries out [panel updates](#panel-update).

### Database

Create the database and its user first, with the snippet for your type in
[databases](database.md#2-existing-server-new-database-and-own-user). On the same host the panel
connects over `127.0.0.1`, so the MariaDB/MySQL user is `'te_panel'@'localhost'`
([JAR on the same host](database.md#3-running-the-jar-without-docker)). The names in `panel.env.example`
(`te_panel` for database and user) are the same as in the snippet.

### Install

Run as root, in the folder with the downloaded files:

```bash
# user without login, home = data folder
useradd --system --home-dir /var/lib/te-panel --shell /usr/sbin/nologin te-panel

# program
install -d -m 0755 /opt/te-panel
install -m 0644 te-admin-panel-<version>.jar start.sh /opt/te-panel/

# settings: systemd reads them as root and hands them to the panel, nobody else reads them
install -d -m 0700 /etc/te-panel
install -m 0600 panel.env.example /etc/te-panel/panel.env
openssl rand -base64 32          # → PANEL_SECRET_KEY in /etc/te-panel/panel.env
```

Fill in `/etc/te-panel/panel.env` now (`nano /etc/te-panel/panel.env`): database password, secret key,
owners, public address; URL and user already match the database snippet. Then the service:

```bash
install -m 0644 te-admin-panel.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now te-admin-panel
journalctl -u te-admin-panel -f  # wait for "Started", note the setup code
```

The data folder is `/var/lib/te-panel` (systemd creates it); the panel also writes its log file there
(`logs/te-admin-panel.log`) besides the journal. The first start takes a while and logs harmless
Liquibase hints, all times in UTC ([what the first start looks like](#start)).

### Address and port (JAR)

The panel listens on `SERVER_ADDRESS:SERVER_PORT` from `panel.env` (`127.0.0.1:8080`): reachable only from
the host itself, right for a [reverse proxy](#reverse-proxy) on the same host. For a **test without a proxy**
from another computer, change two lines in `panel.env` and restart:

```ini
SERVER_ADDRESS=0.0.0.0
PANEL_BASE_URL=http://192.168.1.20:8080      # the host's address and SERVER_PORT
```

Leave `PANEL_TRUSTED_PROXIES` out (`panel.env.example` has it commented out): as a JAR the panel then trusts
only loopback, which is right both with and without a proxy on the same host. The redirect in the Discord
Developer Portal and the warning about TLS are the same as in [address and port](#address-and-port).

### Without systemd

For a quick test, or inside `screen`/`tmux`: put the JAR, `start.sh` (from `deploy/jar/`) and a filled-in
`panel.env` into one folder and run `./start.sh` as a normal user. The data folder is then `./data`.
With several JARs in the folder `start.sh` starts the highest version (`1.10.0` before `1.9.0`, a release before its
`-SNAPSHOT`); a file `current` next to them that holds one JAR's file name picks that one instead.
Nothing restarts the panel when it stops or the host reboots, so use the systemd unit on a server.

### Hardening

The unit runs the panel as `te-panel` without any capability, with a read-only system
(`ProtectSystem=strict`), no access to `/home` (`ProtectHome=true`), its own `/tmp` and
`NoNewPrivileges`. [Security](security.md#running-the-panel) explains the settings. It may write
only to its data folder — and to the paths you add with `ReadWritePaths`:

```ini
# systemctl edit te-admin-panel
[Service]
ReadWritePaths=/srv/fivem/live /srv/fivem/test
```

FiveM folders below `/home` stay hidden by `ProtectHome=true`. Either move them (for example to
`/srv/fivem`), or open exactly them:

```ini
[Service]
ProtectHome=tmpfs
BindPaths=/home/fivem/server
```

`systemd-analyze security te-admin-panel` lists what is still open.

- **Never run the panel as root.** It writes files into your game servers; as root a bug would be
  enough to overwrite anything on the host.
- **Secret key:** `panel.env` holds `PANEL_SECRET_KEY` and the database password — mode `0600`, owner
  root; systemd passes the values to the panel. Back up the key separately from the database dump.
- **Grafana account linking** calls a fixed helper through `sudo`, which `NoNewPrivileges` blocks.
  Only if you need it: `systemctl edit te-admin-panel` → `NoNewPrivileges=false` and
  `RestrictSUIDSGID=false`, and allow exactly that one command in sudoers
  ([integrations](integrations.md#account-linking-optional)).

## As a Windows service

> **Tested on Windows 11**, not yet on Windows Server 2022/2025. The files below are new in 1.1.0; the
> steps were run as written on Windows 11 with WinSW 2.12.0 (service starts, runs as its virtual account,
> login, file access, deploy request with rollback). Not tested yet: stopping and restarting the service.
> Read [Windows](windows.md#panel-as-a-windows-service) for what the panel can and cannot do there —
> deploy requests, for example, copy file by file because Windows has no `rsync`.

Requirements: Windows Server 2019 or newer, or Windows 10/11, with

- a Java 25 runtime, for example the [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?version=25)
  JRE as MSI (choose "Set JAVA_HOME" or "Add to PATH" in the installer) — `java -version` must report 25;
- Windows PowerShell 5.1 (part of Windows) or PowerShell 7;
- [WinSW](https://github.com/winsw/winsw/releases) 2.x (`WinSW-x64.exe`, MIT license), the service wrapper.
  It is not part of the release; download it yourself;
- the OpenSSH client (Windows feature "OpenSSH Client", installed by default on current versions) if the
  panel manages servers over SSH: **Query host key** runs its `ssh-keyscan`. File access itself runs in Java
  (SFTP).

The panel lives in one folder, `C:\te-panel` below: the JAR, `start.ps1`, `panel.env`, the service file
and the data folder `data`. `start.ps1` is the Windows counterpart of `start.sh`: it reads `panel.env`,
sets `PANEL_DATA_DIR` (default `data` next to it) and refuses to run as administrator or SYSTEM. The
service starts exactly this script, so a test in the console and the service use the same settings.

### Get the files (Windows)

In **PowerShell as administrator**:

```powershell
$v = '<version>'
$dir = 'C:\te-panel'
New-Item -ItemType Directory -Force $dir, "$dir\data", "$dir\logs" | Out-Null
Set-Location $dir
$base = 'https://github.com/TopicElite/te-admin-panel'
$raw = "https://raw.githubusercontent.com/TopicElite/te-admin-panel/v$v/deploy"
Invoke-WebRequest -UseBasicParsing "$base/releases/download/v$v/te-admin-panel-$v.jar" -OutFile "te-admin-panel-$v.jar"
Invoke-WebRequest -UseBasicParsing "$base/releases/download/v$v/te-admin-panel-$v.jar.sha256" -OutFile "te-admin-panel-$v.jar.sha256"
Invoke-WebRequest -UseBasicParsing "$raw/jar/start.ps1" -OutFile start.ps1
Invoke-WebRequest -UseBasicParsing "$raw/jar/panel.env.example" -OutFile panel.env
Invoke-WebRequest -UseBasicParsing "$raw/windows/te-admin-panel.xml" -OutFile te-admin-panel.xml
# must print True
(Get-FileHash "te-admin-panel-$v.jar" -Algorithm SHA256).Hash -eq ((Get-Content "te-admin-panel-$v.jar.sha256") -split '\s+')[0]
```

Save `WinSW-x64.exe` from the WinSW releases as `C:\te-panel\te-admin-panel.exe`: WinSW reads the XML
file with the same name.

Create the database as in [Database](#database); a MariaDB, MySQL or PostgreSQL for Windows on the same
machine works the same way. Then fill in `panel.env` (`notepad C:\te-panel\panel.env`) as for the JAR
with systemd. A secret key for `PANEL_SECRET_KEY`:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Leave `PANEL_DATA_DIR` out (then `C:\te-panel\data`). `JAVA_HOME` may go into `panel.env` when Java is not
on the system `PATH`.

### Install the service

Still as administrator, in `C:\te-panel`:

```powershell
.\te-admin-panel.exe install
# own virtual account instead of LocalSystem: no password, no rights beyond the ones granted below
sc.exe config te-admin-panel obj= "NT SERVICE\te-admin-panel"

# only administrators, SYSTEM and the service may read the folder (panel.env holds the secrets) …
icacls C:\te-panel /inheritance:r /grant:r "*S-1-5-32-544:(OI)(CI)F" "*S-1-5-18:(OI)(CI)F" "NT SERVICE\te-admin-panel:(OI)(CI)RX"
# … and the service writes only to its data and log folders
icacls C:\te-panel\data /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
icacls C:\te-panel\logs /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"

Start-Service te-admin-panel
Get-Content C:\te-panel\logs\te-admin-panel.out.log -Wait   # wait for "Started", note the setup code
```

Without the `sc.exe config` line the service runs as LocalSystem and `start.ps1` refuses to start. The
service starts automatically (delayed, after a database on the same machine) and is restarted when it
fails. `logs\` holds the console output; the panel's own log file is `data\logs\te-admin-panel.log`. The
setup code is also in `data\setup-code`.

Address and port work as in [Address and port (JAR)](#address-and-port-jar). For a test without a proxy
with `SERVER_ADDRESS=0.0.0.0`, Windows Firewall also has to let the port in:
`New-NetFirewallRule -DisplayName "TE Admin Panel" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow`.

### Folders and SSH keys for the service

The virtual account `NT SERVICE\te-admin-panel` may only touch what you grant it — the counterpart of
`ReadWritePaths` in the systemd unit. For game servers on the same machine:

```powershell
icacls C:\FXServer\server-data /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
icacls C:\FXServer\txData /grant "NT SERVICE\te-admin-panel:(OI)(CI)M"
```

In the server settings, enter such folders with forward slashes: `C:/FXServer/server-data/resources`.

An SSH key for servers on other hosts goes to `C:\te-panel\data\keys\`. Nobody but the service should be
able to read it:

```powershell
icacls C:\te-panel\data\keys\id_ed25519 /inheritance:r /grant:r "NT SERVICE\te-admin-panel:R"
```

In the server settings the key path is then `C:/te-panel/data/keys/id_ed25519`. The key path must not
contain spaces (the server form refuses them), so keep the panel folder free of spaces.

### Run, update, remove

- **Without the service**, for a quick test: as a normal user (not as administrator) in `C:\te-panel`,
  `powershell -ExecutionPolicy Bypass -File .\start.ps1`. Ctrl+C stops it.
- **Restart** after changing `panel.env`: `Restart-Service te-admin-panel`.
- **Update:** with a click on the dashboard ([panel update](#panel-update)), or by hand: `Stop-Service te-admin-panel`,
  download and check the new JAR as above, `Start-Service te-admin-panel`. `start.ps1` starts the highest version of
  the `te-admin-panel-*.jar` files (a release before its `-SNAPSHOT`), so you can keep the old JAR for going back; to
  start a certain one, write its file name into a file `current` in the app folder (delete `current` to go back to the
  highest version).
- **Remove:** `Stop-Service te-admin-panel`, then `.\te-admin-panel.exe uninstall`.

- **Never run the panel as administrator.** It writes files into your game servers; with administrator
  rights a bug would be enough to overwrite anything on the machine.
- **Grafana account linking** needs `sudo` and does not work on Windows
  ([integrations](integrations.md#account-linking-optional)).

## Several panels on one host

Two installations on one computer, for example a test panel next to the live one, work side by side as long
as each has its own name, port and data:

- **Compose project name.** `docker-compose.yml` names the project `te-admin-panel`; a second copy in another
  folder with the same name would take over the containers and volumes of the first. Give the second one its
  own name in its `.env`: `COMPOSE_PROJECT_NAME=te-admin-panel-test` (or start it with
  `docker compose -p te-admin-panel-test …`, then every later command needs the same `-p`). The volumes are
  then called `te-admin-panel-test_panel-data` and so on, the network `te-admin-panel-test_default`.
- **Port and address.** Its own `PANEL_PORT` and the matching `PANEL_BASE_URL`
  ([address and port](#address-and-port)); behind a reverse proxy its own host name.
- **Session cookie.** Browsers keep cookies per host name, not per port: `localhost:8080` and `localhost:8090`
  share them. Every installation therefore names its session cookie itself, `TE_SESSION_` and eight random
  characters, chosen on the first start and kept in its database, so two panels in one browser do not sign
  each other out. Nothing to do; to set the name yourself, add
  `PANEL_SESSION_COOKIE=<name>` to `.env` (JAR: `panel.env`; Spring's `SERVER_SERVLET_SESSION_COOKIE_NAME` works too and wins). Two instances on the **same**
  database share their sessions and with them the name.

Older versions of the panel named the cookie `SESSION` everywhere. After an update the panel still accepts it
until it runs out (one day) and writes the new name at the next login, so nobody is signed out. If you see
"Signed out" over and over in one browser, an older panel under the same host name is still writing `SESSION`:
update it, or open one of the two under another host name (`127.0.0.1` instead of `localhost`).

## Reverse proxy

The panel speaks plain HTTP. In front of it belongs a reverse proxy that terminates TLS and sends
`X-Forwarded-Proto` and `X-Forwarded-For`; the panel trusts these headers
(`server.forward-headers-strategy=framework`), so it must **not** be reachable other than through the
proxy. Keep it on `127.0.0.1` (the default of both the Compose file and `panel.env.example`).

For the client address (rate limits, logs, the bridge IP check) the panel believes `X-Forwarded-For`
only from a trusted proxy. As a JAR behind a proxy on the same host there is nothing to do (loopback is
trusted). In Docker a proxy on the host reaches the container through the gateway of the Compose network;
`deploy/.env.example` therefore sets `PANEL_TRUSTED_PROXIES=gateway`, which the panel turns into the
address of that gateway at start-up (the start-up log shows it) — keep it only while `PANEL_BIND` is
`127.0.0.1` ([security](security.md#client-address)). If your proxy runs in a container itself, see
[below](#proxy-in-a-container).

`PANEL_BASE_URL` must be exactly the address users open (`https://panel.example.org`): the login
redirect and every link the panel sends to Discord are built from it.

**Caddy** (fetches a certificate itself):

```caddyfile
panel.example.org {
    reverse_proxy 127.0.0.1:8080
}
```

**nginx:**

```nginx
server {
    listen 443 ssl;
    http2 on;
    server_name panel.example.org;
    ssl_certificate     /etc/letsencrypt/live/panel.example.org/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/panel.example.org/privkey.pem;

    client_max_body_size 70m;    # uploads up to 64 MB (imports, item images)

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $http_host;   # keeps a non-standard port
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        # live updates (dashboard, live map, deploy progress) are server-sent events
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_buffering off;
        proxy_read_timeout 1h;
    }
}
```

In the Discord Developer Portal, add `<PANEL_BASE_URL>/login/oauth2/code/discord` as the redirect.

### Proxy in a container

When the reverse proxy runs as a container next to the panel, it reaches the panel inside the Compose
network instead of through a published port:

- remove `ports:` from the `panel` service: only the proxy publishes a port;
- give the network a fixed subnet and the proxy a fixed address, and list **only that address** in
  `PANEL_TRUSTED_PROXIES` — never the network and never its gateway. With Docker Desktop, rootless Docker or
  the userland proxy every client reaches the proxy through the gateway, and a trusted gateway would let
  clients choose their address ([security](security.md#client-address));
- the proxy forwards to `panel:8080`.

In `docker-compose.yml` (additions to the file from `deploy/`):

```yaml
services:
  panel:
    # ports: removed — reachable only through the proxy

  proxy:
    image: nginx:stable
    ports:
      - "443:443"
    volumes:
      - ./nginx.conf:/etc/nginx/conf.d/panel.conf:ro
      - /etc/letsencrypt:/etc/letsencrypt:ro
    networks:
      default:
        ipv4_address: 172.28.0.10
    depends_on: [panel]

networks:
  default:
    ipam:
      config:
        - subnet: 172.28.0.0/16
```

In `.env`: `PANEL_TRUSTED_PROXIES=172.28.0.10`. In the nginx block above, `proxy_pass` becomes
`http://panel:8080`. Choose a subnet no other network on the host uses. The start-up log shows
`Trusted proxies for X-Forwarded-For: …`; a warning there about a network that includes the gateway means the
list is too wide.

## Game servers

The panel reaches a game server in up to four ways: the **bridge resource** and the **game database**
for player data, **txAdmin** for start/stop and the console, and **file access** (local folder or SSH)
for config files, generated Lua files and deploy requests. All of it is set up per server under
**Settings → Servers** ([servers](servers.md)). Which of the following layouts you choose only changes
the file access.

On the game server, the bridge resource `te_bridge` takes only its secrets from `server.cfg`, always
with `set` (never `setr`, which sends a convar to every client): `te_bridge_url`, `te_bridge_key`,
`te_bridge_allowed_ips` and, if used, `te_bridge_cheaterstats_token`. Everything else — debug output,
framework, which fuel, key or inventory script it uses — is a setting in `te_bridge/config/config.lua`, which no
update overwrites ([te_bridge](bridge.md#settings)). The key comes from **Generate key** on the server page.
`te_staff`, the staff menu in the game, is optional and comes with the release as `te_staff-<version>.zip`; the panel
works without it ([te_staff](te-staff.md)). Save `server.cfg` and every other `.cfg` as UTF-8 **without BOM**:
PowerShell's `Set-Content` adds one, and FXServer then answers `No such command set` for the first line
([why](bridge.md#connect-it)).

**Panel in Docker:** the bridge's requests reach the container from the gateway of the Compose network,
not from the address of the bridge URL, and the panel refuses them until that sender is allowed. The
server page shows the refused address under **Requests of the bridge** and allows it with one click;
[te_bridge → Panel in Docker, behind NAT or a proxy](bridge.md#panel-in-docker-behind-nat-or-a-proxy) has
both directions.

Where te_bridge comes from (the release asset `te_bridge-<version>.zip`), which address goes into
`te_bridge_url` and the panel for your setup, and a checklist for both directions:
[te_bridge → Install](bridge.md#install).

### Game servers on the same host

**One server.** The panel reads and writes the server's folders directly.

- *JAR:* add the FiveM folder to `ReadWritePaths` (above) and give `te-panel` write access, either by
  running FXServer as the same user or through a shared group:

  ```bash
  usermod -aG fivem te-panel
  chmod -R g+rwX /srv/fivem/server && find /srv/fivem/server -type d -exec chmod g+s {} +
  ```

  In the panel: file access **Local folder**, `resources/` folder `/srv/fivem/server/resources`.
- *Docker:* mount the folder into the container and use the path inside it:

  ```yaml
  # docker-compose.yml, service panel
  volumes:
    - /srv/fivem/server:/servers/live
  ```

  Set `PUID`/`PGID` in `.env` to the owner of the FiveM files (`id fivem`). In the panel: file access
  **Local folder**, `resources/` folder `/servers/live/resources`.

  If the game server itself runs in Docker and keeps its files in a **named volume** (not a host
  folder), mount that volume instead. `docker volume ls` shows its name (Compose puts the project name
  in front, for example `fivem_txdata`); declare it as `external` at the end of `docker-compose.yml`,
  where the file has this example commented out:

  ```yaml
  services:
    panel:
      volumes:
        - fivem-test:/servers/test
  volumes:
    fivem-test:
      external: true
      name: fivem_txdata
  ```

  `PUID`/`PGID` are then the owner of the files inside the volume
  (`docker run --rm -v fivem_txdata:/v alpine stat -c '%u:%g' /v`).

The game database and txAdmin are addressed by host and port. From a container, `127.0.0.1` is the
container itself: use `host.docker.internal`, the host as seen from the container, and let MariaDB and
txAdmin listen on an address the container reaches (not only `127.0.0.1`). Docker Desktop knows the name
by itself; on Linux the line `extra_hosts: ["host.docker.internal:host-gateway"]` provides it, which the
supplied `docker-compose.yml` already has. Remove it only if you never reach the host from the panel.

**Two servers** (a test and a live server, the usual layout): set up both as above — two folders, two
mounts or two `ReadWritePaths` entries — and enter both in the panel, one with kind `TEST`, one with kind
`LIVE`. Mark the live server as **main server**: its game database and bridge serve the player pages.
With these two, deploy requests copy from the test to the live server, and generated files (items,
shops, garages) land on the test server first ([roles](servers.md#roles)). Rights are granted per kind,
so test and live can be given to different people.

### Game servers on other hosts (SSH)

For a server on another host the panel uses SSH; mixing is fine (test server local, live server over SSH,
or the other way round). Deploy requests between two SSH servers run through the panel host; the
servers need not reach each other.

1. On the panel host, create a key without passphrase:

   ```bash
   # JAR: below the data folder (the unit hides /home)
   install -d -m 0700 -o te-panel -g te-panel /var/lib/te-panel/keys
   sudo -u te-panel ssh-keygen -t ed25519 -N '' -C te-admin-panel -f /var/lib/te-panel/keys/id_ed25519
   # Docker: next to docker-compose.yml, readable for PUID
   mkdir -p ssh && ssh-keygen -t ed25519 -N '' -C te-admin-panel -f ssh/id_ed25519 && chown -R 1000:1000 ssh && chmod 700 ssh
   ```

   **An existing key** works as well, as long as it has no passphrase: copy the private key into
   `ssh/` (Docker) or the `keys` folder (JAR) under any name and enter that name as the key path.
   With Docker, the panel user (`PUID`) must be able to read the file inside the container:

   | Host | Rights |
   |---|---|
   | Linux | `chown -R <PUID>:<PGID> ssh && chmod 700 ssh && chmod 600 ssh/*` (`1000:1000` unless you changed `PUID`/`PGID`) |
   | Docker Desktop (Windows, macOS) | owner and mode of the host file do not carry over one to one; nothing to set as long as the check below passes. If it fails, set `PUID`/`PGID` in `.env` to your own IDs (`id -u`, `id -g`, macOS) and recreate the container |

   Check it from inside the container with the panel user; it prints the public key, or why ssh cannot
   use the file (`Permission denied`, `UNPROTECTED PRIVATE KEY FILE`):

   ```bash
   docker compose exec --user 1000:1000 panel ssh-keygen -y -f /ssh/id_ed25519
   ```

   On Windows, run it in **PowerShell**. Git Bash rewrites `/ssh/id_ed25519` into a Windows path
   (`C:/Program Files/Git/ssh/…: No such file`); there, put `MSYS_NO_PATHCONV=1 ` in front of the command.

2. On the game server, add `id_ed25519.pub` to `~/.ssh/authorized_keys` of the user that owns the FiveM
   files. The game server needs nothing but its SSH server with SFTP (on by default in OpenSSH); with
   `rsync` installed there, deploy requests are faster. A game server on Windows uses the OpenSSH server of
   Windows; for an administrator account the key goes into `C:\ProgramData\ssh\administrators_authorized_keys`
   instead, tested on Windows 11 ([FXServer on Windows](windows.md#set-up-the-openssh-server)).
3. In the panel: file access **SSH**, host, port, user and the key path (JAR:
   `/var/lib/te-panel/keys/id_ed25519`, Docker: `/ssh/id_ed25519`).
4. **Query host key**, compare a fingerprint **on the game server**, then **confirm**. Without a
   confirmed host key the panel does not connect. On the game server, this lists the fingerprints of all
   its host keys wherever they lie (with the port sshd listens on there, usually 22, even when the panel
   reaches it through a forwarded port):

   ```bash
   ssh-keyscan -p 22 127.0.0.1 | ssh-keygen -lf -
   ```

   The server page shows the same command with the port you entered (and with 22 if that differs); [SSH](servers.md#ssh) has a way
   through the key files.

Restrict the key on the game server if you can, for example with `from="<panel host IP>"` in front of it
in `authorized_keys`.

For the game database and txAdmin of a remote server, prefer a private network or VPN between the hosts
over opening their ports to the internet.

## Restart, stop, apply changes { #restart }

Changes to `.env`, `panel.env` or `PANEL_OWNERS` take effect only after the panel starts again. Settings
made in the panel itself need no restart.

| What | Docker (in the folder with `docker-compose.yml`) | JAR with systemd |
|---|---|---|
| Restart, settings unchanged | `docker compose restart panel` | `systemctl restart te-admin-panel` |
| **Apply a changed `.env` / `panel.env`** | `docker compose up -d` — `restart` keeps the old values, because Compose reads `.env` only when it creates the container | `systemctl restart te-admin-panel` |
| Apply a changed `docker-compose.yml` / unit | `docker compose up -d` | `systemctl daemon-reload && systemctl restart te-admin-panel` (`systemctl edit` reloads by itself) |
| Stop | `docker compose stop` (or `docker compose down`; both keep the volumes — never add `-v`, that deletes the data) | `systemctl stop te-admin-panel` |
| Start again | `docker compose up -d` | `systemctl start te-admin-panel` |
| Status and log | `docker compose ps`, `docker compose logs -f panel` | `systemctl status te-admin-panel`, `journalctl -u te-admin-panel -f` |

Without systemd (`start.sh`): `Ctrl+C` stops the panel, `./start.sh` starts it with the current `panel.env`.

A restart logs nobody out: the sessions are stored in the panel database.

## Updating

The panel tells owners and admins on the dashboard when a newer release is out; it asks the GitHub
releases API for that twice a day and sends nothing else ([update check](configuration.md#update-check),
can be switched off).

Read the release notes first: they say when an update needs more than replacing the program.

- *Docker:* set `PANEL_VERSION` in `.env` to the new version (nothing to change with `latest`), then
  `docker compose pull && docker compose up -d`. *Since 1.2.0* the update card on the dashboard shows these commands
  ready to copy, for a shell and for PowerShell, including the database backup: with the `mariadb` service of the
  compose file it runs `mariadb-dump` in that container, with another database the dump tool of its kind
  (`mariadb-dump`, `mysqldump`, `pg_dump`), which asks for the password. The panel never updates its own container.
- *JAR:* *since 1.2.0* with a click on the dashboard, see [below](#panel-update). By hand: download the new JAR and
  its `.sha256` from the release, check it with `sha256sum -c te-admin-panel-<version>.jar.sha256`, put it into
  `/opt/te-panel/` (`start.sh` takes the highest version), then `systemctl restart te-admin-panel`.

The panel updates its database schema on start. **Back up the panel database before every update**;
there is no automatic way back to an older version once the schema has changed.

### Panel update with a click { #panel-update }

*Since 1.2.0, JAR installations only.* When the panel runs through `start.sh` (Linux, the systemd unit above) or
`start.ps1` (Windows, WinSW), the update card offers the owner **Install now**. The panel then loads the JAR from the
official release only and checks its SHA-256 and build attestation, backs up its database to
`<data>/update/backup/panel-<old version>-<time>.sql.gz` (rows only, any of the three databases, no dump tool
needed; the last three stay), puts the JAR into the app folder and restarts itself through the start script (exit
code 75). It waits while a deploy, a resource update, an import or a mass unban runs. **Settings → Operations →
Panel updates with a click**: off (default, switch it on first), by the owner's click, or also patch releases (`x.y.Z`) on their own in a
chosen hour; minor and major releases always need the click.

The app folder is `PANEL_APP_DIR`: `/var/lib/te-panel/app` in the systemd unit, `%BASE%pp` in the WinSW file
(grant the service account modify rights there, see the comment in the file); the JAR from the release stays where it
is. Using an older unit? Take over `ExecStart`, `PANEL_APP_DIR` and the start limit from
[`te-admin-panel.service`](../deploy/systemd/te-admin-panel.service) and install `start.sh`, otherwise the card keeps
showing the steps by hand.

If the new JAR does not start:

- **Before it changed the database** (no new Liquibase changeset, for example a wrong setting), the start script goes
  back to the previous JAR by itself, and the dashboard says so.
- **After a changeset**, it tries once more and then stops: the old JAR does not know the new schema. Go back to
  the old JAR with `--rollback`, let it create its schema in an empty database, then load the backup:

```bash
systemctl stop te-admin-panel
sudo -u te-panel env PANEL_DATA_DIR=/var/lib/te-panel PANEL_APP_DIR=/var/lib/te-panel/app \
  /bin/sh /opt/te-panel/start.sh --env-from-service --rollback
# drop and create the database (snippets in docs/database.md), then:
systemctl start te-admin-panel      # the old JAR creates its schema; wait for "Started"
systemctl stop te-admin-panel
gunzip -c /var/lib/te-panel/update/backup/panel-<old>-<time>.sql.gz | mariadb -u te_panel -p te_panel
systemctl start te-admin-panel
```

On Windows the same with `start.ps1 --rollback` in the panel folder. For PostgreSQL use `psql -U te_panel te_panel`
instead of `mariadb`. The backup holds rows only and empties every
table before it fills it, so it also works on top of the schema the old JAR just created.

### te resources { #updating-resources }

*Since 1.2.0.* The te resources on a test server update from the panel, a live server takes over a tested update
at its next restart: **Updates** in the menu compares what
runs with the official releases, downloads a release only from the official repositories, checks its SHA-256
and its build attestation (Sigstore), shows the plan, keeps the operator's files (`config.lua`, `*.local.lua`,
what the resource lists in [`te_update_keep`](bridge-api.md#update-keep)), backs up the folder and can take the
update back ([Handbook](handbook/txadmin.md#updates)). It needs file access to the `resources` folder of the
server with write permission, and outbound HTTPS to `github.com`, `api.github.com`,
`release-assets.githubusercontent.com` and `tuf-repo-cdn.sigstore.dev`. Without a GitHub token the attestation
API allows 60 requests an hour; a token (no scopes needed) goes into **Settings → Operations**.

## Backups

| What | Why |
|---|---|
| Panel database | Everything the panel knows |
| Data folder (`/data` or `/var/lib/te-panel`) | Uploads, transcripts, backups of deploys and characters, confirmed host keys |
| `PANEL_SECRET_KEY` | Without it, stored secrets (bot token, passwords, API keys) cannot be decrypted. Keep it apart from the database backup |

## Verifying a release

Each release on GitHub carries the JAR, its SHA-256 checksum and a software bill of materials
(CycloneDX), and the FiveM resources as `te_bridge-<version>.zip`, `te_staff-<version>.zip`,
`te_jobs-<version>.zip` and `te_world-<version>.zip`, each with its checksum and build provenance like the JAR.
Images are signed with cosign (keyless, GitHub Actions identity; verify with cosign 3 or newer, older versions
report "no signatures found") and carry the build provenance of Docker Buildx in the image itself. From 1.1.0 on,
the image also has a GitHub build attestation stored in the registry, so `gh attestation` applies to the JAR, the
ZIPs and the image:

```bash
cosign verify ghcr.io/topicelite/te-admin-panel:<version> \
  --certificate-identity-regexp '^https://github.com/TopicElite/te-admin-panel/' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
gh attestation verify te-admin-panel-<version>.jar --repo TopicElite/te-admin-panel
gh attestation verify oci://ghcr.io/topicelite/te-admin-panel:<version> -R TopicElite/te-admin-panel
```

The release also carries `versions.json`, the version of each resource of the release; te_bridge reads it to report
updates in the server console.
