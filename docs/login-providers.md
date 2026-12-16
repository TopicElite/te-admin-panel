# Further login providers (SSO)

Besides Discord, the team can log in through your own login service: any **OpenID Connect** provider
(Keycloak, Authentik, Authelia, Zitadel, Microsoft Entra, Google …) or a plain **OAuth2** provider
(GitHub, Twitch, an own SSO without OIDC). Several providers can be active at the same time; the login
page shows one button per provider.

## Discord stays mandatory

The panel lives on Discord (bot, roles, tickets, sanctions), so every panel account keeps its Discord ID.
Owners (`panel.owners`), the admin permission, team membership and all permissions stay attached to that ID.

- **First login through a provider:** after the provider confirms the person, the panel asks once for a
  Discord login (scope `identify` only: Discord ID and name) and links both accounts.
- **Afterwards** the provider alone is enough.
- A Discord account can be linked to **one** identity per provider. A second identity of the same
  provider cannot take it over; an owner removes an old link on the provider's page under
  *Linked accounts*.
- The link has to be completed within 10 minutes of the provider login.

Without a working Discord login the panel stays in setup mode ([first start](owner-and-permissions.md#first-start-setup-with-a-one-time-code)):
a provider cannot replace it.

## Setting up a provider

*Settings → Login → Add provider* — owners only; admins see the providers read-only. Every change is
written to the audit log, the client secret only as "changed".

1. Enter a **name**. It is the label of the login button and gives the provider its fixed ID
   (`Company SSO` → `company-sso`).
2. Register the panel as a client at your provider with the **redirect URI** the page shows:
   `<panel.base-url>/login/oauth2/code/<id>`. It is built from `panel.base-url`, so set that property to
   the address your users open.
3. Enter **client ID** and **client secret** (empty for a public client; PKCE is then always used).
4. **OpenID Connect:** the **issuer URL** is enough, the panel reads everything else from
   `<issuer>/.well-known/openid-configuration`. The document must name exactly this issuer.
   If the panel reaches the provider under a different address than the browser (for example inside one
   Docker network), enter that address as **discovery address**.
   **OAuth2:** enter the authorization, token and user-info addresses and the **ID field** of the
   user-info response — a value that never changes, not the login name. Nested fields use dots
   (`data.0.id`); OAuth2 clients send their secret in the request body (`client_secret_post`).
5. Optional fields: **name**, **e-mail** and **groups**. Name and e-mail are only shown on the linking
   page; permissions never depend on them.

| Provider | Kind | Notes |
|---|---|---|
| Keycloak | OIDC | Issuer `https://<host>/realms/<realm>`; groups need a *Group Membership* mapper with claim `groups` (turn off *Full group path* or use `/group`) |
| Authentik, Authelia, Zitadel | OIDC | add the provider's groups scope to *Scopes* if groups are wanted |
| Microsoft Entra | OIDC | Issuer `https://login.microsoftonline.com/<tenant>/v2.0`; groups come as object IDs |
| Google | OIDC | Issuer `https://accounts.google.com`; no groups |
| GitHub | OAuth2 | `https://github.com/login/oauth/authorize`, `https://github.com/login/oauth/access_token`, `https://api.github.com/user`, ID field `id`, name field `login`, scope `read:user` |
| Twitch | OAuth2 | `https://id.twitch.tv/oauth2/authorize`, `https://id.twitch.tv/oauth2/token`, `https://api.twitch.tv/helix/users`, ID field `data.0.id` (Twitch also wants a `Client-Id` header for Helix, which the panel does not send — prefer Twitch's OIDC issuer `https://id.twitch.tv/oauth2`) |

The provider page shows whether the provider is ready; *Check again* reads the discovery document
anew. A provider that is switched on but not ready has no button on the login page. A failed attempt
is remembered for a minute. Whoever still starts the login through it (an open login page, a bookmark)
comes back to the login page with *This sign-in provider cannot be reached right now*; the log has one
warning `Login start through <id> refused`. A provider that is unknown or switched off gives *This way of
signing in is not (or no longer) set up* instead.

## Team and tool groups from the provider

Per provider you choose where **team membership** comes from:

- **Discord role** (default): as with a Discord login.
- **Provider group:** whoever is in the configured *team group* at the login through this provider
  belongs to the team — also without a connected Discord bot and without being on the Discord server.
  Logging in through this provider, someone outside the group only gets in as owner or admin. The panel
  learns groups only at logins: someone removed from the group loses access at the next login through
  the provider; block the account in the panel to act at once.

**Groups → tool groups** (optional): one line per mapping, `group = tool group`. At every login through
the provider the first matching line sets the account's tool group. If no line matches, a tool group
that came from this list is taken away; one an admin chose by hand is kept.

## Security

- State, nonce (OIDC) and PKCE are handled by Spring Security; ID tokens are verified against the
  provider's keys, issuer, audience and nonce.
- A sign-in the panel no longer knows when the provider sends the person back (panel restarted, session
  ran out, confirmed in an old tab) is refused with the fixed hint *expired or started in another
  window*; the log says `authorization_request_not_found`. Signing in again works. Nothing from the
  callback is shown on the page.
- Only providers that exist and are switched on are accepted; the redirect URI comes from
  `panel.base-url` (Discord included), never from the request once that property is set
  ([security](security.md#login-redirect)).
- The client secret is stored encrypted with `panel.secret-key` and never shown again.
- Pointing a provider to another issuer (or, for OAuth2, another user-info address or ID field) deletes
  all its links: IDs are only unique per source. Changing the address the secret is sent to without
  entering a new secret deletes the stored secret.
- Deleting a provider deletes its group mappings and links; the accounts and their permissions stay.

## Trying it locally

`docker/dev/compose.yml` has a Keycloak with a ready realm in the profile `sso`
([development](development.md#single-sign-on-with-keycloak)).
