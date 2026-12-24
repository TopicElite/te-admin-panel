# API

The panel offers a small REST API under `/api/v1` for scripts and AI tools: deploy requests, changelog
lines, items, shops, buy-back and crafting, and txAdmin on test servers. It does exactly what its owner
could do in the browser, never more. How team members create and manage their tokens is described in
the user guide under [API tokens](handbook/api-tokens.md).

Tokens are a [module](modules.md) (`api-tokens`), and every route belongs to the module of its feature: a
route of a switched-off module answers `404`.

## Authentication { #authentication }

Every request carries a personal token as bearer token:

```bash
curl -s -H "Authorization: Bearer $PANEL_TOKEN" "https://panel.example.com/api/v1/me"
```

- Tokens start with `tep_`. The panel stores only their SHA-256 hash and shows the token once, when it
  is created.
- The API has its own security chain: no session, no CSRF, no cookies. Everything else under `/api/v1`
  is denied.
- **Every token is bound to IP addresses.** A request from another address gets `403 IP_NOT_ALLOWED`
  with the address it came from. The owner changes the addresses and scopes of a token at any time;
  the token stays the same.
- Each scope mirrors the permission a person needs for the same action in the browser. The owner must still
  have that permission **at every request**: a token never does more than its owner, and when the owner
  loses a permission, the scope stops working at once. Blocking the owner or losing the team role revokes
  the token for good.

## Scopes { #scopes }

| Scope | Permission in the browser |
|---|---|
| `deploy:create`, `deploy:read`, `deploy:edit`, `deploy:browse` | `canCreateDeployRequest` |
| `changelog:entries` | `canManageDeployRequests` |
| `panel-changelog:write` | administrator |
| `items:read`, `items:write` | `canManageItems` |
| `shops:read`, `shops:write` | `canManageShops` |
| `crafting:read`, `crafting:write` | `canManageCrafting` |
| `inventory:generate-dev`, `inventory:publish` | one of the three inventory permissions |
| `txadmin-test:read` | any txAdmin permission for test servers |
| `txadmin-test:resources` | `canManageTxAdminResourcesTest` |
| `txadmin-test:console` | `canUseTxAdminConsoleTest` |
| `txadmin-test:control` | `canControlTxAdminTest` |

Scopes of a switched-off module cannot be chosen. On purpose there is **no** scope for approving or
transferring deploy requests, rolling back, sending a changelog to Discord, or anything on a live
server: those stay with people in the browser.

## Requests and errors { #requests-and-errors }

- Bodies are JSON (`Content-Type: application/json`). **Unknown fields are refused** with
  `400 UNKNOWN_FIELD`.
- Every error has the form `{"code": "...", "message": "...", "apiRevision": N}`. Typical codes:
  `MISSING_SCOPE`, `NO_PERMISSION`, `IP_NOT_ALLOWED`, `INVALID_FIELD`, `VALIDATION_FAILED`,
  `UNKNOWN_SERVER`, `NOT_CONFIGURED`.
- `message` is always **English**, whatever language the owner or the panel uses. `VALIDATION_FAILED` carries the
  same reason the page shows. Match on `code`, never on the text: texts may change.
- `429` comes with `Retry-After`.
- `PATCH` changes only the fields in the body; `null` clears a field. A list field that is sent
  (`items`, `ingredients`) replaces all rows.

## API revision { #revision }

Every answer carries the header `X-TE-API-Revision`, every error the field `apiRevision`. `GET /me`
names the current revision and its last change. `GET /changes?since=N` lists every change after
revision `N` (`revision`, `date`, `panelVersion`, `title`, `details`). A client written against
revision `N` reads this list when the panel reports a higher number.

## Endpoints { #endpoints }

All paths below are relative to `/api/v1`.

### Token { #token }

| Call | Scope | Purpose |
|---|---|---|
| `GET /me` | any | owner, effective scopes, expiry, API revision |
| `GET /changes?since=N` | any | API changes after revision `N` |

### Deploy requests { #deploy-requests }

| Call | Scope | Purpose |
|---|---|---|
| `POST /deploy-requests` | `deploy:create` | create a request → `201` with `id` |
| `GET /deploy-requests?status=` | `deploy:read` | own requests (latest 50) |
| `GET /deploy-requests/{id}` | `deploy:read` | one own request |
| `PATCH /deploy-requests/{id}` | `deploy:edit` | change an own **pending** request |
| `DELETE /deploy-requests/{id}` | `deploy:edit` | withdraw an own pending request |
| `GET /deploy-servers` | `deploy:create` or `deploy:browse` | possible source (test) and target servers with `key` and the default |
| `GET /dev-files?path=&server=` | `deploy:browse` | folder listing on a test server |

Fields of `POST`: `filePaths` (required, up to 30, relative to `resources/` on the source server, checked
there), `sourceServer` and `targetServer` (`key`, default from the panel), `changelogMessage` (required,
one point per line: text with `\n` or a list, at most 10 points of 200 characters), `category`
(`SCRIPT`, `MAPS`, `VEHICLE`, `CLOTHING`), `changeType` (`NEW`, `CHANGED`, `FIX`, `REMOVED`),
`transferMode` (`COPY` or `DELETE_AND_REUPLOAD`), `devNote`, `changelogInternal`.
Limits: 10 new requests per hour, 20 open requests per token.

### Changelog { #changelog }

| Call | Scope | Purpose |
|---|---|---|
| `GET`, `POST /changelog-entries` | `changelog:entries` | open lines of the next changelog; add one (`text`, `category`, `changeType`, `internal`) |
| `PATCH`, `DELETE /changelog-entries/{id}` | `changelog:entries` | change or drop a line |
| `GET`, `POST /panel-changelog` | `panel-changelog:write` | entries of the panel changelog (`title`, `category`, `version`, `body`; read-only `translations` per language tag, e.g. `{"de": {"title", "body"}}`) |
| `PATCH`, `DELETE /panel-changelog/{id}` | `panel-changelog:write` | change or delete one (`title`/`body` are the base text, translations stay) |

### Items, shops, buy-back and crafting { #inventory }

The same data and checks as on the pages of the panel, with the same workflow: saving makes a draft,
`generate-dev` writes the files to the work server and moves **all** drafts to testing, `publish` moves an
area to review and creates a deploy request. `publish` creates no request without paths: items whose target takes
them from the game database answer `409 DATABASE_ROUTE` (publish them on *Items in the game DB*), an area without a
file path on the server answers `422 NOT_CONFIGURED` ([file paths](items.md#file-paths)).

| Call | Scope | Purpose |
|---|---|---|
| `GET /items?q=&state=`, `GET /items/{name}` | `items:read` | list, one item with all fields |
| `POST /items`, `PATCH`/`DELETE /items/{name}` | `items:write` | create, change (`name` in the body renames), delete |
| `GET /shops`, `GET /shops/{shopKey}` | `shops:read` | shops with their rows |
| `POST /shops`, `PATCH`/`DELETE /shops/{shopKey}` | `shops:write` | create, change, delete |
| `GET /sellshops`, `GET /sellshops/{sellKey}` | `shops:read` | buy-back shops |
| `POST /sellshops`, `PATCH`/`DELETE /sellshops/{sellKey}` | `shops:write` | create, change, delete |
| `/crafting/categories`, `/crafting/recipes`, `/crafting/workbenches` (`GET`, `POST`, `GET`/`PATCH`/`DELETE …/{key or id}`) | `crafting:read` / `crafting:write` | categories, recipes, workbenches |
| `GET /inventory/status` | a read scope or an inventory scope | per area: what is draft, testing, review |
| `POST /inventory/generate-dev` | `inventory:generate-dev` | generate on the work server (at most 6 runs per hour) |
| `POST /inventory/publish` | `inventory:publish` | `{"area", "changelogMessage", …}`, area `ITEMS`, `SHOPS`, `SELLSHOPS` or `CRAFTING` |

Read an existing entry first: the answer names every writable field in exactly the form `POST` and
`PATCH` accept. Raw Lua fields need the permission to edit raw Lua; without it they are missing from the
answers (`rawLuaHidden: true`) and writing them gives `403 NO_PERMISSION`.

### txAdmin on test servers { #txadmin }

`{server}` is the `key` from `GET /txadmin/servers`. Live servers and unknown servers answer
`404 UNKNOWN_SERVER`, a test server without txAdmin access `422 NOT_CONFIGURED`. Each route also needs
the same txAdmin permission as in the browser.

| Call | Scope | Purpose |
|---|---|---|
| `GET /txadmin/servers` | `txadmin-test:read` | test servers with `key`, `name`, txAdmin configured or not |
| `GET /txadmin/{server}/status` | `txadmin-test:read` | running, state, next restart |
| `GET /txadmin/{server}/resources` | `txadmin-test:read` | resources with state |
| `GET /txadmin/{server}/console?chars=` | `txadmin-test:read` | end of the console |
| `GET /txadmin/{server}/logs/server`, `/logs/system?scope=` | `txadmin-test:read` | server log, txAdmin system or action log |
| `POST /txadmin/{server}/resources` | `txadmin-test:resources` | `{"action": "RESTART", "resource": "…"}`; also `START`, `STOP`, `ENSURE`, `REFRESH` |
| `POST /txadmin/{server}/console` | `txadmin-test:console` | `{"command": "…"}`, up to 2000 characters; `422 TXADMIN_REJECTED` when the panel's txAdmin account lacks "Console: Write" |
| `POST /txadmin/{server}/server` | `txadmin-test:control` | `{"action": "start"\|"stop"\|"restart", "confirmName": "<server name>"}`; stop and restart need the name |

## Limits and logging { #limits }

- 60 calls per minute and token, 20 txAdmin commands per minute, 20 folder listings per minute.
- Every call is logged with time, result and IP address; the owner sees the log of each token.

## Guide for AI tools { #ai-guide }

Under **Profile → API tokens** every team member can download a Markdown guide for AI tools. It is
generated for that person: it lists the scopes they may choose, the rules for working with a token, and
the API revision it was written for. It contains no token.
