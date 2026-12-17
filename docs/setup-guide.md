# Setup guide

After the first start the panel walks you through everything it needs, one step at a time. You do
not need to know beforehand where a setting lives: each step shows the fields that belong to it,
says what it is for and what does not work without it, and links to the manual.

The guide is at **Settings → Guide** (`/settings/guide`). Owners and admins can open it.

## When it shows up

- **First login:** an owner who logs in without having asked for a specific page lands on the guide
  as long as nothing is set up yet (no step done or skipped). Language and time zone from `/setup` are
  left out of this check, although the appearance step already shows them as done. The panel's start address (`/` or `/dashboard`) does not count as a specific page. Everybody else lands
  on the dashboard.
- **Dashboard:** while a step is open, owners and admins see a narrow card "Setup: x of y"
  with **Next**, which opens the next open step.
- **Hide it:** the overview has **Hide guide**. The card disappears and the guide no longer
  opens after the login; it stays reachable under Settings.

The guide never covers another page.

## Steps

| Step | What you set | Done when | Problem when |
|---|---|---|---|
| Appearance | System language and time zone (both also picked in `/setup`), panel name, short name and community name; colours, links, logo and images on the appearance tab | the system time zone is chosen (saved, also as `UTC`, in the form, in `/setup` or via `PANEL_SETTING_GENERAL_TIME_ZONE`); the default UTC alone does not count, so the step stays open and says so. Skip it to keep UTC without saving it | — |
| Choose modules | Which modules (features) the panel offers; switch on the integrations you want to use here, otherwise the step *Integrations* does not appear | any module has been switched once | — |
| Discord bot | Bot token, server ID and "This instance sends to Discord" (off for a second instance sharing the bot); the step explains the Developer Portal, the required intents and offers an invite link with the needed permissions | the bot is connected | the connection failed (reason shown) |
| Roles | Which Discord roles count as team, whitelist and so on | a team role is chosen | "Whitelist required" is on but cannot be checked |
| Channels | Where the panel posts | at least one channel is chosen | — |
| FiveM servers | Servers with file access, txAdmin, game database and bridge; **Test connection** per server; the jobs *Workshop server* and *Default target* (which server receives generated files, which one is the default deploy target) | a server exists, the main server has a game database, and every job has a server or is unambiguous (still open while there are several servers of the usual kind and none is chosen) | an SSH server has no confirmed host key |
| Integrations | Access data of the switched-on integrations (Grafana, Twitch, Plane, CheaterStats); each links to its page under **Integrations** with **Test connection** | every switched-on integration has at least one stored setting (empty fields are listed as a hint) | — |
| Team and admins | Admins and team members | there is an admin, or an active team member with a team role who is not an owner | — |
| Further sign-in options | Optional further login providers (OpenID Connect, OAuth2) next to Discord ([login providers](login-providers.md)); skip it if Discord is enough | a provider is ready | a switched-on provider does not work (reason shown) |

- **Order follows dependencies.** Roles and channels need the connected bot. Until then they are
  shown as *waiting* with a hint and can be skipped.
- **Steps of switched-off modules disappear.** The integrations step only appears while an
  integration is switched on; all of them are off by default. Roadmap and website belongs to the
  changelog feature and is not part of this step.
- **Owner-only steps** (Team and admins: only owners grant the admin permission; Further sign-in options: only
  owners change the login) are marked. Admins see
  them read-only and cannot skip them.

## How the state is computed

A step's state (open, done, skipped, problem, waiting) is computed from the real settings every
time the page loads. Nothing is ticked off: whatever you configure on the settings tabs counts just
the same. The guide stores only two things, as settings in the panel database:

| Key | Meaning |
|---|---|
| `onboarding.skipped` | steps you skipped (comma-separated keys) |
| `onboarding.hidden` | the guide is hidden from the dashboard and the login |

Connection tests are not stored; their result is shown in the step after you run them.

## Saving

The steps use the same forms, validation and audit log as the settings tabs. Secrets are never
sent back to the browser. A step that shows only some fields of a tab saves only those fields.
After saving you return to the step; an error is shown there.

Each step has **Back**, **Skip** and **Next**. A skipped step can be resumed.

## Bot invite link

The invite link uses the client ID of the Discord login (**Settings → Login**) and asks for
these permissions, never *Administrator*: View Channels, Manage Channels, Manage Permissions, Manage
Roles, Manage Server (invite tracking), View Audit Log, Ban Members, Timeout Members, Send Messages,
Send Messages in Threads, Create Public Threads, Create Private Threads, Manage Threads, Embed Links,
Attach Files, Read Message History, Manage Messages, Mention Everyone, Connect, Move Members. If the
bot belongs to a different Discord application than the login, choose the same permissions in that
application's URL generator. See [Discord](discord.md) for the bot itself.

## For developers

A step is a Spring bean implementing `SetupGuideStep` (package `onboarding`). A module adds its own
step by declaring one with `module` set to its key, an `order` and, if needed, `requires`. The step
computes its state in `status()` and renders a Thymeleaf fragment whose forms post to the existing
endpoints with the hidden field `guide=<step key>`.
