# Security

What the panel does to protect itself and its users, and what you should do when you run it.
Secrets in the settings, owners, the setup code and SSH host keys are covered in
[configuration](configuration.md), [owners and permissions](owner-and-permissions.md) and
[servers](servers.md).

## HTTP headers

Every page is sent with:

| Header | Value |
|---|---|
| `Content-Security-Policy` | see below |
| `X-Frame-Options` | `DENY` — the panel cannot be framed by another site |
| `X-Content-Type-Options` | `nosniff` |
| `Referrer-Policy` | `strict-origin-when-cross-origin` |
| `Permissions-Policy` | camera, microphone, geolocation, payment, USB, serial, Bluetooth and motion sensors off |
| `Strict-Transport-Security` | `max-age=31536000`, **only on HTTPS requests** and without `includeSubDomains` |

HSTS depends on the panel knowing that the request came in over HTTPS. Behind a reverse proxy, the proxy must
send `X-Forwarded-Proto: https` (the panel runs with `server.forward-headers-strategy=framework`).

### Content Security Policy

```
default-src 'self'; script-src 'self' 'nonce-<new per request>'; style-src 'self' 'unsafe-inline';
img-src * data: blob:; media-src * data: blob:; font-src 'self' data:; connect-src 'self';
worker-src 'self' blob:; object-src 'none'; base-uri 'self'; frame-src 'none'; frame-ancestors 'none'
```

- **Scripts** run only from the panel's own files and from inline `<script>` blocks that carry the nonce of
  the request. Inline event handlers (`onclick="…"`), `javascript:` URLs, `eval` and scripts from other
  hosts are blocked, so injected markup cannot run code even where escaping failed. All third-party
  libraries (Chart.js, FullCalendar, CodeMirror, emoji-mart) are served from the panel (`static/vendor/`);
  the panel loads nothing from a CDN.
- **Images and videos** may come from any host, because avatars, item and shop images are entered as
  addresses.
- No plugins, no foreign `<base>`, no frames in or around the panel; scripts may only talk to the panel.
- **Styles** keep `'unsafe-inline'`: the templates carry thousands of `style` attributes, and moving them
  all to classes would not buy much — styles cannot run scripts.

**For developers:** a new `<script>` block needs `th:nonce="${cspNonce}"`, and templates and scripts may not
contain inline event handlers or `javascript:` URLs — `TemplateSecurityTest` fails otherwise. Elements name
an action instead (`data-action="save"`, `data-action-change="…"`, …), and the page registers it once with
`TEActions.register({ save(el, event) { … } })` (`static/js/actions.js`). Values go to scripts through
`data-` attributes, never by writing them into script text.

## Escaping

- Thymeleaf escapes everything by default. `th:utext` and `[(…)]` do not; each use needs a reason in the
  list of `TemplateSecurityTest`, which fails on a new one without an entry. Today there is one: the
  changelog text, which `ChangelogMarkdown` escapes completely before it adds bold, italics and code.
- In scripts, text goes into the page with `textContent`. Where HTML is built as a string, every value
  from users, Discord, the game database or the server passes `escapeHtml()` (`static/js/utils.js`,
  escapes `& < > " '`). Addresses for `href`/`src` additionally pass `safeUrl()`, which only lets `http(s)`
  and relative paths through (no `javascript:`).

## Client address

Rate limits, the IP check of the game-server bridge, API token logs and the security log all use the
client's address. The panel takes it from the TCP connection. Only when that connection comes from a
**trusted proxy** does it believe `X-Forwarded-For` — and then only the entry that proxy appended on the
right; everything further left was written by the client and can be forged. With several trusted proxies
in a row, the panel walks the header from the right until it reaches an address that is not one of them.

Trusted are always loopback (`127.0.0.0/8`, `::1`: a reverse proxy on the same host) plus whatever you
list in `panel.trusted-proxies` (`PANEL_TRUSTED_PROXIES`): IPv4/IPv6 addresses or networks with a prefix,
comma-separated, read at start-up, plus the word `gateway` for the gateway of the panel's container. Host
names are refused.

Typical setups:

| Setup | What the panel sees | `panel.trusted-proxies` |
|---|---|---|
| Reverse proxy on the host, panel as JAR on `127.0.0.1` | loopback | nothing to set |
| Reverse proxy on the host, panel in Docker with `127.0.0.1:8080:8080` | the gateway of the Compose network | `gateway` (the default in `deploy/.env.example`) or its address, e.g. `172.18.0.1` |
| Reverse proxy in a container on the panel's Docker network | the proxy container | **only the proxy's fixed address**, e.g. `172.28.0.10` ([installation](installation.md#proxy-in-a-container)) — never the network or the gateway |
| Panel in Docker with a public port and no reverse proxy | the gateway for everyone | **nothing** — put a proxy in front |

!!! warning "Proxy in a container: list its address, not its network"
    Where Docker cannot keep the source address, every client reaches a published port **through the
    gateway** of the Docker network: always with Docker Desktop (Windows, macOS), with rootless Docker, and
    for connections from the host itself through Docker's userland proxy. A proxy container then appends the
    gateway to `X-Forwarded-For`. If the gateway is trusted too — because a whole network such as
    `172.16.0.0/12` is listed — the panel would walk on to the entry the client wrote itself, and any client
    could choose its address: past the rate limits and the lock on wrong setup codes, and past the IP binding
    of API tokens and the sender check of the bridge (the token or the signature is still required).

    The panel therefore reads the gateways of its own networks at start-up (from `/proc/net/route`) and
    believes a gateway only as the direct peer — a reverse proxy on the host — never as an entry inside
    `X-Forwarded-For`. When a listed network contains the gateway, the start-up log warns. Still list the
    fixed address of the proxy container: then nothing else in that network counts as a proxy either.

Only list proxies that set `X-Forwarded-For` themselves and through which **every** request reaches the
panel. If clients can reach the panel past a listed address — for example a Docker port published on all
interfaces while the gateway is listed — they can choose the address the panel sees. Without a proxy in
front, a published Docker port shows every client as the gateway, so all share one rate-limit budget.

## Rate limits

Per client address (see above), in memory — a restart resets the counters:

| What | Limit | Answer |
|---|---|---|
| Starting a login (`/oauth2/authorization/…`) and the provider's callback (`/login/oauth2/code/…`) | 30 per minute | 429 with `Retry-After` |
| `/setup` and everything below it | 30 per minute | 429 with `Retry-After` |
| Wrong setup codes | 5 per minute, then locked for 1 minute, doubling up to 1 hour | message on the page |
| Bridge (`/api/fivem/**`, `/api/internal/**`): requests without a valid signature or replayed ([bridge](bridge-api.md#signed-requests)); a validly signed request from an address that is not allowed is refused (403) but not counted, it is shown on the server page instead ([te_bridge](bridge.md#panel-in-docker-behind-nat-or-a-proxy)) | 10 per minute, then every request from that address | 429 with `Retry-After` |
| API tokens (`/api/v1/**`) | 60 requests per minute per token, plus limits per action | 429 |

The game server's own requests with the right key are never counted.

## Login redirect

The address a login provider sends the user back to is built from `panel.base-url`
(`<panel.base-url>/login/oauth2/code/<id>`), for Discord and every further provider. A forged `Host` or
`X-Forwarded-Host` header therefore cannot redirect the login code to another site. Only while
`panel.base-url` is empty, the address is taken from the request — meant for the first setup; the setup
page then says so. Set `PANEL_BASE_URL` to the public address of the panel before you go live.

After the login the panel returns to the page that was asked for. Only the path and query of that page are
used, never a host: protocol-relative addresses (`//host`), backslashes and control characters are dropped,
and the user lands on the dashboard instead. Forms of the setup guide return only to registered steps.

## Uploads

| Where | Allowed | Checked |
|---|---|---|
| Appearance (logos, icons, login image) | PNG, JPEG, GIF, WebP as allowed per image, size and dimensions per image | content (file signature and image size), never name or content type; no SVG |
| Item images | PNG, at most 10 MB | content: must be a PNG; the file is always saved as `<item name>.png` |
| Import (txAdmin, CSV/JSON) | text files, at most 64 MB | no binary content, then parsed as JSON or CSV; only admins with the import permission |

The global upload limit is 64 MB per file and 70 MB per request (`spring.servlet.multipart.*`); a reverse
proxy in front needs at least the same body size. Uploaded images are served with
`X-Content-Type-Options: nosniff` and a content type from the checked format.

## Running the panel

### Docker

The image runs the panel as the unprivileged user `panel`. The entrypoint starts as root only to apply
`PUID`/`PGID` and to prepare `/data`, then drops to that user for good with `no_new_privs` set, so nothing
the panel starts (ssh, rsync) can regain privileges. `PUID=0` or `PGID=0` is refused. Started with
`--user <uid>:<gid>`, the entrypoint skips that step and runs as given.

### systemd (JAR)

Use the unit shipped in `deploy/systemd/te-admin-panel.service`; installing it and opening extra paths is
described in [installation](installation.md#as-a-jar-with-systemd). What it does for security:

- Runs the JAR as its own user `te-panel`, never as root, without any capability
  (`CapabilityBoundingSet=` empty) and with `NoNewPrivileges`; port 8080 needs none.
- `ProtectSystem=strict` makes the whole file system read-only; only the data folder (`StateDirectory`,
  `/var/lib/te-panel`) is writable, plus the FiveM folders of servers with local file access that you add
  with `ReadWritePaths` ([servers](servers.md)).
- `ProtectHome=true` hides `/home` — keep SSH keys and FiveM folders outside it, or open exactly them.
- Its own `/tmp`, no devices, kernel tunables, modules, logs, clock and control groups are protected,
  namespaces and SUID/SGID are restricted, only IP, Unix and netlink sockets.
- `MemoryDenyWriteExecute` stays off: the Java JIT needs writable and executable memory.
- `panel.env` holds `PANEL_SECRET_KEY` and the database password: mode `0600`, owned by root.
- Keep port 8080 on `127.0.0.1` behind a reverse proxy that terminates HTTPS
  ([client address](#client-address)).

## Joining the game server

When a player connects, the game server asks the panel. The panel checks, in this order: Discord membership
(switch [Discord membership](discord.md#discord-membership), on by default), the
[whitelist](discord.md#whitelist) if required, bans and ban evasion, then account age and CheaterStats (module
`security`). A check that is required but cannot be decided (whitelist without bot, membership without bot)
turns the player away instead of letting them in. A Discord identifier is always required.

If the panel gives no answer, the game server runs a fallback check of its own: account age and CheaterStats only,
no whitelist and no bans. For the account age it follows the minimum the panel reported with its last answer
(none while the check is off in the panel); before the panel has ever answered it uses its own setting (14 days by
default).

## Files and numbers from requests

- A file name from a request or from the game database is resolved below its folder and checked to still
  lie inside it after normalizing (`..`, absolute paths): item images, import staging, SQL backups of game
  data. Files on game servers go through one guarded file access ([servers](servers.md)).
- Page numbers are turned into row offsets without overflow; negative pages count as the first page.

## Logging

Values from players, Discord, requests and the game server end up in log messages. So that none of them can
start a fake log line, the panel writes line breaks in the messages of its own loggers (`de.topicelite.*`)
and in the messages of exceptions they log as the text `\n` / `\r` (also `\u0085`, `\u2028`, `\u2029`).
Stack traces keep their lines; messages of Spring, Tomcat or Liquibase stay as they are, so start-up
failure reports remain readable.

This happens in the log layout, for every pattern: the panel replaces logback's `%m` / `%msg` / `%message`
and sets `logging.exception-conversion-word=%safeWEx`. Everything else is Spring Boot's default logging,
and the `logging.*` properties (`logging.pattern.console`, `logging.file.name`,
`logging.structured.format.*`, …) work as documented by Spring Boot. A custom pattern keeps the protection
as long as it uses `%m` and does not override the exception word with `%ex`/`%wEx`. Structured logging
(JSON) escapes line breaks on its own.

### Player data in the log

The log does not carry character keys, phone numbers, plates or character names in full. Where an admin action
in the game database is logged (deleting a character, changing a phone number or plate, phone apps, bundles,
backups), the line shows short masks: a character key keeps its form and the first four characters of the
license (`char1:3f9a…`, a citizenid `AB…`), a phone number its last four digits (`…1234`), a plate its first
two characters (`AB…`); names and backup file names are left out. The full record of who changed what is the
note in the player's file in the panel. When the player has no panel user, the note goes to the panel's audit
log (Settings → Log, kind “Game data without a user note”) instead of the text log.

### Error pages { #error-pages }

A browser never gets a blank or half page: every error (unknown address, missing permission, wrong
method, malformed request, an exception, a page that fails while it is being built) shows the panel’s error
page in the person’s language, also on the login and setup pages and without login. It never shows the
message or the stack trace. Every error except “page not found” carries an **error ID** of eight characters
(for example `K7QX2M9A`); the same ID is in the log line with the details:

```bash
docker compose logs panel | grep K7QX2M9A          # Docker
grep K7QX2M9A /var/lib/te-panel/logs/te-admin-panel.log   # JAR
```

Server errors (5xx) are logged as `ERROR` with the stack trace, other client errors as one `WARN` line, “page
not found” only at `DEBUG`; the line names the method the client sent. A request that leaves out a required
field or sends an upload without a file is answered with 400 (“invalid request”), never with a server error. Addresses under `/api/` (bridge, API tokens) and clients that do not ask for HTML
get JSON (`timestamp`, `status`, `error`, `path`) as before. Spring’s “Whitelabel Error Page” is switched off.

## Dependencies and updates

The panel runs on Java 25 (LTS), Kotlin and Spring Boot 4.2. Spring Boot's dependency management sets the
versions of Tomcat, Spring Framework, Spring Security, Thymeleaf, Jackson, Hibernate and the JDBC drivers,
so a Spring Boot patch release brings their security fixes along; only libraries outside it (JDA, twitch4j,
OkHttp, java-diff-utils) have their own version in `build.gradle.kts`.

| Check | Where | When |
|---|---|---|
| Trivy: OS packages of the image and every library in the JAR | `.github/workflows/image-scan.yml` (reports), `release.yml` (critical findings stop the release) | on changes to the build files, weekly, every release |
| CodeQL (`security-extended`; log injection excluded, because the log output handles it, see [Logging](#logging)) | `.github/workflows/codeql.yml`, configuration `.github/codeql/codeql-config.yml` | on code changes, weekly |
| Dependabot: Gradle, Docker base images, Compose files, Actions | `.github/dependabot.yml` | weekly |

Run the image scan locally against your own build:

```bash
docker build --pull -t te-admin-panel:scan .
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.76.2 \
  image --scanners vuln --severity CRITICAL,HIGH te-admin-panel:scan
```

The Java major version is raised by hand (toolchain, `Dockerfile`, workflows), never by Dependabot alone.
If you run the JAR yourself, keep your Java runtime on the latest update of its version.

## Reporting a vulnerability

Please do not open a public issue. Contact the maintainers privately as described in `SECURITY.md` of the
repository.
