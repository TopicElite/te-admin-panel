# Integrations

Integrations connect the panel to services outside it. Each one is a [module](modules.md): it is
**off after installation**, and while it is off its pages answer 404 and its settings are hidden.

Everything is set up in the web interface under **Settings → Integrations** (administrators only):

1. Open the integration and click **Switch on**.
2. Fill in its settings and save. Secrets (passwords, tokens) are stored encrypted and never shown
   again, see [configuration](configuration.md#settings).
3. Click **Test connection**. The test only reads; it changes nothing.

Changes take effect without a restart. Every setting can also be pre-filled from the environment
(`PANEL_SETTING_<KEY>`, [configuration](configuration.md#pre-filling-settings-from-the-environment)).

## Grafana

Grafana accounts for team members, log groups with a filtered view on Loki, dashboard copies per
group, and a link to a dashboard of in-game team actions.

| Key | Default | Purpose |
|---|---|---|
| `grafana.base-url` | — | Address the panel uses for the Grafana API, ideally direct (`http://127.0.0.1:3000`) |
| `grafana.public-url` | API address | Address in links people click |
| `grafana.admin-user`, `grafana.admin-password` (secret) | — | A Grafana **server admin**. A service account token is not enough: it only covers one organisation |
| `grafana.main-org-id` | `1` | The unfiltered organisation the groups copy dashboards from |
| `grafana.loki-url` | — | Loki, target of the log filter (`http://127.0.0.1:3100`) |
| `grafana.loki-proxy-port` | `0` (off) | Port of the log filter, bound to `127.0.0.1`. Without it no log groups can be created |
| `grafana.account-linking` | off | Manage the Grafana accounts of team members (needs the helper script below) |
| `grafana.ic-actions-dashboard-url` | — | Dashboard linked on a team member's page; `?var-adminDiscordId=<id>` is appended |

### Log groups and the log filter

Grafana OSS has no permissions per label or data source. The panel therefore gives every log group
its own Grafana organisation whose only data source is Loki **through the panel's log filter**.
The filter listens on `grafana.loki-proxy-port` (127.0.0.1 only), checks a key per group, allows a
fixed list of read endpoints and writes the group's label matchers into every stream selector.
Anything it does not understand is rejected.

- Grafana must reach `127.0.0.1:<port>`, so it has to run on the same host as the panel (not in a
  separate container).
- Never use the panel's own port; the panel refuses it. If the port cannot be opened, the reason is
  shown on the log groups page and in the connection test.
- Never give a group organisation a second data source or an org admin: either bypasses the filter.

### Account linking (optional)

Grafana links Discord logins through its `user_auth` table, which the Grafana API can neither read
nor write. The panel uses a small helper script for that:
[`scripts/grafana/te-grafana-link.sh`](../scripts/grafana/te-grafana-link.sh).

1. Install it on the Grafana host: `install -o root -g root -m 0755 te-grafana-link.sh /usr/local/sbin/te-grafana-link`
   (needs `sqlite3`; it expects the database at `/var/lib/grafana/grafana.db` and Grafana's generic
   OAuth login with the Discord ID as `auth_id`).
2. Allow the panel user to run exactly this command through sudo without a password:
   `panel ALL=(root) NOPASSWD: /usr/local/sbin/te-grafana-link`
3. Switch on `grafana.account-linking` and run the connection test.

The path is fixed on purpose; a path from the settings would let any administrator run any program.
Without the script (for example in the Docker image) only this part stays off: log groups,
dashboards and the dashboard link keep working, the "Grafana" tab of team members and the member
sync of the groups are hidden.

Never enable Grafana's `oauth_allow_insecure_email_lookup`: Discord addresses are not always
verified, so a foreign Discord account could take over an existing Grafana account.

## Twitch

Live notifications for streamers in Discord and statistics per streamer.

| Key | Default | Purpose |
|---|---|---|
| `twitch.client-id` | — | Client ID of your own Twitch application ([dev.twitch.tv](https://dev.twitch.tv/console/apps)) |
| `twitch.client-secret` (secret) | — | Its client secret |
| `twitch.refresh-interval-seconds` | `120` | How often all streamers are polled (30–3600). One request covers up to 100 streamers |

The panel uses an app access token, so Twitch never hands out past viewer numbers: the statistics
are built from the panel's own polling and only exist from the day the integration was switched on.
A shorter interval gives more precise viewer averages and stream durations.

### Registering the Twitch application

The panel only reads public data (who is live, viewers, game). It needs no bot account, no chat
permissions and no login of a streamer, only an application of your own:

1. Sign in to the [Twitch developer console](https://dev.twitch.tv/console) with a Twitch account.
   Twitch requires two-factor authentication on that account.
2. **Applications → Register Your Application**:
   - **Name:** anything, but unique on Twitch (for example the name of your panel).
   - **OAuth Redirect URLs:** required by the form, not used by the panel; `http://localhost` is fine.
   - **Category:** for example *Website Integration*.
   - **Client Type:** *Confidential*.
3. **Create**, then **Manage** on the new application: copy the **Client ID**, press **New Secret**
   and copy the **Client Secret**. It is shown only once; a new secret replaces the old one.
4. In the panel: **Settings → Modules**, switch on **Twitch**; then **Settings → Integrations →
   Twitch**, enter client ID and client secret, save and use **Test connection**.

The secret is stored encrypted in the panel database ([secrets](configuration.md)) and never shown
again; to change it, enter a new one. Streamers and the Discord channel for live posts are set up on
the Twitch pages of the panel ([user guide](handbook/twitch.md)).

## Plane

[Plane](https://plane.so) (self-hosted) as issue tracker: bug reports from a Discord forum become
work items, support tickets can be handed over with a button or `/ticket plane`, `/plane todo` creates
tasks, deploy requests report their progress on linked issues, and state changes flow back to Discord.

| Key | Default | Purpose |
|---|---|---|
| `plane.base-url` | — | Address of the Plane API, ideally direct rather than through a CDN |
| `plane.public-url` | API address | Address in links people click |
| `plane.workspace-slug` | — | Workspace as it appears in the URL |
| `plane.api-token` (secret) | — | Personal access token of the account the panel acts as |
| `plane.webhook-secret` (secret) | — | Secret of the Plane webhook; without it the webhook accepts nothing |
| `plane.bug-label` | `🐞 Bug` | Label for bug reports, if it exists in the project |
| `plane.ticket-label` | `🎫 Ticket` | Label for handed-over tickets; created if missing |
| `plane.provisioning` | off | Create Plane accounts for team members automatically (see below) |
| `plane.provision-url`, `plane.provision-secret` (secret) | — | Endpoint and shared secret of the account provisioning |

### Mappings

Below the settings the page shows four tables. Projects and states are read from Plane, the tags
from the bug forum, so you pick instead of type:

- **Projects:** *Tasks* offers the project for `/plane todo` and ticket handovers,
  *Deploys* searches its issues on a deploy request and reports the deploy progress there.
- **Bug forum: tag → project.** The forum itself is chosen under Settings → Discord
  ("Bug forum (Plane)"). A post without a mapped tag is not reported.
- **States:** for each Plane state the forum tag it sets on the bug thread, whether the thread is
  archived, and the roadmap section. Empty means nothing happens.
- **Deploy feedback:** which state the panel sets when a deploy request is created, deployed, live
  after the restart, rolled back or withdrawn. Unmapped steps only add a comment.

### Webhook

In Plane, add a workspace webhook to `<panel address>/api/plane/webhook` for issue and comment
events and enter its secret as `plane.webhook-secret`. Every delivery must carry a valid
`X-Plane-Signature` (HMAC-SHA256 of the body); unsigned or wrongly signed requests are rejected,
independent of any firewall. Plane refuses webhooks to private addresses unless they are allowed
in its `WEBHOOK_ALLOWED_IPS`.

### Account provisioning (optional)

Plane's API cannot create users. With `plane.provisioning` on, the panel calls a small Discord
login add-on for Plane (`/provision`) before a report, so the reporter becomes the author of the
work item. Without it every item carries the account of the API token, and everything else works
with any Plane instance.

## Roadmap and website

Belongs to the module **Changelog & roadmap**. `/roadmap` mirrors Plane tickets with chosen labels,
"Update roadmap" edits one Discord post, and the panel can write `changelog.json` and
`roadmap.json` for a website.

| Key | Default | Purpose |
|---|---|---|
| `roadmap.areas` | — | Areas in display order, comma-separated; a ticket gets the area of the Plane module with that name |
| `roadmap.candidate-labels` | — | Plane labels that put a ticket on the roadmap, comma-separated |
| `roadmap.sent-embed-id` | `0` | Number of the sent post (Embeds → Sent embeds) that "Update roadmap" edits; 0 = none |
| `roadmap.auto-publish` | off | Rewrite the post by itself two minutes after Plane moved a published item |
| `roadmap.post-intro` | German intro line | First line of the post |
| `roadmap.post-greeting` | — | Last line; empty = greeting with the community name from Appearance |
| `website.data-dir` | — | Absolute folder for `changelog.json` and `roadmap.json`; empty = no export |

The section of a ticket and the state that counts as "live" come from the Plane mappings (see
above). The panel writes only these two file names into the website folder, atomically.

## CheaterStats

Checks players against [CheaterStats](https://cheaterstats.cc) when they connect and on demand
from the player record. Every call costs tokens from your plan.

| Key | Default | Purpose |
|---|---|---|
| `cheaterstats.api-token` (secret) | — | API token; without it nothing is checked |
| `cheaterstats.base-url` | `https://apiv2.cheaterstats.cc/v2` | Base of all endpoints |

The connection test calls `apikeystats`, which costs no tokens. What runs when, budgets, thresholds
and the automatic ban are configured under **Configuration → CheaterStats** (permission
`canEditSecurityConfig`). Rate limits and exhausted budgets fail open: a player is never kept out
because CheaterStats did not answer.
