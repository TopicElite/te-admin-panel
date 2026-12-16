# Architecture

An overview for contributors: what the panel is made of, how a request travels through it, and where
each concern lives in the code. The local setup is described in [Development](development.md).

## Stack { #stack }

| Part | Technology |
|---|---|
| Backend | Kotlin on the JVM 25, Spring Boot 4, Gradle (Kotlin DSL, always through the wrapper) |
| Web pages | Thymeleaf, rendered on the server; plain CSS and JavaScript without a build step |
| Panel database | MariaDB, MySQL or PostgreSQL, schema by Liquibase, Hibernate only validates |
| Game database | MySQL/MariaDB of each game server, read and written with jOOQ through the [mapping](game-database.md) |
| Login | Discord OAuth2 with Spring Security, optionally further [login providers](login-providers.md) linked to Discord |
| Discord | JDA, the bot runs inside the panel |
| Game server | the Lua resources `te_bridge` and `te_staff` |

## Layers and packages { #layers }

```
driver/controllers  →  services  →  repositories  →  entities
```

Controllers take the request, check the permission and hand over to a service; services hold the logic and
the transactions; repositories talk to the database. Checks that must hold for every caller (browser
and API token alike) belong in the service, not in the controller.

Below `de.topicelite.admin_panel`:

| Package | Contents |
|---|---|
| `driver/controllers` | web controllers; `api/` the REST controllers (`api/v1` for tokens) |
| `services` | business logic, grouped by topic (`deploy`, `economy`, `fivem`, `txadmin`, …) |
| `entities`, `repositories`, `enums` | JPA model of the panel database |
| `settings`, `modules`, `onboarding`, `setup`, `branding`, `i18n` | settings register, module register, setup guide, first start, appearance, languages |
| `security`, `sso` | headers, CSP, rate limits; further login providers |
| `discord` | gateway to the bot, listeners, commands, message templates |
| `gameserver`, `gameschema`, `inventory`, `dataimport` | servers and file access, game database mapping, items in the game database, import |
| `configs`, `utils` | Spring configuration, small helpers |

## Request paths { #request-paths }

| Path | Authenticated by |
|---|---|
| web pages and their AJAX calls | Discord session (+ CSRF) |
| `/api/fivem/**`, `/api/internal/**` | signature of the bridge (HMAC with the key of the server, timestamp, nonce) and source address, see [Bridge interface](bridge-api.md#signed-requests) |
| `/api/v1/**` | personal API token, own security chain without session and CSRF, see [API](api.md) |
| `/api/plane/**` | HMAC of the Plane webhook |

The other direction, panel to game server, goes to the HTTP handler of `te_bridge` (`/v1/...` routes),
or, for servers the panel does not call directly, through the mailbox table `te_bridge_actions`.

## Login and permissions { #login-and-rights }

1. Without a Discord login in the settings the panel starts in setup mode and sends every request to
   `/setup`, protected by a one-time code ([first start](owner-and-permissions.md)).
2. After the Discord login the panel loads the team member by Discord id. Owners come from the
   configuration (`panel.owners`) and need no team role; administrators are granted by owners.
3. Every request checks that the member is active and not blocked.
4. Panel permissions (`WebUserPermissions`) are the member's own permissions **or** those of their tool groups —
   groups only add, never take away. In-game permissions (`IcPermissions`) come from IC groups the same way.

## Databases { #databases }

- **Panel database:** the driver and dialect follow from the JDBC URL. Every schema change is a new
  Liquibase changeset ([Databases](database.md)); Hibernate runs with `ddl-auto=validate`, ids are
  `IDENTITY`.
- **Game database:** one connection pool per configured server. There is no fixed ESX schema in the
  code: tables and columns come from the [game database mapping](game-database.md) (framework and script
  profiles plus overrides per server), queries are built with jOOQ, names only from the mapping, values
  only as parameters.

## Modules { #modules }

Every feature belongs to a [module](modules.md) in the register `PanelModules`. A module that is off has
no pages and no API routes (`404`), its background jobs pause, its Discord listeners get no events, and
the bridge routes behind it answer `204`. Navigation entries and the permissions offered on the rights pages
come from the same register. A test fails for any controller, job or listener without a module.

## Discord { #discord }

The bot is a `DiscordGateway`, not a fixed bean: the panel starts without a token, and the connection is
rebuilt when the settings change. Channels and roles are mapped to events in the settings; an event
without a channel is skipped. Several panel instances may share one bot — only the instance with
**This instance sends to Discord** writes to Discord and registers the slash commands.

## Frontend { #frontend }

- No build step: templates in `src/main/resources/templates`, CSS and JavaScript in `static/`, libraries
  vendored in `static/vendor/` (no CDN).
- Strict Content Security Policy with a nonce: every `<script>` block carries `th:nonce`, there are no
  inline handlers; buttons use `data-action` and `TEActions.register` ([Security](security.md)).
- Every visible text is a message key in `messages.properties` (English) and `messages_de.properties`
  (German); see *Texts and languages* in [Development](development.md#texts-and-languages).

## Conventions { #conventions }

- Times are stored and computed in UTC (`utcNow()`) and shown in the system time zone from the settings
  (templates `#times`, scripts `TEI18n.dateTime`). Scheduled jobs (`@Scheduled(cron = …)`) carry no `zone`: they run
  in the system time zone, also after it is changed.
- Flash attributes must be serializable (they live in the JDBC session).
- Deletions of important objects ask for the name, and the controller checks it, not only the browser.
- Code and documentation change in the same commit; the user guide in `docs/handbook/` is shown both on
  this website and inside the panel.

## Tests and CI { #tests }

Every push builds the panel and runs the tests, the JavaScript tests (`node --test`) and `luacheck` over
the Lua resources. Further scans (CodeQL, Trivy, Gitleaks) run on the main branch. How to run the panel
and a test game server locally is described in [Development](development.md).
