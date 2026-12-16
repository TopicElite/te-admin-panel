# Personal API tokens

For team members who work with scripts or AI tools: a personal token does in your name what you tick when
creating it, such as creating and maintaining deploy requests, writing changelog lines, maintaining items,
shops and crafting, or operating txAdmin on a test server.

A token can never do more than you: you can only tick what you have the permission for yourself, and if you lose a
permission, the token stops working for it right away. **Approving, transferring, rolling back, sending the
changelog and anything on a live server are never possible with a token**; that stays with the team in the
panel.

Which calls exist and how they respond is described in the [API reference](../api.md).

## Requirement { #requirements }

You need the permission **Create personal API tokens**; only an admin grants it. The profile menu (your name at
the bottom left) then has the entry **API tokens**. Whoever already has tokens still sees the page without
the permission, so they can revoke them.

## Create a token { #create data-rights="canUseApiTokens" }

1. Click **+ New token**.
2. Give it a **name**, for example after the device or tool, so you recognise it later.
3. Tick **permissions**. They are grouped by area (Deploy requests, Changelog, Inventory, txAdmin test
   server); below each one is the panel permission it requires. Only what you have the permission for is offered. The
   label **runs commands** marks permissions that trigger something on the test server (console, resources,
   restart, generate).
4. **Only from these IP addresses (required)**: the token only works from the addresses entered, up to 5
   addresses or networks (for example `2a02:810::/48`), separated by commas. Your current IP is already
   filled in, **Add my IP** adds it again. A token cannot be created without an IP address.
5. Choose **Valid for** 7, 30 or 90 days. At most 5 active tokens at a time.
6. **Create**, then copy the token shown (`tep_…`) right away with **Copy to clipboard**.

!!! warning "The token is shown this one time only"
    The panel only stores a fingerprint and cannot show it to you again. Lost means: revoke it and create a
    new one.

## Use the token { #use }

Under **How to use the token** on the page:

- **Download the guide for AI (.md)** downloads a Markdown file for your AI tool. It explains all calls, the
  rules (never print the token, nothing on the live server) and which permissions you may choose. Put it in
  your project, for example next to your tool’s instruction file. It does not contain the token.
- Set the token as an environment variable; the guide names the variable it expects.
- A first call to `/api/v1/me` shows which permissions are currently in effect.

!!! danger "Treat the token like a password"
    Only store it as an environment variable, never copy it into a repository, a project file, a chat or a
    ticket. If it did end up somewhere: **Revoke** it in the list right away and create a new one.

## Status { #states }

| Status | Meaning |
|---|---|
| active | The token works |
| dormant | The token exists but does not work right now: you lack the permission for API tokens or for all of its permissions, it has no IP binding, or your panel access is not active at the moment. Once the missing piece is back, it works again |
| expired | The validity has run out |
| revoked | Switched off for good |

If your IP changes, the token answers with `403 IP_NOT_ALLOWED` and names the new address. Add it via
**Edit**.

## Edit a token { #edit data-rights="canUseApiTokens" }

Every active or dormant token has **Edit**. There you can change the **permissions** and the **IP addresses**
at any time. The token itself stays the same: your tool keeps working without changes, with the new settings
from the next request on. Name and expiry date stay as they are; a longer validity needs a new token.

- The same rules apply as when creating: at least one permission, only those you have the permission for, and at
  least one valid IP address.
- If you no longer have the permission for one of the token’s permissions, the dialog says so; saving drops it.
- New permissions the panel gains later are not added to existing tokens by themselves. You tick them here.
- Revoked and expired tokens cannot be edited.
- Only the owner can edit; admins can only revoke other people’s tokens.

## Revoke and log { #revoke-log }

- **Revoke** switches a token off immediately and for good. This cannot be undone.
- **Log** shows the token’s recent uses with time, request, result and IP, including rejected attempts, and
  below them the **changes**: when, by whom, permissions and IP binding before and after. Uses are kept for
  90 days.

If you are blocked in the panel or lose the team role, all your tokens are **revoked for good**. Unblocking
does not bring them back.

## Limits { #limits }

Every token has upper limits, such as 60 calls per minute; above that the API answers with `429` and says
when to continue. Deploy requests and txAdmin commands have their own, tighter limits. The exact values are in
the [API reference](../api.md).

## All tokens at a glance (admins) { #admin-overview data-rights="admin" }

Under **Administration → API tokens** admins see all tokens with owner, permissions, status, IP binding and
last use. **Also expired and revoked** includes dead tokens. **Log** shows the uses including the program
(user agent) and the changes, **Revoke** switches a token off. Admins cannot change other people’s tokens, so
that nobody gets permissions or addresses slipped in that they do not know about.
