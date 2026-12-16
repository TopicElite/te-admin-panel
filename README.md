# TE Admin Panel

A self-hosted web panel for running a FiveM roleplay community: your team signs in with Discord,
manages players, characters and sanctions, answers tickets, controls txAdmin and deploys resources
to your game servers — from one place, with fine-grained rights per team member.

- **One panel for game and Discord.** Player and character data from the game database, a Discord
  bot for tickets, sanctions, logs and community features, and the bridge resource that connects
  the game server.
- **Modular.** Every feature is a module you can switch off. A module that is off has no pages, no
  API routes, no background jobs and no Discord listeners.
- **Fine-grained rights.** Owners are set in the configuration, admins are granted by owners, and
  every team member gets exactly the rights of their tool groups or Discord roles.
- **Your look.** Name, logos, colors and the texts the panel sends to Discord and into the game are
  settings, not code.
- **Your infrastructure.** Panel database MariaDB, MySQL or PostgreSQL; game servers on the same
  host, on other hosts over SSH, as many as you like.

## Features

| Area | What you get |
|---|---|
| Players and characters | Search, profiles, notes, sanctions (warnings, kicks, bans), vehicles and plates, stashes, phone numbers, factions, multijob, live map |
| Discord | Ticket system with forms and ratings, voice support, Discord sanctions, welcome and role buttons, log channels, embed builder, changelog and roadmap posts |
| Game server operations | txAdmin control (start, stop, restart, schedule, console, logs), config files with history, deploy requests between servers with backup and rollback, maintenance mode |
| Game scripts | Items, shops and crafting, jobs, world (blips, NPCs, elevators) |
| Integrations (off by default) | Grafana, Twitch, Plane, CheaterStats |
| Automation | REST API under `/api/v1` with scoped, IP-bound tokens |
| Import | Bans and players from txAdmin, Discord bans and timeouts, CSV and JSON files |

The full list with keys and dependencies is in [modules](docs/modules.md).

## Quick start with Docker

Requirements: Docker Engine 24+ with Compose v2, a Discord account, and about 2 GB of memory.

Take the newest version from the [releases page](https://github.com/TopicElite/te-admin-panel/releases)
and put it in place of `<version>` (without the leading `v`). Before the first release there is no image
yet; [installation → Which version](docs/installation.md#which-version) shows how to try the development state.

```bash
mkdir te-admin-panel && cd te-admin-panel
curl -fsSLO https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/docker-compose.yml
curl -fsSL -o .env https://raw.githubusercontent.com/TopicElite/te-admin-panel/v<version>/deploy/.env.example
# edit .env: PANEL_SECRET_KEY, PANEL_OWNERS, PANEL_BASE_URL, the database password, PANEL_VERSION=<version>
docker compose up -d
docker compose logs -f panel
```

On the first start the panel opens a setup page and asks for a one-time code, which it prints to the
log. After that, the setup guide in the panel walks you through the Discord login, the bot, roles,
channels and your game servers.

For production, put a reverse proxy with TLS in front of the panel. Installation as a JAR with
systemd, two servers and SSH are covered in [installation](docs/installation.md).

## Documentation

The pages are also published as a website, in English and German
([topicelite.github.io/te-admin-panel](https://topicelite.github.io/te-admin-panel/), German under
[/de/](https://topicelite.github.io/te-admin-panel/de/)). Every page has a German version next to
it (`docs/<page>.de.md`).

| Topic | |
|---|---|
| [Installation](docs/installation.md) | Docker, JAR with systemd, one server, two servers, SSH |
| [Windows](docs/windows.md) | What works with the panel and with game servers on Windows, and what does not yet |
| [Configuration](docs/configuration.md) | Required properties, secret key, settings |
| [Owners and permissions](docs/owner-and-permissions.md) | First start, owners, admins, rights, recovery |
| [Setup guide](docs/setup-guide.md) | The step-by-step setup inside the panel |
| [Servers](docs/servers.md) | Game servers, file access, SSH, deploy requests |
| [te_staff](docs/te-staff.md) | The in-game staff menu: install, ACE lines, who can open it, settings |
| [Databases](docs/database.md) | Panel database and game database |
| [Game database mapping](docs/game-database.md) | Framework and script profiles, own mappings, check and dry run |
| [Items from the database](docs/items.md) | Publishing items through te_bridge, the ox_inventory stub, the file route, import |
| [Discord](docs/discord.md) | Bot, roles, channels, templates |
| [Modules](docs/modules.md) | Every module, its dependencies and rights |
| [Login providers](docs/login-providers.md) | OpenID Connect and OAuth2 in addition to Discord |
| [Integrations](docs/integrations.md) | Grafana, Twitch, Plane, CheaterStats |
| [Import](docs/import.md) | Taking over data from txAdmin, Discord and files |
| [Security](docs/security.md) | Headers, Content Security Policy, rate limits, running the panel safely |
| [Development](docs/development.md) | Local development environment with Docker |
| [Kotlin for Java developers](docs/kotlin-for-java-developers.md) | What a Java developer needs to know to contribute |

## Contributing

Contributions are welcome. Read [CONTRIBUTING](CONTRIBUTING.md) first; security issues go through
[SECURITY](SECURITY.md), never into a public issue.

## License

The TE Admin Panel is free software under the [GNU Affero General Public License v3.0](LICENSE) or,
at your option, any later version (`AGPL-3.0-or-later`). If you run a modified version for others over
a network, you have to offer them its source code.

Fonts, JavaScript libraries and game imagery made by others keep their own licenses; they are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
