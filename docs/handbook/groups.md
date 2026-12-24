# Groups and templates

It is best to grant permissions through groups rather than one by one: a change to the group applies to all members
at once. There are three kinds of groups, and none replaces another.

| Kind | Where it applies | What it controls | Menu | Permission |
|---|---|---|---|---|
| **Tool group** | Panel (website) | Pages and features in the browser | **Administration → Tool groups** | `canChangePermission` |
| **IC menu group** | In the game, IC menu `te_staff` | Actions in the staff menu (heal, teleport, ban …) | **Administration → IC menu groups** | `canManageICMenuRights` |
| **FiveM group** | FiveM itself (ACE) | Commands and resources that ask for ACE permissions; the framework's primary group | **Administration → FiveM groups** | `canManageFivemRights` |

!!! tip "Rule of thumb"
    Change the group, not the permissions of individual people, except for justified exceptions. Individual
    permissions always come **on top of** the group; they never take anything away.

## Tool groups { #tool-groups data-rights="canChangePermission" }

A tool group bundles panel permissions. Each team member has **at most one** tool group; individual permissions on
the team member are added to it.

### Creating and editing a group { #tool-group-edit }

1. Open **Administration → Tool groups**. All groups are listed on the left; **+ New** creates one (name and
   colour).
2. Pick a group. Under **Basic settings** you change name and colour.
3. Tick or untick the permissions.
4. Save in the footer of the page with **Save**. The bar stays visible while scrolling and shows how many
   changes are still unsaved, name and colour included; **Discard** undoes them. The permissions apply to all members at once.

- Only an admin changes their **own** tool group.
- Permissions marked “only an admin grants” are set only by an admin; if someone else saves, they stay unchanged.
- Permissions of modules that are switched off are not shown but stay stored.
- **Delete** asks for the group name and says how many team members have the group. They lose the group's
  permissions at once; individual permissions granted to them directly stay.

### Finding a permission quickly { #find-permission }

The permissions are organised by the pages of the panel. The same view exists for the permissions of a single team
member.

- **Search:** a term such as “ban” or “garage” leaves only the matching permissions. The `/` key jumps into the
  search field.
- **All**, **Granted only**, **Changed**: shows everything, only what the group may do, or
  only what you have touched since opening the page.
- **Bar on the left:** the number of set permissions per area (e.g. 3/18); a click jumps there.
- **Collapse:** a click on a heading collapses or expands the area; **Collapse all** applies to
  all. Areas without a set permission start collapsed.
- **All on** / **All off**: sets or clears all permissions of an area.

What each permission unlocks is listed in the [permission reference](permissions.md).

### Assigning a group { #tool-group-assign }

You set a team member's tool group on their page under **Team**, tab **Permissions** (see
[Team](team.md)). Anyone signing in through a further login provider can also get the tool group from the provider's
groups ([Login providers](../login-providers.md)). Without the admin permission you cannot give yourself a group, and you
cannot grant or remove a group that contains admin-only permissions.

!!! note "Discord roles do not give a tool group"
    The team role in Discord only decides **whether** someone gets into the panel, not **what** they may do. A new
    team member has no permissions until you give them a tool group or single permissions. A tool group is only
    assigned automatically through a login provider with group mappings (owners set that up under
    **Settings → Login**).

Every change to groups and to a member's permissions is written to the audit log (**Settings → Log**, kind
**Permissions and groups**; admins only): who, when, and which permissions before and after, with the names of the
member and the group and the label of each permission. The admin permission has its own kind **Admin permission**;
blocks and the team join date are no permissions and are listed under **Team members**.

## IC menu groups { #ic-groups data-rights="canManageICMenuRights" }

An IC menu group bundles the permissions in the staff menu `te_staff` in the game. Here too each team member has at
most one group, and individual permissions are added to it. A group can also be granted for one specific character
only.

1. Open **Administration → IC menu groups**, pick a group or create one with **+ New**.
2. Under **Basic settings**: name, colour and **Duty required** (members must be
   on duty). With duty required, most permissions only work once the member goes on duty in the game.
3. Set the permissions; search, filters and the bar work as for tool groups.
4. **Save** in the footer of the page. Members who are online get the new permissions in the game at
   once.

- Without the permission **Duty** the group cannot go on duty. All permissions that depend on duty are then locked
  and removed when saving. Team chat and private messages stay usable.
- **Delete** asks for the group name; the members lose their IC permissions at once.
- Groups are assigned on the team member's page in the tab **IC menu permissions**, which also holds
  the exemption from duty for individual people ([Team](team.md)). What each IC permission does is described under
  [IC menu](ic-menu.md).

## FiveM ACE groups { #fivem-groups data-rights="canManageFivemRights" }

ACE (Access Control Entries) is FiveM's own permission system. It decides who may use certain server commands and
resources, independently of the panel and the IC menu. The panel manages the groups and sends every change to the
game server at once; you don't have to enter anything in configuration files by hand.

### Managing groups { #fivem-groups-manage }

Under **Administration → FiveM groups**:

- **+ New**: **technical name** (e.g. `admin`, cannot be changed later because ACEs depend on it), **display
  name** and optionally **inherits from**. A group takes over all ACEs of the group it inherits from, across several
  levels too; without a choice it inherits from the default group. A cycle (A inherits from B inherits from A) is
  rejected.
- **Edit**: display name, inheritance, **priority** and **default group**. If a player has several
  groups, the one with the lowest priority becomes their primary group in the framework (e.g. admin 10, support 20,
  user 99).
- **Default group:** applies to players without an assignment; all other groups inherit its ACEs. There is always
  exactly one; default groups cannot be deleted.
- **+ Add ACE**: an ACE with the value **allow** or **deny**, optionally from an
  [ACE template](#ace-templates).
- **Delete** asks for the technical name. Assigned players lose the permissions at once, child groups move
  to the default group.

### Granting groups and ACEs { #fivem-groups-assign }

You grant FiveM groups and individual ACEs in a player's file or on the team member's page in the tab **FiveM
permissions**, globally or for one specific character. Only groups you created here first are offered, and
characters only when the panel finds some in the game database. Only an admin changes your own FiveM
permissions. An overview of all grants is under **Administration → FiveM permissions** with the tabs **Groups**
and **Individual ACEs**, with search and filters, read-only.

### Panel, IC and ACE permissions compared { #comparison }

| System | Where does it apply? | What does it control? |
|---|---|---|
| Panel permissions (tool groups) | Panel in the browser | Pages and features of the panel |
| IC permissions (IC menu groups) | In the game, IC menu | Actions in the staff menu |
| ACE permissions (FiveM groups) | FiveM server | Commands, resources and everything FiveM checks via ACE |

## Several servers { #server-scope data-rights="canChangePermission canManageICMenuRights canManageFivemRights" }

If the panel runs a live and a test server, each tool, IC menu and FiveM group has a card **Applies on**:
*All servers* (the default), *Live servers only*, *Test servers only* or *Selected servers*. Tick the
servers for the last choice; a server added later is not covered until you tick it. *Selected servers* with nothing
ticked is not saved; the form shows a message instead.

On a server outside the scope the group does not count in the game:

- **Tool group**: the member is an ordinary player there, without staff menu and without ban or warn from
  the game. The panel permissions in the browser stay.
- **IC menu group**: no IC permissions and no duty requirement there; IC permissions given to the member or a
  character directly still apply.
- **FiveM group**: nobody gets the group and its ACEs there. The default group always applies on every server.

Admins and owners count everywhere. Every change is in the audit log.

## ACE templates { #ace-templates data-rights="canManageFivemRights" }

Under **Templates → ACE templates** you create frequently used ACEs once: **name**, **ACE**, **value** (allow/deny)
and optionally a **description**. When adding an ACE (to a FiveM group or a player) you pick the template under
**Template (optional)** instead of typing the ACE.

## Managing sanction templates { #sanction-templates data-rights="canCreateAndEditTemplates" }

Sanction templates are ready-made reasons for warnings, bans and notes. Well-kept templates make the whole team's
wording consistent. How to use them when sanctioning is described under [Sanctions](sanctions.md).

### Creating a template { #sanction-template-create }

1. Open **Templates → Sanction templates** and click **+ New template**.
2. **Title:** what the template is for (e.g. “RDM – first offence”).
3. **Description** (optional): a short hint for the team.
4. **Type:** where the template is offered: **Everywhere**, **User warn**, **User temp ban**,
   **User ban** or **User notes**. For a temporary ban you can preset a **duration** (days, hours, minutes); empty or
   0 means no automatic duration.
5. **Message:** the text that is inserted as the reason.
6. **Order** (smaller numbers first) and **active** (only active templates are offered).
7. **Create template**. The template is available to everyone at once.

### Editing and deleting { #sanction-template-edit }

The list can be searched by title, description and type. **Edit** opens the template. Deleting also
needs the permission `canDeleteTemplates` and asks for the template's title. Instead of deleting, you can also set a
template to inactive.

### What makes a good template { #sanction-template-tips }

- Name the rule violation clearly, without judging the person.
- Neutral, factual language.
- Refer to the section of your rules.
- Mark places for individual details, e.g. “[date of the incident]”.
