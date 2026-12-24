# Owners, admins and the first start

The panel knows three levels of trust:

| | Owner | Admin | Team member |
|---|---|---|---|
| Comes from | the property `panel.owners` | the admin permission, granted in the panel | the team role in Discord |
| Stored in the database | **never** | yes (`web_user.administrator`) | yes |
| Has | all permissions | all permissions | the permissions given to them (individually or through a tool group) |
| Grants | the admin permission | normal permissions, tool groups | — |
| Needs the team role in Discord | no | yes, for API tokens | yes |
| Can be blocked or deprived of permissions in the panel | **no** | by an owner | by an admin or a member with the permission |

## Owners

Owners are the Discord IDs in `panel.owners`, separated by commas:

```properties
panel.owners=123456789012345678,234567890123456789
```

or as an environment variable:

```bash
PANEL_OWNERS=123456789012345678,234567890123456789
```

Invalid entries are skipped with a warning in the log at start-up. A list that has entries but no
valid ID at all makes nobody an owner and is **not** treated as empty: the setup does not offer to
adopt a login then. Only a list that is not set at all does.

- The list is read on every request and never written to the database. To find your Discord ID,
  enable *Developer Mode* in Discord (Settings → Advanced) and use *Copy User ID* on your profile.
- An owner is always an admin: `isAdmin = isOwner || administrator`. The admin flag of an owner is
  not set, so removing someone from `panel.owners` really takes their permissions away.
- Owners log in without the team role and without being a member of the Discord server. This keeps
  you from locking yourself out while you set up the panel.
- In the panel owners show an **Owner** badge. Their block button, their permissions and their admin
  switch are disabled with the note that owners come from the properties.
- **Removing an owner:** take the ID out of `panel.owners` and restart ([how](installation.md#restart): with Docker `docker compose up -d`, `restart` keeps the old `.env`). On the next request the
  person is a normal user again. Without the team role their sessions end and their API tokens stop
  working (they are not revoked and work again if the person gets access back). If they also hold
  the admin permission granted in the panel, they stay an admin.

## Admins

- Only **owners** grant and revoke the admin permission: *Team → user → Administrator → Make admin /
  Revoke*. Admins see the switch, but disabled.
- Every grant and revocation is written to the audit log (*Settings → Log*).
- Revoking the admin right of someone without the team role ends their sessions at once.
- Admins need the team role for their API tokens; owners do not.
- In the game (staff menu of `te_staff`) owners and admins count as team members as well, by the same
  rule as the login: they need an IC permission group (or IC permissions of their own), but no team role. A
  blocked admin gets no staff menu, an owner always does.

## Team members and their permissions

The team role in Discord (*Settings → Discord → Roles*) only decides **whether** someone gets into the
panel. **What** they may do you grant per member:

- **Tool group** (at most one per member) for the panel permissions, plus **single permissions**:
  *Team → member → Permissions*. You maintain the groups themselves under *Administration → Tool groups*.
- **IC group** and single IC permissions for the staff menu in the game, global or per character:
  *Team → member → IC menu permissions*; groups under *Administration → IC menu groups*.
- **FiveM groups** and ACEs: *Team → member → FiveM permissions*; groups under *Administration → FiveM groups*.
- The **admin permission** gives every panel permission and only an owner grants it (see above).

With several servers (live and test) every tool, IC and FiveM group has **Applies on**: all servers (the
default), live servers only, test servers only or selected servers. Outside its scope the group does not count
in the game; panel permissions in the browser stay as they are ([Servers](servers.md#several-servers)).

So a new team member has **no** permissions at first. Discord roles do not give a tool group; the panel
never maps roles to groups. A tool group is only assigned automatically through a further login provider
with **group mappings** (*Settings → Login → provider*, owners only): on every login through the provider
the first matching group sets the tool group
([Login providers](login-providers.md#team-and-tool-groups-from-the-provider)).

Every change of permissions is written to the audit log (*Settings → Log*, kind *Permissions and groups*):
creating, renaming and deleting tool, IC and FiveM groups, their permissions, inheritance and ACEs; a
member's tool group, single permissions, IC group, IC permissions, FiveM groups and ACEs, also per
character; the tool group a login provider sets (actor `login provider <id>`). For permissions, *Before*
lists the changed permissions that were granted and *After* those granted now; unchanged permissions do
not appear. The log names the member and the group and shows each permission by its label; what is stored
is the Discord ID, the group number and the permission key, so a deleted member or group keeps its ID there.
The admin permission has its own kind *Admin permission*. Blocking, unblocking (also the automatic block when
a member loses the team role in Discord) and the team join date are no permissions and have the kind *Team
members*.

## First start: setup with a one-time code

On the first start there is no login yet: the Discord application of your server has to be
entered first. Until then the panel runs in **setup mode**:

1. Every page leads to `/setup`. The panel writes a **setup code** to the log and to the file
   `<panel.data-dir>/setup-code` (readable only by the panel's user):

   ```text
   ... WARN ... SetupService : First-run setup required. Open /setup and enter this code (valid for 24 hours, single use): ABCD-EFGH-IJKL-MNOP-QRST-UVWX-YZ It is also in /data/setup-code.
   ```

   The database stores only a hash of the code. The code is valid for 24 hours and works once.
   After five wrong entries within a minute the address is locked for a minute, every further lock
   doubles (up to one hour). Without a valid code, restart the panel to get a new one.
2. Open `/setup`. The first step is the **system language** of the panel (English or German, English is
   preselected): click one and the page switches at once. It is stored as soon as you have entered the code
   (every change after that at once), even if you test the login in another browser, and
   applies to everyone who has not picked a language in their profile, and to the login page
   ([language](configuration.md#language)). Below it pick the **system time zone**; the field suggests the zone
   of your browser ([time zone](configuration.md#time-zone)). Then enter the code. Without a click, the language
   the page is shown in and the suggested zone are stored with the code (unless they are already set, e.g. during a
   recovery); a later pick replaces them. You get a setup session of 30 minutes
   that can only set up the login — nothing else.
3. The page shows the **redirect URL** of your panel, e.g.
   `https://panel.example.com/login/oauth2/code/discord`. In the
   [Discord Developer Portal](https://discord.com/developers/applications) open your application
   (the one of your bot works), add the URL under *OAuth2 → Redirects*, copy the *Client ID* and
   create a *Client Secret*. Enter both on the page. The URL is built from `panel.base-url`; while that
   property is empty, it comes from the address you opened the page with, and the page says so. Set
   `PANEL_BASE_URL` before you go live ([security](security.md#login-redirect)).
4. **Test the login** with *Sign in with Discord*. The setup is complete only when the Discord ID you
   log in with is in `panel.owners`. Someone who only got hold of the code cannot make themselves
   an owner this way. If you log in from another browser (the setup session stays in the first one), the
   first login of an ID from `panel.owners` completes the setup just the same; adopting an ID while
   `panel.owners` is empty only works in the browser where you entered the code.
   - **`panel.owners` is empty:** the page offers to adopt the ID you just logged in with as owner
     **until the next restart** and shows the line to add, e.g. `PANEL_OWNERS=123456789012345678`.
     Add it before you [restart](installation.md#restart), otherwise the ID is no owner any more.
   - **Your ID is not in the list:** add it, restart and log in again, or log in with an owner
     account.
   - **The login fails:** the log names the reason, e.g.
     `Discord login failed: [invalid_token_response] … [invalid_client] …` for a wrong client secret.
     If the page says the test sign-in *expired or was started in another window*
     (`[authorization_request_not_found]`), your settings are fine: start the test sign-in again.
5. After that the code is invalid and `/setup` answers `404`. Everything else (bot token, server,
   modules) is set up as owner under **Settings**.

> **Wrong credentials saved and the setup session is gone** (30 minutes over, browser closed or panel
> restarted): the panel counts as set up as soon as client ID and secret are stored, so a restart
> alone does not issue a new code and `/setup` answers `404`. Request one with a
> [recovery](#recovery).

**Skipping the setup.** If client ID and secret are pre-filled, the panel starts without setup mode
and owners log in directly:

```bash
PANEL_SETTING_LOGIN_DISCORD_CLIENT_ID=123456789012345678
PANEL_SETTING_LOGIN_DISCORD_CLIENT_SECRET=your-client-secret
```

Like every pre-fill, they are taken over only while the database has no value
([configuration](configuration.md#pre-filling-settings-from-the-environment)).

> The Discord bot is optional for the setup: token and server are set later under Settings →
> Discord ([Discord](discord.md)). Until the bot is connected, only owners and admins can log in.

## Changing the login later

Owners change client ID and secret under *Settings → Login*. Admins can see the tab but not
change it. The new values apply to the next login without a restart.

The same tab adds further login providers (OpenID Connect, OAuth2) next to Discord. Discord stays
mandatory: the first login through such a provider links the Discord account once, and owners and
admins remain Discord IDs ([further login providers](login-providers.md)).

## Recovery

If no owner can log in any more — for example because the client secret was reset in Discord —
whoever has access to the server requests a new code:

- create the empty file `<panel.data-dir>/recover`, or
- start the panel once with `--panel.recover=true` (or `PANEL_RECOVER=true`).

On that start the panel issues a new code (log and `setup-code` file) and deletes the `recover`
file. The panel keeps working for everyone else. `/setup` opens only the login part: you enter the
code, correct client ID and secret (leave the secret empty to keep the stored one) and test the
login as above. All other settings stay as they are. Setup and recovery are written to the audit
log.

## Data folder

`panel.data-dir` (environment `PANEL_DATA_DIR`) is the folder for files the panel writes itself,
here the setup code and the recovery request (also [uploaded images](configuration.md#appearance)). The default is `data` next to the working directory
of the JAR; the Docker image uses `/data`.
