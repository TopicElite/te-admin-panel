# TE Admin Panel

A self-hosted web panel for running a FiveM roleplay community: your team signs in with Discord,
manages players, characters and sanctions, answers tickets, controls txAdmin and deploys resources
to your game servers — from one place, with fine-grained permissions per team member.

- **One panel for game and Discord.** Player and character data from the game database, a Discord
  bot for tickets, sanctions, logs and community features, and the [bridge resource](bridge.md) that
  connects the game server.
- **Modular.** Every feature is a [module](modules.md) you can switch off. A module that is off has no
  pages, no API routes, no background jobs and no Discord listeners.
- **Fine-grained permissions.** [Owners](owner-and-permissions.md) are set in the configuration, admins are
  granted by owners, and every team member gets exactly the permissions of their tool groups or Discord roles.
- **Your look.** Name, logos, colors and the texts the panel sends to Discord and into the game are
  settings, not code.
- **Your infrastructure.** Panel database MariaDB, MySQL or PostgreSQL; game servers on the same host,
  on other hosts over SSH, as many as you like. ESX, QBCore and Qbox through the
  [game database mapping](game-database.md).

## Three parts

This documentation has three parts, shown as tabs at the top:

- **[User guide](handbook/index.md)** for the team: how to work with the panel. The panel shows it
  itself as well, matching the installed version.
- **Administration** for operators: installing, setting up and running the panel — this part.
- **[Development](contributing.md)** for contributors: local setup, architecture, API and bridge
  interface.

## Where to start

| You want to … | Read |
|---|---|
| install the panel | [Installation](installation.md), then [Configuration](configuration.md); on Windows first [Windows](windows.md) |
| get through the first start | [Owners, admins and the first start](owner-and-permissions.md) and the [setup guide](setup-guide.md) |
| connect your game server | [Servers](servers.md), [te_bridge](bridge.md), [te_staff](te-staff.md) and [game database mapping](game-database.md) |
| set up Discord | [Discord](discord.md) and, for SSO, [login providers](login-providers.md) |
| take over existing bans and players | [Import](import.md) |
| run it safely | [Security](security.md) |
| contribute | [Contributing](contributing.md), [Development](development.md) and [Kotlin for Java developers](kotlin-for-java-developers.md) |

## Quick start with Docker

Requirements: Docker Engine 24+ with Compose v2, a Discord account, and about 2 GB of memory.

Take the newest version from the [releases page](https://github.com/TopicElite/te-admin-panel/releases)
and put it in place of `<version>` (without the leading `v`). Before the first release there is no image
yet; [installation → Which version](installation.md#which-version) shows how to try the development state.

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

## License

Free software under the GNU Affero General Public License v3.0 or any later version
(`AGPL-3.0-or-later`). If you run a modified version for others over a network, you have to offer them
its source code.
