# Deploy requests and roadmap

Under **Deploy requests**, changes to resources are moved from one server to another, usually from the test server
to the live server. Nobody copies files by hand: whoever develops submits a **request**, whoever has the
permission carries it out. That way every change can be traced, is backed up first, can be rolled back and
brings its changelog text for the players along.

Which servers are available is set up by an admin under **Settings → Servers**
([Servers](../servers.md#deploy-requests)).

## Flow { #flow }

1. Someone submits a request. It is **Pending**, and the team gets a message in Discord.
2. Someone with the transfer permission starts the transfer. The panel first backs up the affected paths on the
   target server, then copies the files from the source. There is no separate approval step: starting the
   transfer is the approval, so whoever may transfer to that server decides.
3. If everything goes through, the request is **Deployed**.
4. **Send changelog** posts the changelog lines of all deployed requests to Discord in one go. The
   requests are then **Published**.

**Publish** on the inventory and garage pages also creates a deploy request
([Game content](game-content.md)). It then takes the same path.

## Create a deploy request { #create data-rights="canCreateDeployRequest" }

In the deploy list, top right, **+ New request**.

1. Choose the **category**: maps, vehicles, clothing or scripts.
2. Choose the **type of change**: new, changed, removed or fix.
3. Write the **changelog text**. Players see it, so phrase it so that someone without developer
   knowledge understands it. **One point per line:** every line becomes its own point in the Discord
   changelog and on the website, with the emoji of the type of change. At most 10 points of 200 characters
   each; the counter and preview below the field show how it will look. A leading “-” or “•” is removed.
4. Optionally tick **🔒 Internal only**: the line then does not appear in the changelog for players, only in
   the [team log](#team-log).
5. Optionally link **Plane tickets** (search by key or title). Without Plane the field only says that Plane is
   not connected; leave it empty. With Plane, the panel sets the status of the tickets itself as the request progresses
   ([Plane](../integrations.md#plane)).
6. Choose the **transfer mode** (see below). If in doubt, keep “Copy / update”.
7. Choose the **servers**: **source** and **target**. The workshop server and the default target from the
   server settings are preselected. Source and target must be different servers; “Delete only” needs no
   source.
8. Pick the affected **paths** with **📁 Add file/folder**. The browser shows the source’s `resources/`
   folder, so you do not type anything by hand.
9. Optionally an **internal note** for the team, such as dependencies or hints for the transfer.
10. **Submit request**. A message at the top confirms the request with its number; so do editing, withdrawing and
    ticking off.

### Transfer modes { #transfer-modes }

| Mode | What happens during the transfer |
|---|---|
| 📤 Copy / update | Default. The source files are copied over what is on the target. Files that no longer exist on the source stay on the target |
| 🔁 Delete + re-upload | The paths are first deleted completely on the target, then copied fresh from the source. Needed when files were renamed or removed and old leftovers would otherwise remain |
| 🗑️ Delete only (no upload) | The paths are deleted on the target, nothing is copied. For content that should disappear without replacement |

!!! warning "Both delete modes really clear things out"
    Whatever lies in these paths on the target and not on the source is gone after the transfer. Only the
    backup remains, and the panel keeps it only for as many days as an admin has set (default 7). After
    that the old state is lost for good and cannot be rolled back.

### Edit or withdraw a request { #edit-withdraw }

While your request is **Pending**, you can change it in the list with **✏️ Edit** or remove it with
**🗑️ Withdraw**. Both work only on your own requests.

Admins can edit any request, except during a transfer or rollback. Once a request has been transferred,
paths, transfer mode and servers stay fixed so that backup and rollback still match; text, category and
note can still be changed.

!!! warning "Withdrawing deletes the entry for good"
    It does not show up again in any list or changelog. The files stay on the source but never reach the
    target. If you still need them, create a new request.

## Status { #status }

At the top of the list you filter by **All**, **Pending**, **Deployed** and **Published**.

| Status | Meaning |
|---|---|
| ⏳ Pending | Submitted, not yet transferred |
| 🔄 Transfer running | The files are being transferred right now |
| ❌ Failed | The transfer was aborted; the old state was restored from the backup |
| ✅ Deployed | Arrived on the target; the changelog is still missing |
| 📢 Published | Deployed and announced in the Discord changelog |
| 🔄 Rollback running | The state from before the transfer is being restored |
| ↩️ Rolled back | The target is back on the state from before the transfer |
| ❌ Rollback failed | The rollback was aborted; as long as the backup exists, it can be retried |

The **Paths** column shows, below the paths, from which server to which server the request goes.

## Transfer requests { #transfer data-rights="canManageDeployRequests&canTransferDeployRequestsTest canManageDeployRequests&canTransferDeployRequestsLive" }

Transferring, rolling back and ticking off need **Manage deploy requests** plus the permission for the kind of
the target server: **Transfer deploy requests to the test server** or **Transfer deploy requests to the live
server**. Without it you see no button on the request.

1. Check the changelog text, paths, servers and transfer mode of the request.
2. Click **🚀 Start transfer**. The dialog names source, target and all paths; for the delete modes it says
   explicitly what will be deleted. Confirm with **Transfer**.
3. Below the row the **transfer progress** opens: a bar with percentage and speed, below it every file. You
   may keep the page open; after a reload a running transfer shows up again, and at the end the list
   refreshes by itself.
4. If the transfer fails, the panel restores the previous state itself. The request is **Failed** and can
   be repeated with **🔁 Try again**.
5. Below the changelog text, **📄 Transfer log** can then be expanded. If there were warnings, for example
   from the SSH connection, it is marked yellow and the warnings are at the top.

If the author changed the request while you had the dialog open, nothing starts and the page reloads. So
nothing other than what you confirmed is ever transferred. Whenever a transfer does not start (changed,
already running, or a request without paths), the page says why in a red banner.

!!! note "Every transfer is backed up first"
    The panel sets aside the previous state of the affected paths on the target before touching anything.
    Every attempt gets its own backup. A path that does not exist on the target yet has nothing to back up;
    the transfer log says so instead of “backed up”.

### Roll back a transfer { #rollback }

Deployed and published requests show **↩️ Rollback** as long as the backup exists. It resets the paths on
the target to the state from before the transfer; paths that were new are removed, and so are folders the
transfer created for them that are empty afterwards. The dialog names the date until which the backup is
valid. If a rollback failed, the button reads **🔁 Retry rollback**.

After the rollback the time column shows **↩️ time by person**, and below the changelog text **↩️ Rollback
log** opens: which path came back from the backup and which was removed.

!!! warning "The backup only lives for a limited time"
    After the configured number of days (default 7) the button disappears and the old state can no longer
    be restored. Anything changed on the same paths on the target in the meantime is overwritten by a
    rollback as well. If the target server now points to another host or folder, the panel refuses the
    rollback.

### Mark done by hand { #manual }

Open and failed requests show **Transferred by hand, mark done ✅** next to the transfer button, for when
the files reached the target server by other means. It changes nothing on the server; it only marks the
request as deployed: the panel takes no backup, so there is no rollback. The transfer log then says on top
that the request was marked by hand. Check yourself beforehand that the files really are on the target
server. Older requests without a checked path list only have this way.

!!! note "Source and target in the same folder"
    If source and target server point to the same `resources/` folder, or one lies inside the other, the
    panel refuses the request when it is created. Should such a request still be in the list, for example
    because a server was changed afterwards, a red note stands there instead of the transfer button: change
    the servers of the request.

## Send the changelog to Discord { #changelog data-rights="canManageDeployRequests" }

At the top of the deploy list, **📋 Send changelog** shows the number of lines ready to send. The dialog
builds the Discord message from them.

1. Open **📋 Send changelog**. Each deployed request has its line there, one point per line. Text changes
   are saved when you leave the field. Per line you can switch between public and **🔒 internal** or
   discard it with **×**.
2. Identical public lines get the label **duplicate**; discard one of them.
3. **+ Line without a deploy request** adds a line that belongs to no request.
4. On the right is the **preview**. Header and footer come from the template **Changelog post** (Settings →
   Discord → Templates). If needed, change the **accent colour** or add blocks (**+ Text**,
   **─ Separator**, **📋 Section**). Sort the lines first, then the blocks: every change to a line rebuilds
   the preview.
5. **Send & publish**. The requests switch to **Published**. A very long changelog is split across several
   messages.

Internal lines do not go into the post but are ticked off with the send.

!!! tip "Typo in a sent changelog?"
    The link **Edit sent changelogs** at the bottom of the dialog leads to the sent changelogs. There every
    message opens in the embed builder and can be corrected in Discord without being posted again
    ([Sent embeds](embed-builder.md#sent)).

Sending only works on the panel instance that sends to Discord
([Two instances, one bot](../discord.md#two-instances-one-bot)).

## Team log { #team-log }

**🔒 Team log** at the top of the deploy list shows all internal changelog lines, newest first. They never
go into the Discord post or onto the website. You can filter by category and search by text, ticket, name
or request number.

## Roadmap { #roadmap }

**Roadmap** lists Plane tickets carrying the labels an admin has chosen for the roadmap, plus items without
a ticket. Players only see items that are **published** and have a **player title**, and only in the public
sections.

| Section | Visible to players |
|---|---|
| Release planned, In testing, In progress, In planning | yes |
| Hidden, Released, Removed | no, team only |

For tickets, the status in Plane decides the section. Which Plane status belongs to which section, and
which one counts as “live”, is set by an admin in the Plane mappings
([Roadmap and website](../integrations.md#roadmap-and-website)). When a ticket switches to the live
status, the item counts as **Released**. Status changes arrive after about 20 seconds, and the open page
refreshes itself. If automatic publishing is switched on, the panel edits the roadmap post in Discord by
itself two minutes after a published item changes section; several changes in a row become one edit.

The area of an item comes from the Plane module of the same name. **An item without an area cannot be
published**; a notice at the top of the page says so.

### Maintain the roadmap { #roadmap-manage data-rights="canManageDeployRequests" }

| Button | What it does |
|---|---|
| **Publish** / **Withdraw** | Make an item visible to players or hide it again |
| **Edit** | Player title, short text for the website, area (overrides the Plane module only in the panel), section (only without a ticket), link a Plane ticket |
| **Mark as released** / **Not released after all** | In the edit dialog; sets the item to Released by hand or takes that back. “Not released after all” holds until the ticket switches to the live status again |
| **+ Point without ticket** | Create an item that belongs to no Plane ticket |
| **↻ Sync with Plane** | Sync now instead of at night |
| **Update roadmap** | Shows the new post with a preview and the comparison with the last state; **Edit post** changes the existing roadmap post. Reactions and link stay, the role ping does not fire again |
| **Write website data again** | Writes the files for the website again, if set up |
| **Take over changelog archive** | Takes in older changelog posts from the Discord channel so that they appear on the website. Nothing changes in Discord |

**Delete** in the edit dialog (for items without the roadmap label or whose ticket was deleted in Plane)
removes an item from the panel only. The roadmap never writes anything back to Plane.
