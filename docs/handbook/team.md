# Team

The **Team** area lists everyone with access to the panel or the IC menu. Here you manage their permissions, enter your
absences and see the team's support activity and ratings.

## Team list { #team-list data-rights="canViewWebUser" }

1. In the sidebar, click **Team**.
2. The **Active** tab shows all active team members with name, Discord ID, roles and status, owners and
   admins without the team role included; **Blocked & inactive** shows blocked members and those who have left.
3. The search field filters by name and Discord ID.
4. Click a team member to open their **team profile**.

### IC-only accounts { #ic-only data-rights="canManageIcRights&canManageFivemRights" }

An IC-only account only has permissions in the IC menu, no access to the panel. Click **+ Create IC user**, enter the
**Discord ID** and click **Create**. You do not enter a name: the panel takes it from Discord.

Two things must be true first, otherwise the panel refuses and says why:

1. The player has joined the Discord server.
2. They have a **whitelist entry**. You grant it in their player file (see [Players](players.md)); the file exists
   once the panel knows the player, for example after their first visit to the server.

Then assign their IC menu and FiveM permissions in the team profile.

## The team profile { #member-profile data-rights="canViewWebUser" }

The header shows name, Discord tag and badges: **IC-Only**, **Owner**, **Admin**, **Blocked** or **Active**, plus
the team roles from Discord. Below:

| Field | Meaning |
|---|---|
| **Discord ID** | the Discord identifier |
| **Web access** | whether the account may use the panel: **Enabled** (has the team role), **Disabled** (no team role) or **Blocked** (blocked, also with the team role) |
| **Joined the team** | since when the person has been on the team |
| **Database ID** | internal number |
| **Administrator** | owner, admin or no |

**User profile** opens the same person's player file (see [Players](players.md)). Depending on the setup,
**IC actions** leads to a Grafana view of their in-game actions.

Below are tabs you only see with the matching permission: **Permissions**, **IC menu permissions**, **FiveM permissions**,
**Support activity**, **Ratings** and **Grafana**. **IC menu permissions**, **FiveM permissions** and **+ Create IC
user** only appear while the module **IC menu & FiveM permissions** is on, for owners too. On the right, **Actions taken** lists all warnings, bans and
notes this team member has issued or written.

### Grafana access { #grafana data-rights="canManageGrafana admin" }

If Grafana is connected, the **Grafana** tab lets you create an account (**Create account**, sign-in via Discord,
no password), assign organisations with a role (**Assign**), block the account or delete it (**Delete account**).
Every change is listed in the **Log** below. The panel does not manage Grafana server admins.

## Team join and admin permission { #join-date-admin data-rights="canEditWebUserProfile admin" }

- **Joined the team:** click the pencil next to the field, choose the **Join date** and click **Save**. Leaving it empty
  removes the date. You need **Edit team profiles** (`canEditWebUserProfile`).
- **Admin permission:** next to **Administrator** is **Make admin** or **Revoke**; both ask first. Only owners can
  use this button; admins see it greyed out. Owners themselves cannot be changed or blocked in the panel (see
  [Owner and permissions](../owner-and-permissions.md)).

The panel takes the Discord name and avatar from Discord automatically.

## Blocking a team member { #block data-rights="canBlockWebUser" }

A blocked team member can still sign in but only sees the "No access" page. You can lift the block at any time.
Reasons include longer inactivity, an ongoing investigation, or leaving the team.

1. Open the team profile.
2. Click **Block** and confirm the prompt. Access ends immediately; personal API tokens are revoked for good and
   the Grafana access is disabled.
3. To lift it, open the profile again and click **Unblock**.

You cannot block yourself, owners, or – without the admin permission – admins. Coordinate blocks beforehand as your
rules require.

When someone loses the team role in Discord, the panel blocks the account itself. Blocks, unblocks and changes to the
team join date are written to the audit log (**Settings → Log**, kind **Team members**; admins only), the automatic
block with "Panel (team role removed in Discord)" as the actor.

## Panel permissions { #panel-permissions data-rights="canChangePermission admin" }

Panel permissions (also called tool permissions) control which pages and functions someone may use in the panel. They
are separate from IC permissions. Which permission unlocks which page is listed in the
[permissions reference](permissions.md).

**Through a tool group (recommended):**

1. Open the **Permissions** tab in the team profile.
2. Under **Tool group**, choose a group and click **Set group**.

Permissions from the group carry a **G** and cannot be unticked here. You manage tool groups themselves under
[Groups](groups.md).

**Individual permissions:**

1. The permissions are organised by the panel's pages. Find a permission with the search field, or show only part of them
   with **Granted only** or **Changed**.
2. Tick or untick the boxes.
3. Click **Save permissions** at the bottom (**Discard** resets everything).

The new permissions apply from the next page the member opens. In effect, a person has the permissions of their tool group
**and** their individual permissions. Owners and admins hold every permission whatever the boxes say; the counter
above the list then reads **All … permissions (owner)** or **(admin)**.

Under **Embed Builder – allowed channels** you decide which Discord channels the member may post to via the embed
builder (**Save channels**).

!!! warning "Limits"
    Without the admin permission you can only grant permissions you have yourself, and you can change neither your own permissions
    or tool group nor those of an admin. Permissions marked as "only an admin grants" are granted only by an admin –
    not through a tool group either.

## IC menu permissions { #ic-rights data-rights="canManageIcRights admin" }

IC permissions control what a team member may do in the `te_staff` IC menu in the game, such as healing, teleporting or
using server tools (see [IC menu](ic-menu.md)). They apply globally or only to one character.

1. Open the **IC menu permissions** tab. At the top, choose **Global** or a character.
2. Under **Permission group**, choose an IC group and click **Set group**. A group with **duty required** needs
   the member to be in duty mode before its permissions take effect.
3. Add individual permissions if needed. Permissions from the group are greyed out; individual permissions apply on top.
4. Click **Save IC permissions** or **Save character IC permissions**.

If a global group is already set, no additional group can be chosen for a character. Revoked permissions take effect
immediately, even in a running game. Only an admin changes their own IC permissions. You manage IC groups under
[Groups](groups.md).

## FiveM permissions { #fivem-rights data-rights="canManageFivemRights admin" }

In the **FiveM permissions** tab you assign FiveM groups (**+ Group**) and individual ACEs (**+ ACE**) to the member,
globally or per character. The same view exists in the **Permissions** tab of the player file. Only an admin changes
their own FiveM permissions.

- **+ Group** only offers groups that exist: create them first under **Administration → FiveM groups** (see
  [Groups](groups.md#fivem-groups)). An empty list means there are none yet.
- Someone without a group inherits the ACEs of the **default group**; an assigned group inherits them as well.
- Choosing a character is only possible when the panel finds characters of the member in the game database (see
  [Players](players.md#fivem-account)). Without characters you grant globally only.

## My absence { #absence }

You enter your absences in a calendar, as a period with times or as whole days. The same calendar shows the
absences of the rest of the team.

1. At the bottom of the sidebar, click your name, then **Absence**.
2. Click **+ Add absence** or click a day in the calendar.
3. Choose **Start** and **End**. For whole days, turn on **All day**; the times are then dropped.
4. Enter a **Reason**, such as "Holiday", and click **Save**.

Click one of your own entries to change it or **Delete** it; an entry deleted by mistake can be restored from the
message that follows. You can only view other people's entries.

!!! tip
    Enter absences early and give a short reason. It appears as a tooltip in the support overview.

## Support activity { #support-activity data-rights="canViewSupportActivity admin" }

Support activity shows how active each team member was in support. The panel records all values automatically.

1. In the sidebar, click **Activity → Support**.
2. At the top, choose **Week** or **Month**, then the period.
3. Sort with the column headers; **Adjust filter** hides individual members.

### What is counted { #metrics }

| Column | What | Source |
|---|---|---|
| **Joined team** | since when on the team | team profile |
| **IC hours** | playtime on the server | connecting and disconnecting in the game |
| **Voice support** | voice support sessions | support voice channels in Discord |
| **Ø stars** | average rating, number in brackets | only with the permission for ratings |
| **Ticket msgs** | messages in ticket channels | Discord |
| **Immigration duty** / **Duty (count)** | time and number of sessions on immigration duty | immigration script |
| **Players admitted** | how many players the member let in | immigration script |
| **Duty mode** / **Duty mode (count)** | time and number of sessions in duty mode | duty switch in the IC menu |
| **Last connection** | last visit to the server | game server |

Immigration duty and duty mode are separate times; duty mode does not count as immigration duty. A `~` next to the
ticket messages means the value for an older period is estimated from weekly totals.

If the panel is briefly unreachable (update, restart), the game server remembers duty on/off, immigration duty and
every immigration and delivers them later with the real time.

### Absence in the overview { #absence-dots }

In the week view every day has a dot. A **red dot** marks an entered absence; hover over it to see the reason. In
the month view a column counts the days of absence.

!!! note "Start of the week"
    A week starts on Monday at 00:00 (system time zone of the panel). Open immigration duty and duty mode sessions are
    closed then; anyone still on duty gets a new one automatically a few minutes later. You see both live on the
    dashboard: **Team members on duty** and **Immigration officers on duty**.

## Support tab and remarks { #support-remarks data-rights="canEditSupportActivity admin" }

In the team profile, the **Support activity** tab shows one week's values as tiles, plus the availability per day.
Choose the week at the top.

Under **Remarks** you record a note about that week and click **Save**. The counted values themselves cannot be
changed; they always come from the raw data.

## Support ratings { #ratings data-rights="canViewSupportRatings" }

After a voice support session or a closed ticket, players can rate the support with 1 to 5 stars and write a short
review. The ratings appear only in the panel.

### How it works for the player { #rating-flow }

1. When the player leaves the support channel, the bot creates a private thread only they can see. Requirement: at
   least one team member was in the channel.
2. The player gives 1 to 5 stars; they count immediately. A short form then opens: stars, whether the problem was
   solved (yes/partly/no), keywords such as "friendly" or "long wait" and an optional review. Anyone who closes the
   form can reopen it with the details button or finish with stars only. Choosing not to rate deletes the thread
   immediately.
3. The thread stays open for 3 days (setting `support-ratings.deadline-hours`). Players who have not rated yet are
   reminded after 1 day, after 2 days and 12 hours before it expires (a third, two thirds and five sixths of the time). After that the thread is deleted.

### Ratings for tickets { #ticket-ratings }

Whether a ticket category triggers ratings is set per category in the ticket configuration:

- **Personal:** the rating counts for the team member the ticket is assigned to. Claiming is not required: the first
  team member to write in an unassigned ticket gets it. Handovers work as before via claim or transfer.
- **Team:** for categories where several people work together. The rating counts for the category, not for a
  personal average.
- **Off:** no rating.

The ticket's creator and added players can rate, but team members cannot. Tickets closed automatically and tickets
without a reply from the team do not trigger a rating.

### Where to find the ratings { #rating-views }

| Place | What you see |
|---|---|
| **Activity → Ratings** | all ratings with filters for team member, type (voice/ticket), stars, period and review, plus average, response rate, share of "problem solved" and the most frequent keywords |
| **Team → member → Ratings** | the member's average, count and distribution, and the 20 most recent ratings |
| **Activity → Support** | column **Ø stars** for the selected week or month |

If several team members were in the support channel, the rating counts for all of them. It counts towards the week
the support took place in, not the week it was submitted.

### Deleting ratings { #delete-ratings data-rights="canDeleteSupportRatings" }

**Delete** removes a rating from all lists and averages. This cannot be undone in the panel; who deleted it is
recorded.
