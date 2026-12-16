# Sanctions

You issue sanctions in a player's file (see [Players](players.md)). The panel knows warnings, temporary and
permanent bans for the game server, and timeouts and bans on the Discord server.

## Principles { #principles }

| Level | Used for |
|---|---|
| **Warning** | a first or minor offence; the player is informed |
| **Temporary ban** | a repeated offence or a serious single case; banned until a fixed point in time |
| **Permanent ban** | a very serious offence or repeated abuse despite earlier sanctions |

Your rules decide which level fits which offence. Before every sanction:

1. Secure evidence (screenshot, video, time, place).
2. Check the player's sanction history.
3. If you are unsure, ask first, then act.
4. Give a clear, traceable reason – another team member must be able to understand the decision later.

!!! note
    Each team member can issue at most five sanctions per minute (game server and Discord combined).

## Using sanction templates { #templates }

There are templates for common reasons. The dialogs for warning, temporary ban, ban and note then show the
**Choose a template** field:

1. Pick the matching template. Its text goes into the reason field.
2. For a temporary ban, a template with a duration also sets the end of the ban.
3. Adapt the text to the actual case before you confirm.

Creating and maintaining templates: [Managing sanction templates](groups.md#sanction-templates).

## Issuing a warning { #warn data-rights="canWarn" }

A warning records misconduct officially. It fits, for example, a first breach of minor rules, or as a last warning
before a ban.

1. Open the player file and check the sanction history.
2. Click **Warn**.
3. Pick a template or write the **Reason for the warning**.
4. If needed, turn on **Verbal warning**: it is then only an oral reminder, not an official warning. It still
   appears in the file.
5. Turn on **Notify the user** if the player should get a message on Discord and in the game.
6. Click **Create warning**.

!!! tip "A good reason"
    "Insulted another player in chat (15 June, 8:30 pm), pointed to the chat rules." – not just "Insult".

## Issuing a temporary ban { #temp-ban data-rights="canTempBan" }

A temporary ban keeps the player off the server until a fixed point in time.

1. Open the player file and check the sanction history.
2. Click **Temp. ban**.
3. Pick a template or write the **Reason for the ban**.
4. Under **Ban ends on**, set date and time, at least ten minutes in the future. The panel shows the resulting
   duration above it.
5. Turn on **Notify the user** if needed.
6. Click **Create ban**. If the player is online, they are removed from the server right away.

## Issuing a permanent ban { #ban data-rights="canBan" }

The permanent ban is the most severe sanction. It fits, for example, cheating with clear evidence or repeated abuse
despite temporary bans.

!!! warning "Before every permanent ban"
    Secure all evidence and coordinate as your rules require.

1. Open the player file and click **Ban**.
2. Pick a template or write a detailed **Reason for the ban**.
3. Turn on **Notify the user** if needed.
4. Click **Ban permanently**. The player is banned immediately and for good.

## Bans from txAdmin and the anticheat { #external-bans }

Bans issued in txAdmin or by the anticheat also end up in the player file, with their txAdmin or anticheat ID. If a
Discord channel for bans is set up, they appear there as a message. If the panel was unreachable at that moment,
they arrive once it is running again: the file shows them with the real time, and the Discord message carries the
note "Nachgeliefert, eigentlich um …" (delivered late, actually at …).

## Ban evasion { #ban-evasion }

If someone connects through another account with identifiers of a banned account, the panel carries the ban over
to the new account. The card in the file then shows "Ban-Evasion – Kopiert von" (copied from) with a link to the
original account.

## Revoking sanctions { #revoke data-rights="canRevokeWarn canRevokeTempBan canRevokeBan" }

Revoke a sanction if it was based on wrong information, after a successful appeal, or after a technical error
(such as a duplicate entry). If you are unsure, clarify it first.

Revoked sanctions stay visible in the file, with the revocation reason, the time and who lifted them.

### Revoking a warning { #revoke-warn data-rights="canRevokeWarn" }

1. Find the warning in the history (tab **All** or **Warnings**).
2. Click **Revoke warning**.
3. Enter the **Reason for revoking** and confirm in the dialog with **Revoke warning**.

### Lifting a ban { #revoke-ban data-rights="canRevokeTempBan canRevokeBan" }

1. Find the active ban in the history (tab **All**, **Temp. bans** or **Bans**).
2. Click **Lift ban**.
3. If the ban has ban-evasion copies, the **Lift linked bans** switch appears. Turn it on to lift the original ban
   and all copies as well.
4. Enter the **Reason for revoking** and confirm in the dialog with **Lift ban**. The player can connect again afterwards.

A temporary ban whose end has passed carries the **Expired** badge in the history and no longer has a **Lift ban**
button: it no longer applies, so there is nothing to lift.

Temporary and permanent bans each need their own permission to be lifted.

### Lifting anticheat bans { #anticheat-unban data-rights="canRevokeBan" }

The panel lifts an anticheat (WaveShield) ban in two places: in the panel and at the anticheat. The lifted ban then
shows "WaveShield: …".

| Shown | Meaning |
|---|---|
| bei WaveShield entbannt (unbanned) | all good |
| war bei WaveShield schon frei (already free) | someone already lifted the ban there directly – all good |
| nur im Panel (panel only) | the ban had no anticheat ID, only the panel counts |
| red: bei WaveShield NICHT entbannt (not unbanned) | the player still cannot join, usually because the anticheat was restarting |

In the last case, click **Send to WaveShield again**.

An imported temporary ban can carry an anticheat ID too (file import, field *Anti-cheat ban ID*). Lifting it sends
the unban to the anticheat as well and shows the same "WaveShield: …" line. There is no **Send again** for
temporary bans: if it shows red, lift the ban at the anticheat directly.

## Mass unban { #mass-unban data-rights="canMassRevokeBan&canRevokeBan" }

If the anticheat wrongly bans many players in a short time, lift the bans together instead of one by one: sidebar →
**Mass unban**.

1. **Turn off the detection first.** Disable the faulty detection in the anticheat itself, otherwise it bans the
   players again when they next connect. The page warns as long as the last matching ban message is less than
   15 minutes old.
2. **Collect bans:** choose **From** and **To** (at most 7 days), the source (anticheat, security ban, txAdmin) and
   the detection, then **Refresh preview**. Bans by team members are never included; they are only listed below as
   "protected".
3. **Check the preview:** read the hints on the rows, such as "already N anticheat bans before" or "also has an
   active staff ban", and untick individual players. Unticked players stay banned.
4. **Lift:** write a reason (at least 10 characters; every ban gets "Mass unban #…: reason", written in the panel's system language). Leave **Notify
   players via Discord** on or turn it off. Click **Lift … bans** and type the number to confirm. The unban keeps
   running in the background, even if you close the page.
5. **Result:** the action's page shows the result per ban. If the anticheat was unreachable, the panel retries on
   its own, afterwards via **↻ Send failed ones to WaveShield again**.
6. **Stragglers:** if more matching bans came in after running it, they are listed under **Stragglers** and can be
   lifted with the same reason.

!!! note
    The team gets **one** summary message instead of one per ban. Players only get their message once they are
    free at the anticheat as well.

!!! warning "Undo only in the panel"
    **Undo** works for 7 days (type the number). The bans are then active in the panel again, and anyone online is
    kicked. At the anticheat the players stay free – the panel ban still keeps them off the server.

**Previous mass unbans** lists all earlier actions.

## Discord timeout and Discord ban { #discord data-rights="canDiscordTimeout canRevokeDiscordTimeout canDiscordBan canRevokeDiscordBan" }

These sanctions only apply on the **Discord server**, not on the game server. They appear in the file's
**Discord** tab, under **Activity → Users** (filter **Discord**) and as a message in the Discord channel for
timeouts and bans.

1. Open the player file. The header shows the current Discord status, live from Discord.
2. Click **Discord timeout** or **Discord ban**.
3. Enter a **Reason**. For a timeout, choose the **Duration** (up to 28 days); for a ban, choose under **Delete
   messages** how far back the user's messages are deleted (up to 7 days).
4. Click **Give timeout** or **Give Discord ban**.

To lift one, use the card in the history (tab **All** or **Discord**): **Lift timeout** or **Lift ban**, each with
a reason.

**In Discord too:** the same actions exist as `/mod timeout`, `/mod timeout-remove`, `/mod ban` and
`/mod unban`, with the same permissions. Right-click → Apps also offers **Discord sanction** and **Add note**
on a user and **Sanction** on a message; the message is saved as evidence. Details: [Discord sanctions](discord.md#discord-sanctions).

**Evidence:** if evidence was attached in Discord, the card in the history shows **Evidence: #1 · #2 …**. Each
link opens the saved message.

**Nothing gets lost:** timeouts and bans someone issues directly in Discord, and those from a time when the panel was
not running, appear in the file automatically. You can lift them as usual.

!!! warning "Limits"
    Members whose role is equal to or above the bot's role cannot be sanctioned. A timeout only works for users
    who are on the server; a ban also works afterwards. If this panel instance does not send to Discord, the
    buttons are greyed out.
