# Development with Docker

This guide sets up a local development environment for the TE Admin Panel with Docker Compose:
the panel itself, a panel database and, optionally, a FiveM test server with txAdmin and its own
game database.

All files live in `docker/dev/`:

| File | Purpose |
|---|---|
| `compose.yml` | Services and profiles |
| `.env.example` | Every setting the panel needs today, with placeholders — copy to `.env` |
| `ssh/` (you create it) | Mounted read-only at `/ssh` in the panel container (SSH keys, `known_hosts`) |

The image itself is built from the `Dockerfile` in the repository root.

## Prerequisites

- Docker Engine 24+ or Docker Desktop with **Compose v2.24+** (`docker compose version`).
- About 4 GB of memory for Docker. The Gradle build inside the image needs most of it.
- A Discord application of your own for the login (OAuth2 client ID and secret). A bot and a
  Discord server (guild) are optional: the panel starts without them ([Discord](discord.md)).
- For the FiveM test server: a Cfx.re server license key from
  <https://portal.cfx.re/servers/registration-keys>, and a FiveM client to join.

The commands below work in Bash and in PowerShell unless noted. On Windows, read
[Windows](#windows) first.

## Quick start

```bash
cp docker/dev/.env.example docker/dev/.env
# edit docker/dev/.env: PANEL_SECRET_KEY, PANEL_OWNERS and the two database passwords
docker compose -f docker/dev/compose.yml up --build
```

Set **both** passwords (`SPRING_DATASOURCE_PASSWORD`, `FIVEM_DB_PASSWORD`) before the first start:
the database containers take them over only when they create their volume, and the panel stores the
one of the game database in its settings.

`PANEL_SECRET_KEY` is required: the panel refuses to start without a valid key and prints the
command to create one. Generate it once and keep it ([configuration](configuration.md#secret-key)):

```bash
openssl rand -base64 32
```

Without OpenSSL, in PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

The first build downloads Gradle and all dependencies (about five minutes); later builds reuse a
BuildKit cache. The first start creates the schema and takes about a minute, later starts about
half. Once the log shows `Started AdminPanelApplication`, open <http://localhost:8080>.

**First start.** Put your Discord ID into `PANEL_OWNERS`. Without a Discord login in the settings
the panel opens the setup at `/setup` and asks for a one-time code. Take it from the data volume
or from the log:

```bash
docker compose -f docker/dev/compose.yml exec panel sh -c "cat /data/setup-code"
docker compose -f docker/dev/compose.yml logs --tail 50 panel
```

The setup shows the redirect URL to add in the Discord Developer Portal (OAuth2 → Redirects),
locally `http://localhost:8080/login/oauth2/code/discord`, and asks for client ID and secret
([first start](owner-and-permissions.md#first-start-setup-with-a-one-time-code)). To skip it, set
`PANEL_SETTING_LOGIN_DISCORD_CLIENT_ID` and `PANEL_SETTING_LOGIN_DISCORD_CLIENT_SECRET` in `.env`.

A new code for a recovery (also if you saved wrong credentials and the setup session is gone):

```bash
docker compose -f docker/dev/compose.yml exec panel sh -c "touch /data/recover"
docker compose -f docker/dev/compose.yml restart panel
```

Useful commands:

```bash
docker compose -f docker/dev/compose.yml ps                 # state and health
docker compose -f docker/dev/compose.yml logs -f panel      # panel log (stdout)
docker compose -f docker/dev/compose.yml up -d --build panel # rebuild after code changes
docker compose -f docker/dev/compose.yml --profile "*" down     # stop everything, keep data
docker compose -f docker/dev/compose.yml --profile "*" down -v  # stop everything, delete all volumes
```

Without `--profile "*"`, `down` removes only the panel and MariaDB: services of a profile keep
running and the network stays.

The panel, the FXServer and all databases run with `restart: unless-stopped`: after Docker restarts
(for example Docker Desktop after a reboot) they come back on their own, unless you stopped them.

**Several checkouts (Git worktrees).** The project name is fixed in `compose.yml`, so every checkout
on the machine controls the same containers, volumes and image tag. Give a second checkout its own
`COMPOSE_PROJECT_NAME`, `PANEL_IMAGE` and ports in its `.env`. Builds running at the same time wait
for each other, because they share the Gradle cache. Do not attach a container of one checkout to the
network of another: names are resolved per network, and a second `panel` there makes `panel` point to
two containers, so the bridge sends part of its reports to the wrong panel.

## Windows

Tested with Docker Desktop (WSL 2 backend) on Windows 11.

- **Line endings.** `.gitattributes` keeps `gradlew`, the `Dockerfile` and everything in `docker/`
  on LF, whatever `core.autocrlf` says. The rest of the sources may be CRLF; that does not change
  the Liquibase checksums. `.env` may have CRLF line endings.
- **Git Bash rewrites container paths.** `exec panel cat /data/setup-code` fails there with
  `C:/Program Files/Git/data/setup-code`. Use `sh -c "…"` as in this guide, PowerShell, or
  `export MSYS_NO_PATHCONV=1`.
- **PowerShell has no `grep`.** Use `Select-String`, e.g.
  `docker compose -f docker/dev/compose.yml logs fivem | Select-String pin -Context 0,2`.
- **Ports.** If `up` fails with "port is already allocated" or "access permissions", another program
  or a range reserved by Windows (`netsh interface ipv4 show excludedportrange protocol=tcp`) holds
  the port. Choose another one in `.env`; for `PANEL_PORT`, adjust `PANEL_BASE_URL` and the
  redirect URL as well.
- **SSH keys.** Files in `docker/dev/ssh` appear in the container as `root` with mode `0777`. SSH
  still accepts the keys, because it checks the mode only for files of its own user.
- **`localhost`** resolves to IPv6 first while the ports listen on `127.0.0.1`. Browsers do not care;
  scripts may wait a moment per connection and are faster with `127.0.0.1`.

## The image

The `Dockerfile` has two stages:

1. **Build:** Eclipse Temurin JDK 25 (`ARG JAVA_VERSION`, same Java version as the Gradle toolchain),
   Gradle wrapper, `bootJar` without tests. Tests run in CI.
2. **Runtime:** Eclipse Temurin JRE 25 (the plain `25-jre` tag, currently on Ubuntu 26.04) with
   `openssh-client` and `rsync`; the panel calls `ssh`, `rsync` and `cp` for file transfers. Rebuild
   with `docker build --pull` to pick up the latest base image; Dependabot proposes new tags.

| Topic | Behaviour |
|---|---|
| User | Runs as the unprivileged user `panel`. The entrypoint starts as root only to apply `PUID`/`PGID` and to prepare `/data`, then drops privileges for good (with `no_new_privs`). `PUID`/`PGID` 0 is refused. Build args `PUID`/`PGID` set the defaults (1000). See [security](security.md#running-the-panel). |
| `/data` | Everything the panel writes: `char-backups/`, `transcripts/`, `deploy-backups/`, `items/` (item images of the source "Panel", served at `/item-images/<file>`), `ssh/` (confirmed host keys, one file per server). |
| `/ssh` | Read-only. Put private keys here and enter their path in the server (**Settings → Servers**), e.g. `/ssh/id_ed25519`. Keys must be readable by `PUID`. Host keys are confirmed in the panel ([servers](servers.md#ssh)); a `known_hosts` file in this folder is not used. |
| Logs | stdout only (`docker compose logs`). |
| Health check | `GET /login` must answer with 200. It will move to an Actuator health endpoint later. |
| JVM options | `JAVA_OPTS` (default `-XX:MaxRAMPercentage=75 …`). Arguments after the image name are passed to Spring Boot, e.g. `--server.port=9090`. |

Build the image on its own:

```bash
docker build -t te-admin-panel .
```

## Profiles

| Profile | Starts | Host ports (defaults) |
|---|---|---|
| *(none)* | `panel`, `mariadb` | 8080 (panel), 3306 (MariaDB) |
| `postgres` | + `postgres` | 5432 |
| `mysql` | + `mysql` | 3307 |
| `fivem` | + `fivem`, `fivem-db` | 30120 tcp/udp (game), 40120 (txAdmin), 3308 (game DB) |
| `qbcore` | + `qbcore`, `qbcore-db`, `qbcore-setup` (runs once per `up`) | 30121 tcp/udp (game), 3309 (game DB) |
| `qbox` | + `qbox`, `qbox-db`, `qbox-setup` (runs once per `up`) | 30122 tcp/udp (game), 3310 (game DB) |
| `sso` | + `keycloak` | 8180 (Keycloak) |

Enable profiles per command with `--profile <name>` or permanently in `.env`
(`COMPOSE_PROFILES=fivem,postgres`). Database and txAdmin ports are bound to `127.0.0.1` only;
the game ports (30120–30122) are open on all interfaces so that a FiveM client can join. All host ports
can be changed in `.env`.

## Switching the panel database

All three database services create the same database (`PANEL_DB_NAME`) and user
(`SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`). To switch, start the profile and
change the JDBC URL in `.env`:

| Database | Profile | `SPRING_DATASOURCE_URL` |
|---|---|---|
| MariaDB 11.4 (default) | — | `jdbc:mariadb://mariadb:3306/admin_panel` |
| MySQL 8.4 | `mysql` | `jdbc:mysql://mysql:3306/admin_panel` |
| PostgreSQL 17 | `postgres` | `jdbc:postgresql://postgres:5432/admin_panel` |

Driver and SQL dialect follow from the URL; no driver class needs to be set. The schema is created
by Liquibase on the first start (see [database.md](database.md)).

```bash
docker compose -f docker/dev/compose.yml --profile mysql up -d
```

The `mariadb` service always runs because the panel waits for it on start; with another database
selected it simply stays unused. Each database keeps its data in its own volume.

## FiveM test server

> **x86_64 only.** FXServer does not run on Apple Silicon, not even emulated — see
> [Known limits](#known-limits).

The `fivem` profile runs [spritsail/fivem](https://hub.docker.com/r/spritsail/fivem) (FXServer
with the bundled txAdmin) and a MariaDB for the game database. txAdmin is enabled by disabling the
image's default `server.cfg` (`NO_DEFAULT_CONFIG=1`). The license key and the game database are
**pre-filled** in txAdmin's setup through `TXHOST_DEFAULT_*` variables (txAdmin 8+); the recipe
writes them into the deployed `server.cfg`.

Setting up a framework is done once by hand in txAdmin:

1. In `docker/dev/.env`, set `CFX_LICENSE_KEY`. If you change `FIVEM_DB_PASSWORD` later, change it for
   the server under **Settings → Servers** too.
2. Start the server and its database:

   ```bash
   docker compose -f docker/dev/compose.yml --profile fivem up -d fivem
   ```

3. Read the one-time PIN from the end of the log. Every restart of the container creates a new one:

   ```bash
   docker compose -f docker/dev/compose.yml logs --tail 30 fivem
   ```

4. Open <http://localhost:40120>, enter the PIN and create the master account (link your Cfx.re
   account or set a backup password).
5. Setup wizard:
   - **Server name:** anything, e.g. `te-dev`.
   - **Deployment type:** *Popular Recipes* → **ESX Legacy**.
   - **Data location:** keep the suggested folder below `/txData`. It lives in the
     `fivem-txdata` volume and survives restarts.
6. Recipe deployer:
   - **Step 1 (review recipe):** continue.
   - **Step 2 (input parameters):** the license key and the database host `fivem-db`, port
     `3306`, user, password and database name `fivem` are pre-filled. Keep the database name: the
     database user only has permissions on that one database.
   - **Step 3 (run recipe):** wait until all tasks are done (downloads take a few minutes).
   - **Step 4 (configure server.cfg):** review, then **Save & Run Server**.
7. Join the server: in the FiveM client press F8 and run `connect localhost:30120`.
8. For the panel's txAdmin page, create a separate txAdmin account (Admin Manager) with the
   [permissions the panel needs](servers.md#txadmin-account) and add the server in the panel under **Settings → Servers**:
   txAdmin URL `http://fivem:40120`, FXServer URL `http://fivem:30120`, game database host
   `fivem-db`, port 3306, with `FIVEM_DB_NAME`, `FIVEM_DB_USERNAME` and `FIVEM_DB_PASSWORD` from
   `.env` ([servers](servers.md)).

The panel reaches the game database as `fivem-db` and txAdmin as `http://fivem:40120`.

9. Install the resources of this repository: copy `te_bridge` (and, for the in-game staff menu,
   `te_staff`, which needs `ox_lib`) into the server's `resources/` folder, for example
   `docker cp te_bridge te-admin-panel-dev-fivem-1:/txData/<server folder>/resources/`, and add to
   `server.cfg`:

   ```
   set te_bridge_url "http://panel:8080"
   set te_bridge_key "<the bridge key you enter in the panel>"
   set te_bridge_allowed_ips "*"
   ensure te_bridge
   add_ace resource.te_staff command.add_ace allow
   add_ace resource.te_staff command.remove_ace allow
   add_ace resource.te_staff command.add_principal allow
   add_ace resource.te_staff command.remove_principal allow
   ensure te_staff
   ```

   In the panel, set the bridge URL `http://fivem:30120/te_bridge` and the same key, then press
   **Test connection**: the bridge answers with its version and the framework it found
   ([bridge](bridge.md)). `*` is fine inside the Docker network; on a real server list the panel's IP.
   The four `add_ace` lines let `te_staff` hand out the groups and ACEs from the panel; without them
   the console shows `Access denied for command add_principal` and nobody gets their permissions.

**Other frameworks.** QBCore and Qbox have profiles of their own that need no txAdmin, see
[QBCore and Qbox test servers](#qbcore-and-qbox-test-servers).

**Starting over.** `docker compose -f docker/dev/compose.yml --profile fivem down -v` deletes the
txAdmin data and the game database, but also the panel data and its MariaDB. To keep the panel
database, remove only the FiveM containers and volumes:

```bash
docker compose -f docker/dev/compose.yml --profile fivem rm -s -f fivem fivem-db
docker volume rm te-admin-panel-dev_fivem-txdata te-admin-panel-dev_fivem-config te-admin-panel-dev_fivem-db-data
```

**Pinning a build.** The image tag is the FXServer build number. Set `FIVEM_IMAGE_TAG` in `.env`
to pin one, e.g. when `latest` breaks a resource.

## QBCore and Qbox test servers

> **x86_64 only**, like the `fivem` profile.

The profiles `qbcore` and `qbox` set up a complete test server without any step by hand: the framework,
its game database, `te_bridge` and `te_staff`. They run the same FXServer image without txAdmin.

| | `qbcore` | `qbox` |
|---|---|---|
| Recipe | `qbcore.yaml` of [qbcore-fivem/txAdminRecipe](https://github.com/qbcore-fivem/txAdminRecipe) | `qbox-lean.yaml` of [Qbox-project/txAdminRecipe](https://github.com/Qbox-project/txAdminRecipe) |
| Inventory | qb-inventory | ox_inventory |
| Added for the panel | `ox_lib` (needed by `te_staff`) | — |
| Game database | `qbcore` on `qbcore-db` | `qbox` on `qbox-db` |
| Game port | 30121 | 30122 |

How it works: the one-shot service `<profile>-setup` (image `python:3.15-slim`) runs
`docker/dev/frameworks/recipe.py`. It reads the official recipe at a fixed commit and carries out its tasks
the way txAdmin would. Every version the recipe leaves open (`ref: main`, `releases/latest`) is fixed in
`docker/dev/frameworks/<profile>.pins`: a commit for each repository, a tag for each release. A download
the pins file does not fix stops the setup, so nothing comes from a moving branch. The recipe's SQL files
go to the game database, which imports them on its first start. Then the setup copies `te_bridge` and
`te_staff` from your checkout, without what a release leaves out (`te_bridge/config/config.lua`, the files in
`te_bridge/custom/`), and writes `te.cfg` with the bridge settings.

1. In `docker/dev/.env`, set `CFX_LICENSE_KEY`, `FIVEM_DB_PASSWORD` and a bridge key (`QBCORE_BRIDGE_KEY`
   or `QBOX_BRIDGE_KEY`, e.g. `openssl rand -base64 32`).
2. Start the server. The first start downloads the recipe (about two minutes) before the database and
   FXServer start:

   ```bash
   docker compose -f docker/dev/compose.yml --profile qbcore up -d qbcore
   docker compose -f docker/dev/compose.yml logs -f qbcore
   ```

3. Add the server in the panel under **Settings → Servers**:

   | Field | `qbcore` | `qbox` |
   |---|---|---|
   | Game DB host / port | `qbcore-db` / 3306 | `qbox-db` / 3306 |
   | Game DB database | `qbcore` | `qbox` |
   | Game DB user / password | `FIVEM_DB_USERNAME` / `FIVEM_DB_PASSWORD` | same |
   | Bridge address | `http://qbcore:30120/te_bridge` | `http://qbox:30120/te_bridge` |
   | Bridge key | `QBCORE_BRIDGE_KEY` | `QBOX_BRIDGE_KEY` |
   | FXServer address | `http://qbcore:30120` | `http://qbox:30120` |

   **Test connection** shows the framework the bridge found. Reports come only from the bridge of the main
   server; to look at the other test server's characters, vehicles and stashes, pick it under **Game data from**
   on those pages ([servers](servers.md#game-data-of-another-server)).
4. Join: in the FiveM client press F8 and run `connect localhost:30121` (Qbox: `30122`). The recipes
   enforce their own game build, so the client may download it first.

The setup runs again on every `up` and then only copies `te_bridge` and `te_staff` anew. After changing
them, run it and restart the server:

```bash
docker compose -f docker/dev/compose.yml --profile qbcore up -d --force-recreate qbcore-setup qbcore
```

There is no txAdmin and no console input: restart the container to restart the server. The setup writes
`server.cfg` and `te.cfg` into the volume `<project>_qbcore-config` (Qbox: `qbox-config`); edit them there,
`te.cfg` is overwritten on every run.

**Updating the versions.** `recipe.py pin` prints a pins file for the newest commit of the recipe and the
newest version of everything it downloads (needs Python 3 and Git on the host). Review the changes, then
replace the file:

```bash
python docker/dev/frameworks/recipe.py pin docker/dev/frameworks/qbcore.pins > /tmp/qbcore.pins
```

Changed pins deploy the recipe from scratch into the existing volume on the next `up`. The game database
imports SQL only when it is created: remove its volume (`docker volume rm <project>_qbcore-db-data`) for
the new tables.

## Single sign-on with Keycloak

The profile `sso` starts a Keycloak with the realm `te-panel` from `docker/dev/keycloak/` to try
[further login providers](login-providers.md). It contains development values only: client `te-panel`
with secret `te-panel-dev-secret`, user `alice` (password `alice`, groups `panel-team` and
`panel-support`) and user `bob` (password `bob`, no group). Redirect URIs are allowed for panel ports
8080 and 8090.

```bash
docker compose -f docker/dev/compose.yml --profile sso up -d keycloak panel
```

Then, logged in as owner, *Settings → Login → Add provider*:

| Field | Value |
|---|---|
| Name | `Keycloak` (gives the ID `keycloak`) |
| Kind | OpenID Connect |
| Client ID / secret | `te-panel` / `te-panel-dev-secret` |
| Issuer URL | `http://localhost:8180/realms/te-panel` |
| Discovery address | `http://keycloak:8080/realms/te-panel/.well-known/openid-configuration` |
| Groups field | `groups` |

The browser reaches Keycloak on `localhost:8180`, the panel container as `keycloak:8080`; Keycloak keeps
the issuer on the browser address (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC`), so only the discovery address
differs. The Keycloak admin console is `http://localhost:8180/admin` (user `admin`, password
`KEYCLOAK_ADMIN_PASSWORD`).

## Texts and languages

The interface speaks English and German. Every text a person reads in the browser is a message, never a
literal in a template, a script or a controller:

| File | Holds |
|---|---|
| `src/main/resources/messages.properties` | English, and the fallback for every key |
| `src/main/resources/messages_de.properties` | German, exactly the same keys |
| `src/main/resources/messages_en.properties` | stays empty; it only stops an English request from falling back to another file |
| `src/main/resources/i18n/<area>.properties` + `<area>_de.properties` | texts of one area of pages (`user.*`, `faction.*` …); a script module keeps its own in `script-modules/<module>/src/main/resources/i18n/` |

All three are UTF-8. To add a text:

1. Pick a key: lower case, dots for levels, hyphens inside a level, prefixed with the page or area
   (`settings.secret.clear-confirm`, `common.save`). Add it to `messages.properties` **and**
   `messages_de.properties`, in the same section of both files.
2. **Templates:** `th:text="#{settings.title}"`, with arguments `#{login.with-provider(${p.name})}`, in
   attributes `th:aria-label="#{common.close-dialog}"`, as page title `head-admin(#{settings.title})`.
   A value whose name is a message carries its key: `#{${status.labelKey}}`.
3. **Kotlin:** a service that reports a problem returns a `UiMessage("key", args…)` instead of a sentence;
   the controller turns it into text with `PanelMessages.get(…)` in the language of the request. Enums shown
   on a page implement `Translatable` and expose a `labelKey`. Log lines stay English and are not messages.
4. **JavaScript:** keys start with `js.` and are read with `TEI18n.t('js.common.cancel')`;
   `TEI18n.t('js.palette.count', 3)` replaces `{0}`. Only `js.*` keys reach the browser.
5. Settings, modules and menu items have no labels in the code: their names are the messages
   `setting.<key>` (with an optional `setting.<key>.help`), `module.<key>` and `nav.<path with dots>`.
   A help text never names a file of the repository (`docs/….md`); give the setting `docs = "page#section"`
   instead, which links that page of the documentation website in the reader's language.
6. **Plurals** use a choice format, never "server(s)": `{0,choice,1#1 server|1<{0} servers}` (the argument
   must be a number). Scripts have no choice format; phrase the text so it needs none ("Licenses found: {0}").
7. **Dates** use one pattern per language: `format.date`, `format.date-time`, `format.date-time-seconds`,
   `format.day`, `format.day-time` (`#times.format(x, #messages.msg('format.date'))`), never a fixed pattern.
   Scripts print JSON wall-clock values with `TEI18n.date(value)` / `TEI18n.date(value, true)` in the same patterns.
8. **Stored texts** that someone reads later (audit values, transfer logs, import notes) are stored as tokens
   `⟦key|arg⟧` from `StoredText.of("key", args…)`, never as a finished sentence; pages show them with
   `@panelMessages.stored(text)`, scripts with `TEI18n.stored(text)` (only `js.*` keys there). Each reader sees
   them in their own language.

Texts with arguments go through `java.text.MessageFormat`, where a single apostrophe swallows the rest of
the text; English texts use the typographic apostrophe (’). Pass IDs as strings, or they come out with
thousands separators. `MessageBundleTest` fails when the two files differ in keys, when a key used in a
template, script or Kotlin literal is missing, when a register entry has no text, or when a text with
arguments contains a lone apostrophe.

To see a page in the other language, pick it under **Design and language** in your profile. Pages
without a signed-in user (login, `/setup`, errors) follow the system language `general.language`; the
browser’s `Accept-Language` does not count ([language](configuration.md#language)). Check it with:

```bash
curl -s http://localhost:8080/login | grep '<html'
```

Page tests therefore give their admin a language (`WebUser(language = "de")`) or set
`PANEL_SETTING_GENERAL_LANGUAGE` as a test property instead of sending a header.

A new language is a constant in `PanelLanguage` plus a `messages_<tag>.properties` file with every key.

## Times { #times }

Every `LocalDateTime` in the panel is UTC: new values come from `utcNow()`, never `LocalDateTime.now()`. Output goes
through the [system time zone](configuration.md#time-zone):

- templates: `#times.format(value, pattern)` (not `#temporals`), `#times.input(value)` for `datetime-local` fields;
- scripts: `TEI18n.dateTime(value, options)` for points in time, `TEI18n.date(value[, withTime])` for JSON wall-clock values;
- days ("today", a day in a chart): `SystemTime.today()`, `SystemTime.dateOf(value)`, boundaries with `SystemTime.startOfDayUtc(date)`;
- Discord texts: `DiscordTimestamps.full(value)` (`<t:…>`);
- `@Scheduled(cron = …)` without `zone`: cron jobs run in the system time zone.

`NoFixedTimeZoneTest` fails on a fixed zone, `LocalDateTime.now()` without argument or `#temporals`.

## Known limits

- **Without a Discord bot** the panel starts and `/setup` works; pages that need the bot show
  "Discord bot not set up" with a link to "Settings → Discord" instead. Until the bot is connected only owners and admins can log
  in, because the team role cannot be checked. The first login needs Discord; the OAuth2 login
  itself is set up in the browser with a one-time code. Further providers (profile `sso`) only work
  once Discord does.
- **Discord roles and channels** are chosen in the panel (Settings → Discord) and cannot be
  pre-filled from `.env`. Until the team role is chosen only owners and admins can log in; every
  other entry without a choice just switches its function off.
- **Required settings without defaults** are the "required" sections of `.env.example`: the panel
  database and the secret key. Without them the panel does not start.
- **The `fivem`, `qbcore` and `qbox` profiles need an x86_64 host.** FXServer exists for `linux/amd64` only. On Apple
  Silicon (Docker Desktop with Rosetta) it crashes at start with a segmentation fault in its
  Mono runtime (`Stack overflow in unmanaged`), with current and older builds alike. Use a
  Linux or Windows machine with an x86_64 CPU for the FiveM test server; the panel and the
  databases run fine on Apple Silicon.
- **Panel ↔ game server API:** features that talk to the game server at runtime need the
  panel's FiveM resources on the server. They are not installed by the recipe.
- **Grafana link helper:** the helper is a host tool run with `sudo`; it is not available inside
  the container.
