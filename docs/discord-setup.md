# Setting up Discord step by step

This page walks through everything you do in Discord for the panel, from the first application to the
roles and channels, and says where each value goes in the panel. The reference pages behind it are
[Owners and the first start](owner-and-permissions.md) (login) and [Discord](discord.md) (bot, roles,
channels, templates).

You need: a Discord account that owns or administers your community server, and a panel that is
already running ([installation](installation.md)).

| Step | Where | Result |
|---|---|---|
| 1. Developer mode | Discord app | You can copy IDs |
| 2. Create the application | Developer Portal | One application for login and bot |
| 3. Login (OAuth2) | Developer Portal → `/setup` | Client ID, client secret, redirect |
| 4. Bot | Developer Portal | Bot token, intents, private bot |
| 5. Invite the bot | Discord | The bot is a member of your server |
| 6. Role order | Discord → Server Settings → Roles | The bot may hand out roles |
| 7. Connect | Panel → Settings → Discord | Status "connected" |
| 8. Roles and channels | Panel → Settings → Discord | Team, whitelist, log channels … |

## 1. Turn on developer mode

In the Discord app: **User Settings → Advanced → Developer Mode**. Afterwards a right-click on a
server, a channel, a role or a person offers *Copy ID*. You need it for your own Discord ID
(`PANEL_OWNERS`) and for the server ID.

## 2. Create the application

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) and sign in with
   your Discord account.
2. **New Application**, give it a name (for example the name of your panel), accept the terms and
   create it.
3. Optional: on **General Information** upload an icon. Players see name and icon on the login page
   of Discord and on the bot.

Use **one** application for the login and the bot. The setup guide builds the bot's invite link from
the login's client ID; with two applications you have to build that link yourself (step 5).

## 3. Login (OAuth2)

The panel logs everybody in through Discord. On the first start it is in setup mode and asks for
these values on `/setup` ([first start](owner-and-permissions.md)).

1. In the application: **OAuth2**.
2. **Client ID:** copy it.
3. **Client Secret → Reset Secret**, confirm and copy it. Discord shows it only once; if you lose it,
   reset it again and enter the new one in the panel.
4. **Redirects → Add Redirect:** the address `/setup` shows, for example
   `https://panel.example.com/login/oauth2/code/discord`. It must match exactly (scheme, host, port,
   path). Save the change at the bottom of the page.
5. In the panel on `/setup`: enter client ID and client secret, then test with *Sign in with Discord*.

Later changes go to **Settings → Login**. If you open the panel under a second address (for example a
test port), add that redirect as well.

## 4. Bot

1. In the application: **Bot**.
2. **Reset Token**, confirm and copy the token. It is shown only once. Whoever has it controls the
   bot: never put it in a file you share, a screenshot or a chat.
3. **Privileged Gateway Intents:** turn on **Server Members Intent** and **Message Content Intent**.
   The panel needs the members for team roles, whitelist and logs, and the message content for
   tickets, the spam trap and message logs. *Presence Intent* is not needed.
4. **Make the bot private** (recommended): first set **Installation → Install Link** to *None*, then
   turn off **Bot → Public Bot**. Otherwise anybody with the client ID could add your bot to their
   own server. Discord refuses to turn off *Public Bot* while an install link is set.
5. Save the changes.

## 5. Invite the bot

The easiest way is the invite link in the panel: **Settings → Guide → Discord bot** shows it as soon
as the login's client ID is stored. It asks for exactly the permissions the panel uses, never
*Administrator* (list in the [setup guide](setup-guide.md)).

Without the panel's link: **OAuth2 → URL Generator**, scopes `bot` and `applications.commands`,
tick the same permissions under *Bot Permissions*, open the generated link and choose your server.

Only someone with *Manage Server* on that server can add the bot.

## 6. Role order on your server

Discord only lets a bot hand out or take away roles that are **below its own highest role**, and it
can only time out or ban members whose highest role is below it as well.

1. **Server Settings → Roles.**
2. Drag the bot's role (it carries the name of the application) above every role the panel should
   give: the whitelist role, auto roles and the roles of the role-picker panels.
3. Keep it **below** your admin roles if the panel must not be able to sanction admins.

Channel overrides can still lock the bot out: if a category denies *View Channel* to everyone, add the
bot's role to it (tickets, voice support, log channels).

## 7. Connect the bot in the panel

1. Right-click your server in Discord → **Copy Server ID**.
2. In the panel: **Settings → Discord** (or the step **Discord bot** of the guide), enter the bot token
   and the server ID, save.
3. The status changes to *connected* within a few seconds, no restart needed. If it says *failed*,
   the reason is shown next to it: usually a wrong token, a missing intent (step 4) or the bot is not
   on the server (step 5).

## 8. Roles and channels

Once the bot is connected, **Settings → Discord** lists every role and channel the panel uses, each as
a dropdown with the roles and channels of your server. Nothing is required; an empty entry switches
that function off. The usual first choices:

- **Team:** who may log in to the panel and counts as team member. Without it only owners and admins
  can log in.
- **Whitelist:** the role players need to join the game server, and the switch *Whitelist required*
  ([whitelist](discord.md#whitelist)). The switch *Discord membership required* (on by default) decides
  whether players must be on your Discord server at all ([Discord membership](discord.md#discord-membership)).
- **Channels:** where the panel posts (logs, live notifications, tickets, voice support). The guide
  steps **Roles** and **Channels** show the same entries.

What each entry does: [roles and channels](discord.md#roles-and-channels). The texts the bot posts
are edited under **Settings → Discord → Templates** ([message templates](discord.md#message-templates)).

## Checklist when something does not work

| Symptom | Cause |
|---|---|
| Login: "invalid redirect_uri" on Discord's page | The redirect in step 3 differs from the panel's address (http/https, port, trailing slash) |
| Login fails, log shows `invalid_client` | Wrong client secret, or it was reset in the portal |
| Login page says the sign-in *expired or was started in another window* (log: `authorization_request_not_found`) | The panel no longer knows the sign-in that Discord confirmed: the panel restarted, the session ran out, or the confirmation came from an old tab. Not a setup problem; sign in again |
| Status *failed*, reason mentions intents | Step 4.3 not saved |
| Status *failed*, bot not on the server | Step 5, or the server ID belongs to another server |
| Roles are not given or taken | The bot's role is below the role (step 6) |
| Nothing appears in a channel | A channel override denies the bot *View Channel* or *Send Messages* |
| Two panels post everything twice | Both use the same bot; switch off *This instance sends to Discord* on one of them ([two instances](discord.md#two-instances-one-bot)) |
