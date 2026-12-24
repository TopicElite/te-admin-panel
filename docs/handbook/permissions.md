# Permissions reference

This page lists every permission in full: the **panel permissions** (tool permissions) and the
**IC permissions** for the in-game IC menu. It is meant for everyone who grants permissions or
maintains groups.

The panel shows the permission labels in German for now; the labels below are translations.

## How permissions add up { #about }

| | Panel permissions | IC permissions |
|---|---|---|
| Control | what someone may see and do in the panel in the browser | what someone may do in the [IC menu](ic-menu.md) in the game |
| Granted through | the team member's own permissions **and** their tool group | the team member's IC group **and** their own IC permissions |
| In effect | every permission set in the tool group **or** on the member | every permission set in the IC group **or** on the member |

The two systems are independent of each other. A member's own permissions are added to the group's;
what the group grants cannot be taken away from an individual member.

- **Permissions belong to the individual member:** every team member has at most one tool group and one IC
  group, plus single permissions. You set them on their page under **Team** (tabs **Permissions** and
  **IC menu permissions**, see [Team](team.md)); you maintain the groups themselves under [Groups](groups.md).
- **Discord roles grant no permissions:** the team role in Discord only lets someone into the panel. A new member
  has no permissions until you give them a group or single permissions. A tool group is only assigned
  automatically through a [login provider](../login-providers.md) with group mappings (owners:
  **Settings → Login**).
- **Audit log:** every change of permissions (creating, renaming and deleting groups and their permissions; a
  member's groups and single permissions, also per character; FiveM groups and ACEs) is listed under
  **Settings → Log**, kind **Permissions and groups**, with who, when, and the changed permissions before and after.
- **Administrators** automatically have all panel permissions and see every page. Administrator is not
  a permission in the lists below but a separate flag that only an **owner** grants; owners are always
  administrators (see [Administration](administration.md) and
  [Owner and permissions](../owner-and-permissions.md)).
- **"Only an admin grants":** some permissions can only be granted or removed by an administrator,
  including through tool groups. They are marked below.
- **Disabled modules:** permissions of a disabled module no longer appear on the permission pages. If a
  permission belongs to several modules, it stays visible as long as one of them is on. Values you set
  are kept and apply again as soon as the module is on (see [Modules](../modules.md)).

## Panel permissions { #panel-rights data-rights="canChangePermission admin" }

Structured like the permission pages (team member → panel permissions, and tool groups). The label is
the text the panel shows next to the checkbox.

### Users { #rights-users }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Record | `canViewUser` | View users | view the player list and user records, including stored CheaterStats results |
| Sanctions | `canWarn` | Warn | issue a warning |
| Sanctions | `canTempBan` | Ban temporarily | issue a time-limited ban |
| Sanctions | `canBan` | Ban permanently | issue a permanent ban |
| Sanctions | `canRevokeWarn` | Revoke warnings | withdraw a warning |
| Sanctions | `canRevokeTempBan` | Lift temporary bans | lift a time-limited ban |
| Sanctions | `canRevokeBan` | Lift permanent bans | lift a permanent ban |
| Sanctions | `canMassRevokeBan` | Mass unban | lift anti-cheat, security and txAdmin bans in bulk; only works together with `canRevokeBan` |
| Import | `canImportData` | Import data (txAdmin, Discord, anti-cheat, files; only admins grant) | bring in players and sanctions from other sources and undo imports; only an admin grants |
| Discord sanctions | `canDiscordTimeout` | Give Discord timeouts | mute a member on the Discord server |
| Discord sanctions | `canRevokeDiscordTimeout` | Lift Discord timeouts | end a timeout early |
| Discord sanctions | `canDiscordBan` | Ban on Discord | ban from the Discord server |
| Discord sanctions | `canRevokeDiscordBan` | Unban on Discord | lift a Discord ban |
| Notes | `canCreateUserNotes` | Create notes | add notes to the user record |
| Notes | `canEditUserNotes` | Edit notes | change existing notes |
| Notes | `canDeleteUserNotes` | Delete notes | remove notes |
| Notes | `canViewAndCreateAnalyzeNotes` | View/create analysis notes | see and add analysis notes |
| Notes | `canEditAnalyzeNotes` | Edit analysis notes | change analysis notes |
| Notes | `canDeleteAnalyzeNotes` | Delete analysis notes | remove analysis notes |
| Observation | `canChangeObservation` | Set observation | put a player under observation and take them off again |
| Observation | `canChangeObservationAnalyse` | Set analysis observation | set and remove analysis observation |

### FiveM data { #rights-fivem-data }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Characters | `canViewFiveMCharacterDetails` | View character details | view characters and vehicles |
| Characters | `canChangeNameForFiveMCharacter` | Change character name | change a character's first and last name |
| Characters | `canChangeBirthdateForFiveMCharacter` | Change date of birth | change a character's date of birth |
| Characters | `canChangeLicenseForFiveMCharacter` | Change licence | change a character's licenses |
| Characters | `canChangeJobForFiveMCharacter` | Change job / second job | change a character's job and employments |
| Characters | `canChangePhoneNumberForFiveMCharacter` | Change phone number / remove phone | change a character's number or remove their phone with all related data, with a backup |
| Characters | `canRemoveItemForFiveMCharacter` | Remove items (character & vehicle) | remove items from a character's or vehicle's inventory |
| Characters | `canGiveBundleToFiveMCharacter` | Give bundles to characters (refund) | give a bundle of items as a refund, instantly when online, into the saved inventory when offline; a reason is required and logged |
| Characters | `canManageCharSlots` | Manage character slots | change a player's number of character slots |
| Characters | `canDeleteFiveMCharacter` | Delete characters | delete a character with all data (with a backup) and reassign their stored vehicles |
| Characters | `canKickFiveMPlayer` | Kick players | disconnect a player from the FiveM server from the panel |
| Characters | `canTriggerAnticheatMedia` | Anti-cheat screenshot/video | trigger a screenshot or video through the anti-cheat |
| Vehicles | `canStoreFiveMVehicle` | Store vehicles in garage | put a player's vehicle into the garage |
| Vehicles | `canChangePlateForFiveMVehicle` | Change licence plates | change the plate of a stored vehicle, in every place it appears in the game database (preview, backup) |
| Vehicles | `canDeleteFiveMVehicle` | Delete vehicles | delete a vehicle for good, together with the entries tied to its plate (preview, places you can deselect, backup) |
| Stashes | `canViewFiveMStashes` | View stashes (ox_inventory) | search and view stashes, personal ones as well as faction and company stashes; also the **Stashes** section on a character |
| Stashes | `canRemoveItemFromFiveMStash` | Remove items from stashes | remove items from a stash, live in the game when it is loaded, otherwise in the database |
| Phone apps | `canViewFiveMPhoneApps` | View phone apps (LB-Phone) | see a character's contacts, messages, social accounts, wallet and photos; shows private chats |
| Phone apps | `canEditFiveMPhoneApps` | Edit phone apps | change the same data, only while the character is offline, each change with a backup and a note in the record |
| Live map | `canViewLiveMap` | View LiveMap | view the map with player positions |

### FiveM config { #rights-fivem-config }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Items, shops, crafting | `canManageItems` | Manage items | maintain items in the panel |
| Items, shops, crafting | `canManageShops` | Manage shops | maintain shops and buyback |
| Items, shops, crafting | `canManageCrafting` | Manage crafting | maintain categories, recipes and workbenches |
| Items, shops, crafting | `canEditItemRawLua` | Edit raw Lua (items, shops, buyers, script modules) | see and change raw Lua; it runs unchecked on the server. Without this permission an existing value is kept when saving |

### txAdmin { #rights-txadmin }

Every txAdmin permission exists twice, once per kind of server: `…Test` for test servers, `…Live` for
live servers. The label is the same for both.

| Permission (test · live) | Label | Explanation |
|---|---|---|
| `canControlTxAdminTest` · `canControlTxAdminLive` | Start, stop, restart the server (txAdmin page) | control the server on the txAdmin page (not the restart button of the inventory pages, `canRestartTestServer`); stop and restart ask you to type the server name |
| `canManageTxAdminScheduleTest` · `canManageTxAdminScheduleLive` | Change the restart schedule | skip the next scheduled restart, set a one-off restart |
| `canViewTxAdminResourcesTest` · `canViewTxAdminResourcesLive` | View resources | resource list with status |
| `canManageTxAdminResourcesTest` | Control resources | start, stop, restart resources; **test servers only**, includes viewing |
| `canViewTxAdminConsoleTest` · `canViewTxAdminConsoleLive` | Watch the live console | follow the server console live |
| `canUseTxAdminConsoleTest` · `canUseTxAdminConsoleLive` | Enter console commands | commands run on the server without confirmation, each one is logged; includes following |
| `canViewTxAdminLogsTest` · `canViewTxAdminLogsLive` | View logs & panel log | server log, txAdmin actions, system log and panel log |
| `canManageTxAdminConfigsTest` · `canManageTxAdminConfigsLive` | Configs: all files, create, grant access (only admins grant) | see and edit every `.cfg` of the server (including secrets), create new ones, grant access per file; without this permission only the files shared with you; only an admin grants |
| `canUpdateResourcesTest` · `canUpdateResourcesLive` | Update te resources (only admins grant) · Take te resource updates to live (only admins grant) | the **Updates** page: update a te resource on a test server from the official release with backup and way back, then take the tested update to live; restarting a resource right away also needs *Control resources*; only an admin grants |
| `canManageMaintenance` | Manage maintenance mode (this panel's server) | **Maintenance mode** tab on the main server: switch on and off, texts, exemptions; needs no other txAdmin permission |

### Activity { #rights-activity }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| FiveM & users | `canViewFiveMPlayerActivity` | View player activity | players' connections to the FiveM server |
| FiveM & users | `canViewUserSanctionsActivity` | View sanction activity | all sanctions over time |
| Support | `canViewSupportActivity` | View support activity | weekly and monthly view of support activity |
| Support | `canEditSupportActivity` | Edit support activity | change support activity entries |
| Support | `canViewSupportRatings` | View support ratings | view ratings, also on the team member and as an average in the support activity |
| Support | `canDeleteSupportRatings` | Delete support ratings | delete ratings; requires viewing |
| Tickets & immigration | `canViewTicketTranscripts` | View ticket overview & transcripts | ticket list and transcripts of closed tickets |
| Tickets & immigration | `canViewTickets` | View ticket page (form, Plane) | a ticket's page with form answers and assignees; only tickets from categories whose role you have |
| Tickets & immigration | `canViewIngameReports` | View in-game reports (with screenshots) | reports from `/report` with player list and screenshots |
| Tickets & immigration | `canBlockReports` | Issue report bans | set and lift a player's report ban |
| Tickets & immigration | `canWhitelist` | Grant whitelist | **Immigration** page: let waiting players in |
| Tickets & immigration | `canRevokeWhitelist` | Revoke whitelist | revoke a granted whitelist in the player record, with a reason (see [Players](players.md#whitelist)) |

### Team { #rights-team }

| Permission | Label | Explanation |
|---|---|---|
| `canViewWebUser` | View team | view team members and their profiles |
| `canEditWebUserProfile` | Edit team profiles | change a member's profile (such as the join date); only an admin grants |
| `canBlockWebUser` | Block team members | block and unblock a team member |
| `canManageIcRights` | Manage IC permissions | set a member's IC group and own IC permissions; only an admin grants |
| `canChangePermission` | Manage permissions & groups | manage members' panel permissions and tool groups; only an admin grants |
| `canManageGrafana` | Manage Grafana accounts (only admins grant) | **Grafana** tab on the member (access, organizations, block, delete) and the Grafana groups; only an admin grants |

### Factions { #rights-factions }

| Permission | Label | Explanation |
|---|---|---|
| `canViewFactions` | View factions | view factions, members, warns, alliances and documentation |
| `canManageFactions` | Manage factions | create and change factions, trial phase, disbanding, warns, alliances and announcements |

### Templates & embeds { #rights-templates }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Sanction templates | `canCreateAndEditTemplates` | Create/edit templates | create and change sanction templates |
| Sanction templates | `canDeleteTemplates` | Delete templates | delete sanction templates |
| Embeds | `canUseEmbedBuilder` | Use the embed builder | build messages with the embed builder and send them to permitted channels |
| Embeds | `canManageEmbedTemplates` | Manage embed templates | maintain templates for the embed builder |
| Embeds | `canManageEmbedPermissions` | Manage embed channel permissions | decide who may send to which channels |

### Twitch { #rights-twitch }

| Permission | Label | Explanation |
|---|---|---|
| `canManageTwitchStreamers` | Manage streamers | add, pause and delete streamers, note, creator tier and Discord link |
| `canManageTwitchConfig` | Twitch configuration | settings of the live notification (channel, ping role, text, title filter) |

### Deploy & server { #rights-deploy }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Deploy | `canCreateDeployRequest` | Create deploy requests | create deploy requests; view the roadmap |
| Deploy | `canManageDeployRequests` | Manage deploy requests & send changelog | edit and complete requests, maintain and send changelog lines |
| Deploy | `canTransferDeployRequestsTest` · `canTransferDeployRequestsLive` | Transfer deploy requests to the test server / live server | transfer, roll back and tick off requests, depending on the kind of target server; also needs `canManageDeployRequests` |
| Deploy | `canUseApiTokens` | Create personal API tokens (only admins grant) | create your own API tokens; a token can never do more than its owner, and approving or anything on live servers never works by token (see [API tokens](api-tokens.md)); only an admin grants |
| Server | `canRestartTestServer` | Restart the working server (button in items, shops, buyback, crafting) | only the button that restarts the working server (or one resource) on the items, shops, buyback and crafting pages; starting, stopping and restarting on the txAdmin page is a right of its own (`canControlTxAdminTest`) |

### Security { #rights-security }

| Permission | Label | Explanation |
|---|---|---|
| `canViewSecurityConfig` | View security configuration | view **Configuration → Security** and **CheaterStats** (with errors and usage) without changing anything |
| `canEditSecurityConfig` | Edit security configuration | also change these pages: save the configuration, acknowledge errors, refresh usage |
| `canViewSecurityWhitelist` | View security whitelist | view the security whitelist and the CheaterStats overview |
| `canEditSecurityWhitelist` | Edit security whitelist | change security whitelist entries |
| `canRunCheaterStatsChecks` | Run CheaterStats checks (costs tokens) | trigger a check in the user record; every request costs tokens. Anyone with `canViewUser` sees the results |

### Administration { #rights-administration }

| Permission | Label | Explanation |
|---|---|---|
| `canManageFivemRights` | Manage FiveM permissions | FiveM groups, FiveM permissions and ACE templates; only an admin grants |
| `canManageICMenuRights` | Manage IC menu groups | create and change IC groups; only an admin grants |
| `canManageTicketConfig` | Manage ticket configuration | ticket categories and form fields |
| `canManageQuickLinks` | Manage quick links | links on the dashboard, global or per tool group |
| `canManageDiscordCommunity` | Manage Discord community (welcome, verification, role panels) | set up welcome, farewell, auto roles, verification and role assignment and send these messages |
| `canManageDiscordLogs` | Manage Discord logs | events, log channels, exceptions and retention; a separate permission because contents of deleted messages end up there too |

## IC permissions { #ic-rights data-rights="canManageICMenuRights canManageIcRights admin" }

Structured like the IC permission views (IC groups and a member's IC permissions). What the actions in
the game do in detail is in the [IC menu](ic-menu.md).

!!! warning "Nothing works without duty"
    Without `canDuty` a member cannot go on duty. In an IC group that requires duty, no IC permission
    then takes effect. The permission pages therefore grey out duty-bound checkboxes and remove them
    on saving as soon as `canDuty` is missing. Only the team chat (`canHighTeamChat`, `canTeamChat`,
    `canGuideChat`) and private messages (`canSendpm`) remain usable off duty.

IC permissions can also be granted for a single character of a member; they only apply while that
character is logged in.

### Duty { #ic-duty }

| Permission | Label | Explanation |
|---|---|---|
| `canDuty` | Duty (go on/off duty) | duty switch in the IC menu |
| `dutyExempt` | Duty exemption (permissions also off duty) | lifts the group's duty requirement for this member; only on the member, not in groups |

### Players { #ic-players }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Help | `canRevive` | Revive | revive players (also yourself in the Quick Menu) |
| Help | `canHeal` | Heal | heal players (also yourself in the Quick Menu) |
| Help | `canArmor` | Give armour | give the selected player full body armor |
| Help | `canGastank` | Refuel | fill the tank of a player's vehicle and of your own vehicle |
| Move & observe | `canGoto` | Teleport to player | teleport to the player |
| Move & observe | `canBring` | Bring player | bring the player to you and send them back |
| Move & observe | `canFreeze` | Freeze / unfreeze | freeze and release players |
| Move & observe | `canSpectate` | Spectate | watch a player while invisible |
| Move & observe | `canSetdimension` | Set dimension | move a player to another dimension or back to 0; also shows the current dimension |
| Move & observe | `canKill` | Kill | kill a player |
| Troll | `canTrollvisual` | Visual (screen effects) | screen effects, only visible to the target |
| Troll | `canTrollphysical` | Physical (slap, vehicle kick and more) | slap, stumble, vehicle kick and similar forces; also the **Troll** entry in the Quick Menu |
| Troll | `canTrollcontrol` | Controls (movement, steering, weapon) | disrupt the target's movement, steering and weapon |
| Sanctions | `canKick` | Kick | kick a player from the server |
| Sanctions | `canWarn` | Warn | warn a player |
| Sanctions | `canBan` | Ban | ban a player |
| Contact | `canSendpm` | Send private message | private message to a player; works off duty too |
| Contact | `canMarkplayer` | Mark player | put a marker on a player |
| Inventory & money | `canOpeninventory` | Show inventory | open a player's inventory or view it in the panel |
| Inventory & money | `canClearinventory` | Clear inventory | remove all of a player's items |
| Inventory & money | `canGiveitem` | Give item | give items to players or yourself, including the **Items** area with multiple recipients and bundles |
| Inventory & money | `canDeleteitem` | Delete item | remove items from a player's inventory |
| Inventory & money | `canChangemoney` | Change money | change a player's cash, bank and black money |
| Character | `canChangejob` | Change job (also faction lock) | set a job, set and lift a faction ban |
| Character | `canClothing` | Open clothing | open the player's clothing menu for them |
| Character | `canGiveped` | Set ped | change a player's character model |

### Vehicles { #ic-vehicles }

| Permission | Label | Explanation |
|---|---|---|
| `canGivevehicle` | Spawn vehicle (temporary) | vehicle spawner, temporary vehicle for players, full tuning and color on your own vehicle |
| `canGivevehicledb` | Permanent vehicle (DB) | add a vehicle permanently to a player's garage |
| `canDeletevehicle` | Delete vehicle | remove a vehicle from the world (spawner, Quick Menu) |
| `canDeletevehicledb` | Delete DB vehicle | button **Delete** in the player's **Vehicles** tab: delete a vehicle permanently from the database |
| `canRepairvehicle` | Repair vehicle | repair a player's vehicle or your own |
| `canStorevehicle` | Store vehicle | put a player's vehicle into the garage |
| `canVehicleteleport` | Teleport to vehicle | in a player's **Vehicles** tab, teleport to a vehicle that is out of the garage |

### Own player { #ic-self }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Game mode | `canNoclip` | Noclip | switch NoClip on |
| Game mode | `canGodmode` | Godmode | become invulnerable |
| Game mode | `canInvisible` | Invisible | become invisible |
| Game mode | `canSuperjump` | Super jump | switch super jump on |
| Quick Menu | `canTeleport` | Teleport (waypoint/coordinates) | teleport yourself to the waypoint, to coordinates or back |
| Quick Menu | `canPlayerids` | Show player IDs | show name tags above heads |

### Server { #ic-server }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Mass tools | `canReviveall` | Revive all | revive all unconscious players, server-wide or within a radius |
| Mass tools | `canHealall` | Heal all | heal all players, server-wide or within a radius |
| Mass tools | `canArmorall` | Give everyone armour | give all players body armor, server-wide or within a radius |
| Mass tools | `canGastankall` | Refuel all | fill the tank of all vehicles |
| Mass tools | `canCleararea` | Clear area | remove objects within a radius |
| Mass tools | `canClearvehicles` | Remove vehicles | remove unattended vehicles within a radius |
| Mass tools | `canKickall` | Kick all | disconnect all players from the server |
| Announcements | `canAnnouncement` | Send announcement | message to all players or to one job |

### Team chat { #ic-team-chat }

| Permission | Label | Explanation |
|---|---|---|
| `canHighTeamChat` | High team chat | **High Team** tab in the team chat |
| `canTeamChat` | Team chat | **Team Chat** tab |
| `canGuideChat` | Guide chat | **Guide Chat** tab |

### Dev tools { #ic-dev-tools }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Tools | `canShowcoords` | Show coordinates | your own position permanently in the HUD |
| Tools | `canDevlaser` | Dev laser | dev laser and prop editor |
| Tools | `canCopyvector` | Copy vector | copy the position as Vector3 or Vector4 |
| Tools | `canCopyheading` | Copy heading | copy the facing direction |
| Editors | `canEditjobs` | Job creator | **Jobs** in the bottom bar: the job editor of `te_jobs` inside the menu, for jobs, grades, settings and locations in the game, effective immediately; deleting needs its ACE or the panel |
| Editors | `canEditworld` | World: blips, NPCs, elevators | **World** in the bottom bar: editor for blips, NPCs and elevators inside the menu, effective immediately; deleting needs the server right `command.world` or the panel |

## Which permission unlocks which page? { #pages data-rights="admin canChangePermission" }

The menu entries only appear with the permission named; administrators see all of them. "or" means one
of the permissions is enough. If a page belongs to a disabled module, it is missing for everyone.

| Page (menu path) | Path | Permission |
|---|---|---|
| **Dashboard** | `/dashboard` | all team members |
| **Manual**, **Changelog** | `/docs`, `/changelog` | all team members |
| **Users** (list and record) | `/users`, `/user/…` | `canViewUser` |
| **Team** | `/webusers`, `/webuser/…` | `canViewWebUser` |
| **Mass unban** | `/bans/mass-unban` | `canMassRevokeBan` and `canRevokeBan` |
| **Factions** | `/factions` | `canViewFactions` or `canManageFactions` |
| **Templates → Sanction templates** | `/templates/sanctions` | `canCreateAndEditTemplates` |
| **Templates → ACE templates** | `/templates/ace-permissions` | `canManageFivemRights` |
| **Templates → Embed templates** | `/templates/embed` | `canManageEmbedTemplates` |
| **FiveM data → Characters** | `/fivem/characters` | `canViewFiveMCharacterDetails` |
| A character's phone apps | `/fivem/character/…/phone` | `canViewFiveMCharacterDetails` and `canViewFiveMPhoneApps` |
| **FiveM data → Vehicles** | `/fivem/vehicles` | `canViewFiveMCharacterDetails` |
| **FiveM data → Stashes** | `/fivem/stash` | `canViewFiveMStashes` |
| **FiveM config → Items** | `/fivem/items` | `canManageItems` |
| **FiveM config → Shops**, **Buyback** | `/fivem/shops`, `/fivem/sellshops` | `canManageShops` |
| **FiveM config → Crafting** | `/fivem/crafting` | `canManageCrafting` |
| **txAdmin** | `/fivem/txadmin` | one of the txAdmin permissions (test or live), `canManageMaintenance`, or a config file shared with your tool group or Discord role |
| **Activity → FiveM** | `/activity/fivem/player` | `canViewFiveMPlayerActivity` |
| **Activity → Users** | `/activity/user` | `canViewUserSanctionsActivity` |
| **Activity → Support** | `/activity/support` | `canViewSupportActivity` |
| **Activity → Ratings** | `/activity/ratings` | `canViewSupportRatings` |
| **Activity → Tickets** | `/activity/tickets` | `canViewTicketTranscripts` |
| A ticket's page | `/tickets/<number>` | `canViewTickets` and the role of the ticket category |
| **Activity → Reports** | `/activity/reports` | `canViewIngameReports` or `canBlockReports` |
| **Activity → CheaterStats** | `/activity/cheaterstats` | `canViewSecurityWhitelist` |
| **Activity → Immigration** | `/immigration` | `canWhitelist` |
| **Deploy**, **Roadmap** | `/deploy`, `/roadmap` | `canCreateDeployRequest` or `canManageDeployRequests` |
| **Live map** | `/livemap` | `canViewLiveMap` |
| **Embeds → Embed builder** | `/embed` | `canUseEmbedBuilder` or `canManageEmbedPermissions` |
| **Embeds → Sent embeds** | `/embed/sent` | `canUseEmbedBuilder`, `canManageEmbedPermissions` or `canManageDeployRequests` |
| **Twitch** | `/twitch` | `canManageTwitchStreamers` or `canManageTwitchConfig`; script modules can add their own permission (creator codes) |
| **Administration → Tool groups** | `/admin/tool-groups` | `canChangePermission` |
| **Administration → Queue priorities** | `/admin/queue-rankings` | administrator |
| **Administration → Quick links** | `/admin/quicklinks` | `canManageQuickLinks` |
| **Administration → API tokens** | `/admin/api-tokens` | administrator |
| **Administration → Grafana groups** | `/admin/grafana-groups` | `canManageGrafana` |
| **Administration → Security whitelist** | `/admin/security/whitelist` | `canViewSecurityWhitelist` |
| **Administration → IC menu groups** | `/admin/ic-groups` | `canManageICMenuRights` |
| **Administration → FiveM groups**, **FiveM permissions** | `/admin/fivem-groups`, `/admin/fivem-rights` | `canManageFivemRights` |
| **Administration → Ticket configuration** | `/admin/ticket-config` | `canManageTicketConfig` |
| **Administration → Discord community** | `/admin/discord/community/…` | `canManageDiscordCommunity` |
| **Administration → Discord logs** | `/admin/discord/logs` | `canManageDiscordLogs` |
| **Administration → Import** | `/import` | `canImportData` |
| **Configuration → Security**, **CheaterStats** | `/admin/config/security`, `/admin/config/cheaterstats` | `canViewSecurityConfig` or `canEditSecurityConfig` (changing: only `canEditSecurityConfig`) |
| **Grafana** tab on a team member | `/webuser/…/view` | `canManageGrafana` |
| Profile → **API tokens** | `/profile/api-tokens` | `canUseApiTokens` |
| **Settings** (with modules and log) | `/settings` | administrator |
| Programming interface | `/api/v1/…` | personal API token, with the matching scope for each call (see [API tokens](api-tokens.md)) |
