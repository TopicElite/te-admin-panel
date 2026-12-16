# Twitch

The **Twitch** area does two things: it posts in Discord as soon as a listed streamer goes live, keeps the
post up to date and removes it when they go offline. And it records how long and in front of how many
viewers they streamed.

An admin sets up the connection to Twitch ([Integrations](../integrations.md#twitch)). Discord posts only go
out from the panel instance that sends to Discord
([Two instances, one bot](../discord.md#two-instances-one-bot)).

## Streamer overview { #overview }

The table **Monitored streamers** shows for every listed account its tier, whether it is live right now, title, category, viewers and whether a Discord account is linked. Status, title and viewers
refresh by themselves. **View** opens a streamer’s page.

!!! warning "The numbers only exist because the panel watches"
    Twitch does not hand out past viewer numbers. The statistics come solely from the panel’s own running
    measurement. Anything not recorded is **gone for good and cannot be fetched later**: there is no data for
    the time before the setup, and none is recorded for a paused or deleted streamer.

## Streamer page { #streamer-page }

A streamer’s page brings everything together:

- **Basic data:** when they were added to the panel, how old their Twitch account is, when they were last
  live.
- **Creator tier, Discord link and note:** editable right on the page with the permission **Manage streamers**
  (pencil next to the value).
- **Weekly figures:** streams, stream time, average and peak viewers, with arrows to page through the
  calendar weeks.
- **Stream history:** the individual streams with time span, duration, viewers, title and category.

!!! note "A stream counts towards the week in which it started"
    A stream across midnight on Sunday stays entirely in the old week. You cannot page into the future.

If the title whitelist is active, every figure has a second column **with our title**: only the streams whose
title matches the whitelist. Without an active whitelist every stream counts, and the column is left out.

The **creator tier** (Creator, Creator Plus, Creator Ultra) is always assigned by a person. The weekly figures
are a basis for the decision but never raise or lower the tier by themselves. “Not rated” is a valid state and
the default.

## Manage streamers { #manage-streamers data-rights="admin canManageTwitchStreamers" }

### Add a streamer { #add-streamer }

1. Click **+ Streamer** in the overview.
2. Enter the **Twitch account**. It is checked with Twitch; a typo is rejected instead of being saved
   silently.
3. Optionally link a **Discord user**, set a **creator tier** and add a **note**. All of it can be changed
   later on the streamer page.
4. **Add**.

### Pause instead of delete { #pause }

**Pause** (on the streamer page) stops the polling: no more Discord posts and no new measurements. The
existing history is kept and continues as soon as you switch them back on with **Activate**. That is the
permission way for someone who is not streaming for a while.

!!! danger "Deleting takes the history with it"
    With the streamer, all recorded streams, times and viewer numbers disappear for good. An open live
    message in Discord is deleted. Someone who only takes a break is paused, not deleted.

## Configure Twitch notifications { #notifications data-rights="admin canManageTwitchConfig" }

Below the streamer table is the **Configuration** card.

| Setting | Effect |
|---|---|
| Notification channel | The Discord channel in which the live posts appear |
| Ping role | The role mentioned when someone goes live, only in the first post per stream, not on every update |
| Message text | The text above the post. Placeholders such as `{displayName}`, `{title}`, `{game}`, `{viewers}` and `{url}` are filled in when sending; the allowed ones are listed below the field |
| Title whitelist | Comma-separated keywords. One match in the stream title is enough; case does not matter |
| Title whitelist active | Switches the title check on. If off, every title counts as matching |
| Twitch notifications active | Main switch for the Discord posts |

Colour, title and fields of the post are set in the template **Twitch: live** under Settings → Discord →
Templates; admins maintain it ([Message templates](../discord.md#message-templates)).

!!! warning "The title whitelist decides whether anything is posted at all"
    If the title matches no keyword, no post is created, and an existing post is deleted as soon as the
    streamer changes the title. A whitelist that is too narrow makes streamers disappear unnoticed.

!!! note "The main switch stops the posts, not the measurement"
    Even with notifications switched off, the panel keeps recording stream times and viewer numbers.
    Measuring only stops when a streamer is **paused**.

!!! note "The panel does not assign roles"
    The ping role is only the target of the mention. Members have to assign it to themselves in Discord.
