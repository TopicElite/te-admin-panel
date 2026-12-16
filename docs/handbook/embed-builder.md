# Embed builder

With the **embed builder** you put together styled Discord messages, such as announcements, rule sets or
calls for applications, and send them through the panel bot to a channel. On the right you see the preview
while you build. Sent messages can be corrected later under **Sent embeds**.

Sending and editing only work on the panel instance that sends to Discord
([Two instances, one bot](../discord.md#two-instances-one-bot)). Templates, channel permissions and taking in
older messages also work on a second instance.

## Build and send a message { #send data-rights="admin canUseEmbedBuilder canManageEmbedPermissions" }

**Embeds → Embed builder** in the sidebar.

1. Choose the **channel** at the top. Only channels opened to you are offered; admins see all.
2. Optionally load a template as a starting point under **Load template**. The templates of this channel
   and the global ones are offered.
3. Optionally set the **title in “Sent embeds”**. If left empty, the first line of text is shown there.
4. Set the **accent colour**, the coloured bar on the left of the message.
5. Add **components**: **+ Text** (Markdown), **─ Separator** (line or space), **🖼️ Image**, **📋 Section**
   (text with a small image next to it) or **🔗 Buttons** (links).
6. Check the **preview** on the right; it shows the message as it will arrive in Discord.
7. **Send →**. The message appears in the channel immediately. The notice afterwards links to it in Discord
   and offers **Edit**.

!!! note "The channel is fixed once sent"
    Text, colour, images and buttons can be corrected under **Sent embeds**, the channel cannot. The panel
    cannot delete a message in Discord. So check the channel above all.

!!! tip "Channel list empty?"
    Then no channel has been opened to you yet. Permissions apply per person and channel; without at least
    one, the builder opens but you cannot send anything.

## Embed templates { #templates data-rights="admin canManageEmbedTemplates" }

Messages you need again and again are saved as a **template**.

1. Build the message and click **💾 Save as template**.
2. Enter a **template name**. The **channel binding** decides whether the template is only offered for one
   channel; empty means global.
3. Optionally tick **Available in the `/template-post` command** (only with a channel binding), see below.
4. If you loaded a template and adjusted it, save the change with **✏️ Update template** instead of creating a
   second copy.

All templates are listed under **Templates → Embed templates**. From there you open them in the builder or
delete them.

## /template-post in Discord { #template-post }

Templates released for the command can be sent directly in Discord: type `/template-post` and pick the
template. In the form you choose the **target channel**; only channels where both you and the bot may write
are offered. With **Make editable in the panel** the message is also added to **Sent embeds** and can be
changed there later.

## Grant channel permissions { #channel-permissions data-rights="admin canManageEmbedPermissions canChangePermission" }

Who may send to which channel is granted individually. There is no blanket permission for all channels.
Only someone who also has access to the embed builder can send; a channel permission alone is not enough.

- **On the team member:** **Team** → member → tab **Permissions**, section **Embed builder – allowed
  channels**: tick channels, **Save channels**. This needs the permission to change permissions
  ([Team](team.md)).
- **On the page Embeds → Channel permissions** (`/admin/embed`, with **Manage embed channel permissions**):
  **+ Grant permission**, choose user and channel, **Grant**. A permission can be removed from the list
  again.

Only an admin can grant permissions to themselves.

!!! warning "A channel permission is the permission to speak for the server"
    Whoever has it for an announcement channel can post a message there at any time that looks as if it came
    from the server management. The panel cannot delete it in Discord. Only grant channels in which the
    person is supposed to write anyway.

## Edit sent embeds { #sent data-rights="admin canUseEmbedBuilder canManageEmbedPermissions canManageDeployRequests" }

**Embeds → Sent embeds** lists every message that was sent through the embed builder, as a changelog from the
deploy list or via `/template-post` (with “Make editable in the panel”), or that was taken in later. You only
see entries from channels in which you may edit. At the top you filter by **Channel** and **Source** (Embed
builder, Changelog, Imported, /template-post).

### Who may edit what { #sent-rights }

- **Messages in a channel:** whoever may send to that channel may also edit there. There is no separate
  permission.
- **Changelogs:** whoever may manage deploy requests.
- **Admins** may edit everything.

### Correct a message { #sent-edit }

1. Click **Edit** next to the message in the list. The builder opens with the current content from Discord;
   the channel is locked.
2. Change text, colour, images or buttons and check the preview.
3. **Update message**. The same message is changed in Discord; no new one is created.

If you deliberately want to post an **additional** message, use **Send as new message**. The old one stays
unchanged.

!!! note "Editing pings nobody"
    Discord sends no new mentions for an edited message, even if you add a role. If a role really should be
    notified, a new message is needed.

!!! note "Discord could not be read?"
    Then the builder shows the state last saved in the panel. If the message was changed outside the panel
    in the meantime, “Update message” overwrites that change.

!!! warning "Deleted in Discord?"
    A deleted message can no longer be changed. The entry gets the label **deleted in Discord**, and when you
    update, the builder asks whether to send it again. Sending again posts the message at the bottom of the
    channel and pings again. It is never reposted without asking.

**Remove** only takes an entry off the list. The message in Discord stays, but can only be edited again
once you take it in again.

## Take in older messages { #import data-rights="admin canUseEmbedBuilder canManageEmbedPermissions canManageDeployRequests" }

Messages that did not reach the list through the panel can be added with **Take over existing message**.
After that they can be edited the same way.

### By link { #import-link }

For single posts such as rule sets or announcements: in Discord, right-click the message, **Copy Message
Link**, paste the link, **Load preview** and confirm with **Take over**.

### Scan a channel { #import-scan }

Choose a channel, decide how many of the **last messages** are read (200, 500 or 1000), and **Scan**. The
list only shows messages that can be taken in; ones already in the list are hidden. Nothing is preselected:
tick what you want, or use **Select all**, and click **Take over selected**.

!!! warning "Only messages from the panel bot"
    Discord only lets the sender change a message. Posts by people, other bots or webhooks therefore do not
    show up at all. Also excluded are channels the panel uses for its own messages (except the changelog
    channel), ticket channels and the ticket panel. You can only take in messages in channels where you may
    also edit.
