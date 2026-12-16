# Factions

Under **Factions** in the sidebar, the team keeps everything about the server's factions: core data, members,
faction warns, alliances, internal documentation and public announcements. There are exactly two pages: the list
and a faction's detail page, where everything is shown and edited directly.

## Faction list { #list }

The table shows all factions with type, status (phase), job, member count, warns and trial phase. At the top you
filter by phase (**Active**, **Trial phase**, **Paused**, **Dissolved**), type (**Legal**, **Illegal**,
**Neutral**) and **With active warns**. Filters from different groups apply together. The search finds name, short
name or job; most columns can be sorted. The name leads to the detail page.

### Creating a faction { #create data-rights="canManageFactions admin" }

**+ New faction** only asks for name, short name, type, **FiveM job** and colour. Pick the job if the faction is a
job of its own in the game; without a job (**— no job (members linked by hand) —**) you maintain the members by hand.
Everything else is added afterwards on the detail page.

## Detail page { #detail }

At the top are name, type, colour and phase, below them the key figures: job, members, warns, leadership, official
since, trial phase, build protection, dissolved since, created, location and the description. Illegal factions also
have **Routes** and, if an admin has set a slot rule (settings `factions.base-slots` and `factions.max-extra-slots`),
**Slots**: the base slots plus the bought extra ones. If more members are linked than there are slots, the page warns
you but does not prevent anything.

With the permission to manage, every field has a pencil: click it, change the value, **Save**. There is no
combined form.

### Phases { #phases }

You change the phase only with the buttons at the top; each phase shows only the allowed transitions.

| Phase | Buttons |
|---|---|
| **Draft** | **Start trial phase** (start, length of the trial phase and build protection in days) |
| **Trial phase** | **End trial phase early** → Active |
| **Active** | **Pause**, **Dissolve** |
| **Paused** | **Active again**, **Dissolve** |
| **Dissolved** | **Reactivate** |

**Dissolve** requires a reason; reason, date and editor then appear under "Dissolved since". An expired trial phase
does not change the phase by itself: the page only marks it, the team has to decide.

!!! note "Switched off by the server"
    An admin can switch off warns, alliances and the trial phase (settings `factions.warns`, `factions.alliances`,
    `factions.trial`). Then the tab, the buttons and the drafts are gone; what was stored stays and shows up again
    once it is back on. Without the trial phase a **Draft** has the button **Set active** instead of **Start trial
    phase**, and trial phase and build protection are not shown.

## Members { #members }

The **Members** tab combines two sources:

| Source | Meaning |
|---|---|
| **Job** | Characters employed in the stored FiveM job or currently having it as their active job. Comes live from the game. |
| **Manual** | Characters linked by hand, e.g. for factions without a job of their own. |
| **Job + manual** | Both; role and note come from the manual link. |

A character with a second job can show up in two factions; that is intended. Members suspended in the boss menu are
greyed out. With the permission to view characters, clicking the name opens the
[character page](characters.md). If the FiveM database cannot be reached, a notice is shown; an empty list then
does not mean there are no members.

### Linking a character { #link-character data-rights="canManageFactions admin" }

**+ Link character**: search for the character, optionally enter role and note, **Link**. **Remove** only removes
manual links; job members change through the job in the game or on the character page.

### Dismissing all members { #dismiss-all data-rights="canManageFactions&canChangeJobForFiveMCharacter admin" }

Once the faction is **Dissolved**, **Dismiss all members** appears at the top. All characters lose their employment
in the faction's job, exactly as when removing it on the character page; if it was their active job, they are
unemployed afterwards. Manual links are deleted, the names stay in the history. To confirm, you type the faction
name. If it fails for a character, the message names them; the others are dismissed anyway. After that the job can
be deleted too, see [Jobs](jobs-world.md#jobs).

## Warns { #warns }

The **Warns** tab shows all faction warns with a running number ("2nd faction warn").

- **Warns are never deleted.** Expired and revoked ones stay in the list, greyed out.
- Expired warns still count towards the number, revoked ones do not.
- **+ Issue warn** (with the manage permission): reason, duration in days and the date. An older warn can be
  added with an earlier date; the expiry is then counted from that date.
- **Revoke** takes back a wrong entry with a reason; the numbers of later warns move up.

## Alliances, documentation and announcements { #alliances-docs-announcements }

- **Alliances**: **+ New alliance** submits an alliance with a partner faction and conditions. **Approve** makes it
  active, **Close** ends or revokes it, each with a date.
- **Documentation**: internal entries with title, date of the event and text. An entry can concern several
  factions and then appears with each of them.
- **Announcements**: public texts. **+ New announcement** creates one; during the trial phase and after dissolving
  there are prefilled drafts (**Post trial phase**, **Post dissolution**), a warn and an alliance have their own.
  The prefilled texts come from the Discord templates (settings → Discord → templates, group "Faction announcements");
  change them in the dialog before saving. At first it is only saved in the panel.
  **Publish message** posts the text to the Discord channel for faction announcements; this only works if this
  panel sends to Discord, otherwise a notice is shown. **Withdraw** takes the announcement back and also deletes
  the Discord message.

## History { #history }

The **History** tab lists every change to core data and phase with old and new value, editor and time. Warns,
alliances, documentation and announcements keep their own history in their tab.

## Job { #job-activity }

The tab only appears for factions with a stored FiveM job and with the module **Jobs**.

### Job tab { #job-tab data-rights="canViewJobs" }

The job's grades with occupancy and boss permission, view only. Editing happens on the job page, see
[Jobs](jobs-world.md#jobs).
