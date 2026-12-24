# Coin shop

The coin shop belongs to the script module **Coin shop** (resource `te_coinshop`). It appears in the menu once an administrator switches the module on.

## Coin shop { #coinshop data-rights="canViewCoinshop" }

Menu **FiveM data → Coin shop**. This is where you run the shop in which players buy vehicles with coins. Every
change reaches all players in the game within a few seconds, including shops that are open right now. The page
refreshes itself as soon as someone else changes something or a purchase happens in the game; if you are typing, a
notice with **Reload** appears instead.

| Tab | Content |
|---|---|
| **Vehicles** | Catalogue per category, with price, discount, stock and status |
| **Categories** | The shop's categories with order and publication |
| **Drops** | Scheduled releases with countdown |
| **Settings** | Shop open or closed, delivery garage, store link, test drive and its duration |
| **Tebex packages** | How many coins each Tebex package gives |
| **Vouchers** | Codes with coins, redemptions and expiry; below them all redemptions |
| **Purchases** | All purchases, searchable by character, vehicle or plate |
| **Accounts** | Find a character (name or identifier); the account page shows balance, orders and history |
| **Orders** | The latest orders from the panel to the server and their result |
| **Log** | Every change made in the panel |

!!! tip "Characters with the same name"
    If two characters share a name, check "Last in game" under **Accounts**. The most recently played one is on
    top.

### Running the shop { #coinshop-manage data-rights="canManageCoinshop" }

1. **Vehicles**: pick the category at the top. **+ Vehicle** adds one; **Edit** opens model (spawn name), name in
   the shop, category, image URL (with preview), price, discount with end date, stock (-1 = unlimited), trunk,
   **Test drive possible**, **Active (in shop)** and **Publish from**. To reorder, drag a row by its handle ⠿ and
   click **Save order**.
2. **Categories**: create, rename, switch on and off, give a publication time and sort by dragging. Only empty
   categories can be deleted.
3. **Drops**: select vehicles or categories, set the time under **Appears on** and click **Schedule drop**. Until
   then nobody sees them; afterwards they appear on their own, marked "New". Scheduled drops can be
   **Postponed**, published **Now** or **Withdrawn** (then switched off).
4. Edit and save **Settings** and **Tebex packages**.

!!! note "Reload in game now"
    You only need the button at the top right if someone changed something directly in the database. The panel
    sends its own changes to everyone automatically.

### Coins and vouchers { #coinshop-coins data-rights="canManageCoinshopCoins" }

- **Change coins** (account page): **Action** (**Give**, **Deduct**, **Set balance to**), number of coins and
  **Reason** (required, shown in the player's history), then **Place order**. The panel never books anything
  itself; it hands the order to the server. The result appears at the top and under **Orders from the panel**
  within a few seconds. If the server is not running, the order waits.
- **Create voucher** (**Vouchers** tab): code (empty = random), coins, **Redemptions** (how many players can use
  it; each only once, also with another character), optionally **Valid until** and a note. **Delete** removes a voucher.

!!! danger "Coins and vouchers are worth real money"
    Give a traceable reason for every change. Only an administrator grants this permission.

## Permissions { #rights }

| Group | Permission | Label | Explanation |
|---|---|---|---|
| Coin shop | `canViewCoinshop` | View coin shop (catalog, drops, accounts, history) | view the coin shop with accounts, jobs and log |
| Coin shop | `canManageCoinshop` | Manage coin shop (vehicles, categories, drops, settings, Tebex packages) | change catalog, drops, settings and packages, reload the shop in the game |
| Coin shop | `canManageCoinshopCoins` | Give coins and create vouchers (only an admin grants) | give, deduct or set a character's coins, create and delete vouchers; only an admin grants |

| Page (menu path) | Path | Permission |
|---|---|---|
| **FiveM data → Coin shop** | `/fivem/coinshop` | `canViewCoinshop` |
