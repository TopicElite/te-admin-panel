# User guide

The user guide explains working with the panel for the team: players and sanctions, data from the game,
the in-game menu, tickets and the tools. The panel shows it under **User guide**, matching the installed
version. How to install and set up the panel is in [Administration](../index.md), how to contribute to it
in [Development](../contributing.md).

In the panel you see only the areas and sections you have permissions for. If something you need for your
work is missing, ask your team lead. If you open a page without the permission for it (from a link, say),
you land on the dashboard with a message that you lack the permission.

## Areas { #areas }

| Area | What it covers |
|---|---|
| [Players](players.md) | player list, file, notes, observation, analysis, sanction history |
| [Sanctions](sanctions.md) | issuing and revoking warnings and bans, templates, mass unban, Discord timeout and ban |
| [Characters and vehicles](characters.md) | characters, vehicles, stashes and phone apps from the game database |
| [Factions](factions.md) | factions, their members and warnings |
| [Game content](game-content.md) | items, shops, buy-back, crafting |
| [Jobs and world](jobs-world.md) | jobs with grades, map blips, NPCs, elevators, population |
| [In-game menu](ic-menu.md) | the admin menu in the game (`te_staff`) |
| [Team](team.md) | team members, permissions, absence, support activity, ratings |
| [Discord](discord.md) | tickets, voice support, reports from the game, Discord sanctions, welcome, logs |
| [Deploy](deploy.md) | deploy requests, roadmap and changelog |
| [txAdmin](txadmin.md) | start and stop servers, restart schedule, console, resources, configs |
| [LiveMap](livemap.md) | players live on the map |
| [Embed Builder](embed-builder.md) | build, send and later edit Discord messages |
| [Twitch](twitch.md) | streamers and live posts |
| [API tokens](api-tokens.md) | use the panel from scripts and AI tools |
| [Administration in the panel](administration.md) | settings, setup guide, modules, import, security |
| [Groups and templates](groups.md) | tool, IC and ACE groups, sanction templates |
| [Permissions reference](permissions.md) | every panel and in-game permission explained |

## Everywhere in the panel { #everywhere }

A few things work the same on every page.

### Search with Ctrl + K { #search }

`Ctrl` + `K` (`⌘` + `K` on a Mac) opens a search field from any page. It finds users, characters,
plates and phone numbers at once: type two characters, pick with the arrow keys, open with `Enter`. It
shows only what you may see anyway.

### Confirmations when deleting { #confirmations }

How strictly the panel asks depends on what is lost:

- **Reversible** — runs at once; a message with **Undo** appears at the bottom, for example for notes and
  absences.
- **Final** — a dialog names the consequence and asks for confirmation.
- **Serious** — you also type the name, for example for characters, garages, groups, sanction templates
  or servers. The name is checked on the server, not only in the browser.

All confirmations are dialogs in the panel: `Esc` cancels, and the focus starts on **Cancel**.

### Uploading files { #file-upload }

Every file field looks the same: a field with the file name and the button **Choose file**. You can also
drag the file onto the field. What the panel accepts (image, CSV, JSON …) is shown at the field; the
content is checked on upload, not only the file extension.

### Design and language { #design }

Under **Profile → Design and language** you set what applies to you only:

- **Theme** — Pure Black, Dark or Light.
- **Corners** — square or rounded.
- **Density** — *Comfortable* or *Compact*; Compact fits more rows on the screen.
- **Accent color** — one of the offered palettes.
- **Language** — German, English or the system language of the panel set by the admins.

Accent color and corners also apply to your in-game menu, density does not.

### What's new (changelog) { #changelog }

After an update of the panel a window **What’s new** shows the release notes of the new version once.
**Got it** closes it for you. All entries are under **Changelog**; when the list is empty, a link leads to the
release notes on GitHub.

The panel adds these entries itself at the start, in every language it has notes for; you read them in your
own language (English otherwise). Admins can edit or delete them like their own entries; editing changes only
the version in your language. A deleted release entry does not come back. Own entries (**+ New changelog**)
stay possible next to them.

## Notes { #notes }

!!! tip "Asking is always permission"
    Nobody expects you to know everything at once. Ask an admin when something is unclear.

!!! warning "Sanctions have consequences"
    Warnings, bans and other sanctions have real consequences for players. Read the guide to
    [sanctions](sanctions.md) before you act, and follow the rules of your server.
