# Players

The player list contains every player the panel knows: everyone who joined the Discord server or connected to
the game server. Discord bots are not added; the panel's own bot (author of automatic sanctions) and bots from
older versions appear with the badge **Bot**. Each player has a **player file** with identifiers, characters, notes and sanctions.

## Player list { #player-list }

1. In the sidebar, click **Users**.
2. The table shows name, Discord ID, Discord tag, FiveM status, tags, **First join**, **Last join** (empty for imported players until they join the server again) and
   **Playtime**. Click a column header to sort; the panel remembers your sorting.
3. Type into the search field. It searches name, Discord ID, FiveM name, license and Steam ID; the list updates
   as you type, no `Enter` needed.
4. Narrow the list with the filters if needed: **Streamer**, **Donator**, **Online**, **Observation** and –
   with the permission for analysis observations – **Analysis**.
5. Click **View** next to a player to open the player file.

### FiveM search { #fivem-search }

To find a player by their character, click **FiveM search**. Fill in at least one of **First name**,
**Last name**, **Job** or **Gang**; all filled-in fields must match. While the filter is active, a notice above
the list shows the characters found. **Remove filter** clears it.

The FiveM search reads the characters from the game database, but the list only shows players the panel
already knows. If it finds characters and the list stays at **Users: 0**, those characters belong to players
who have not joined the Discord or the game server since the panel runs, and were not imported either. They
appear after their next join; an administrator brings older records in through the import. Without a player
there is no way from the character profile to a player file either.

## The player file { #player-file }

### Header and key facts { #header }

The top of the file shows name, Discord tag and badges: **Owner**, **Admin** or **Team** if the player belongs to
the team, **Observation**, roles such as Streamer, and the current Discord status (for example "Discord timeout
until …", "Banned on Discord" or "Not on the Discord"). This status comes live from Discord.

A yellow warning triangle next to the name means **Multiple IDs detected**, a red one **IDs shared with other
users**: other accounts use the same identifiers. Click it to see the details and links to the other accounts.

Below are the Discord ID, **Joined Discord** and **Left Discord**, the database ID and – once the player has been
on the server – **First join** and **Playtime**. If the player is also a team member, **Team profile** leads to
their team entry (see [Team](team.md)).

The action buttons sit on the right of the header. You only see those you have a permission for: **Observation**,
**Note**, **Warn**, **Temp. ban**, **Ban**, **Discord timeout** and **Discord ban**. How to sanction is described
under [Sanctions](sanctions.md).

### Tabs of the file { #tabs }

| Tab | Content |
|---|---|
| **Characters** | All characters with job, gang, last login, online and immigration status; **Details ›** opens the character (see [Characters](characters.md)) |
| **IDs** | FiveM names and all identifiers: licenses, Steam, Xbox Live, FiveM, hardware IDs |
| **Security** | Discord account age, security whitelist and CheaterStats entries (see [Security and CheaterStats](players.md#security)) |
| **Anticheat** | Screenshots and videos from the anticheat (see [Screenshots and videos](players.md#anticheat-media)) |
| **Permissions** | The player's FiveM groups and individual ACEs, global or per character |
| **Tickets** | All of the player's Discord tickets with category, status and date; for deleted tickets the transcript, if you may see it |
| **Reports** | In-game reports the player created or was captured in, plus a report ban (see [In-game reports](discord.md#reports)) |

Some tabs only appear when there is content or you have the matching permission. Only people who may manage FiveM
permissions can change FiveM groups and ACEs, and never on themselves (except admins).

### Activity { #activity }

The right side of the file shows the history. **All** lists everything in time order: sanctions and their
revocation, notes, observations, Discord join and leave, online/offline times of player and character, and
immigrations. The other tabs filter: **Warnings**, **Temp. bans**, **Bans**, **Discord**, **Notes**,
**Analysis** and **Observations**.

Sanctions are shown only with the permission **View sanction activity**. Without it the tabs from **Warnings**
to **Discord** are missing, and a line above the history says that sanctions are hidden — even a warning you
just gave yourself does not show then.

## Creating notes { #notes data-rights="canCreateUserNotes" }

Notes record observations about a player. Every team member who may view players sees them.

Typical reasons:

- conspicuous behaviour that does not yet justify a sanction
- hints at rule violations that are still being checked
- agreements with the player
- positive remarks

To create a note:

1. Open the player file and click **Note** at the top.
2. If needed, pick a template under **Choose a template**.
3. Write the note: what did you observe, when, is there evidence?
4. Click **Create note**. The note appears in the history right away.

!!! tip "Good note style"
    Date, time, observation, context: "Seen on 15 June around 9 pm moving unusually fast, clip is in the
    support channel. No sanction yet, first occurrence."

Notes are also created elsewhere: through the **Add note** context menu on a Discord user, and
automatically from the documentation of a voice support session (see [Voice support](discord.md#voice-support)).

## Editing notes { #edit-notes data-rights="canEditUserNotes" }

1. Find the note in the history (tab **All** or **Notes**).
2. Click **Edit**, change the text and click **Save note**.

Every change stays traceable: **History** on the note shows all earlier versions. Only edit notes to correct
mistakes or update outdated information.

## Deleting notes { #delete-notes data-rights="canDeleteUserNotes" }

1. Click **Delete** on the note. There is no confirmation prompt.
2. If it was a mistake, click **Undo** in the "Note deleted." message at the top. The message stays until you close
   it or leave the page.

A deleted note does not vanish without a trace: the history then shows "Note deleted", and **History** still
shows its content and changes. **Restore** on that card brings the note back later too; the button needs the same
permissions as deleting (for analysis notes also `canDeleteAnalyzeNotes`).

## Observation { #observation data-rights="canChangeObservation canChangeObservationAnalyse" }

Observation marks a player as conspicuous. The whole team sees the mark in the player file and in the player
list (filter **Observation**). If a Discord channel is set up for it, the panel reports there when the
observation starts and every time the player joins the server.

Set an observation when a player has repeatedly drawn negative attention, a reasonable suspicion is being
checked, or the team should pay particular attention at the next contact.

1. In the player file, click **Observation**. The dialog shows the current state.
2. Enter a **Reason**.
3. Click **Change status**. The status toggles: an active observation ends, an inactive one starts.

With the permission for analysis observations you also get the **Analysis observation** switch. It changes a separate
mark that only team members with that permission can see.

!!! tip
    Also create a note explaining why you are observing the player. That way the team knows what to look for.

## Analysis notes { #analysis data-rights="canViewAndCreateAnalyzeNotes" }

Analysis notes are meant for more detailed internal assessments, for example when coordinated cheating is
suspected or to sum up evidence before a decision. Only people who may view analysis notes see them; they are in
the **Analysis** tab.

1. In the player file, click **Note**.
2. Turn on the **Analysis note** switch.
3. Write your assessment and click **Create note**.

Editing and deleting work like regular notes but need separate permissions for analysis notes. Short observations
belong in regular notes.

## Whitelist { #whitelist data-rights="canWhitelist canRevokeWhitelist" }

The header of the player file shows a **Whitelist** badge once the player is whitelisted; its tooltip says when and by
whom.

- **Grant:** click **Grant whitelist** (`canWhitelist`). The panel records the whitelist and gives the Discord role
  bound to "Grant whitelist" under **Settings → Discord**. Without a bound role the whitelist is only recorded in
  the panel; the button says so.
- **Revoke:** click **Revoke whitelist** (`canRevokeWhitelist`), enter a reason and confirm. The panel marks the
  whitelist as revoked and removes the Discord role.

## Immigration { #immigration data-rights="canWhitelist" }

**Activity → Immigration** lists the characters that wait for immigration and are online, the officers on
immigration duty and the last 50 immigrations.

- **Pending characters** come live from the game server when the immigration script reports them (the operator
  adds a few te_bridge calls to the script, see the bridge documentation for developers); then the
  column **On the server** shows how long they have been waiting. Otherwise the panel reads them from the game
  database (only the character a player is playing right now).
- **Let in** lets a character in. You have to be in the game yourself; your character counts as the officer.
  If the immigration script cannot be triggered from the panel, the message says so; then let the player in
  in the game.
- Every immigration, in the game or from the panel, appears in the log and in the player's activity, and
  counts for the officer under [Support activity](team.md#support-activity).

If the page shows a note that the immigration status from the database is switched off, the game database
mapping has no immigration yet; the live list still works. An administrator sets it up under **Settings →
Servers → Database**.

## Sanction history { #sanction-history data-rights="canViewUserSanctionsActivity admin" }

The tabs **Warnings**, **Temp. bans**, **Bans** and **Discord** show all of the player's sanctions. Each card
shows:

- the type (warning, verbal warning, temporary or permanent ban, Discord timeout or ban)
- date, reason and who issued it
- for temporary sanctions, the end
- for lifted sanctions, the revocation reason, when and by whom
- for bans, a txAdmin or anticheat ID, and a "Ban evasion" note if the ban was carried over from another account

A server-wide list of all sanctions is under **Activity → Users**; filter it by type there.

!!! tip
    Check the history before every new sanction. That way you know whether the player has a record.

## Actions on the FiveM account { #fivem-account data-rights="canKickFiveMPlayer canChangeLicenseForFiveMCharacter canManageCharSlots" }

Depending on your permissions, the **Characters** tab offers:

!!! note "Precondition"
    The **Characters** tab only exists once the panel finds the player in the game database: they have been on the
    server with a FiveM account under their identifiers (license, Discord) and have at least one character. For a
    player known only from Discord or an import the tab is missing, and with it **Kick**, **Change license** and
    **Character slots**. Only a player who is on the server right now can be kicked.

- **Kick**: removes the player from the server with a reason.
- **Change license**: moves all characters from an old license to a new one, for example after a new Rockstar
  account. If the player is online, they are kicked.
- **Character slots**: how many characters the player may create. Change the number and click **Save**. Shown
  only when the server allows several characters per player and the panel knows where the multicharacter
  script keeps the slots.

## Security and CheaterStats { #security data-rights="canViewSecurityWhitelist" }

The **Security** tab shows the age of the Discord account, whether the player is on the security whitelist (with
the reason and which checks are skipped), and the stored CheaterStats results:

- **Server entries**: on which other servers the player was flagged.
- **Other CS queries**: further queries such as the extended search by license or name.

Every query costs tokens. You need a separate permission to run one; you still see stored results without it. With the
permission to edit the whitelist you can add the player here, change the entry or remove it. Settings for this:
[Administration](administration.md).

## Anticheat screenshots and videos { #anticheat-media data-rights="canTriggerAnticheatMedia" }

If the player is online, the **Anticheat** tab lets you take a **Screenshot** or a video (length in seconds,
then **Record video**). The recordings appear in the list below, where you can open or delete them.
