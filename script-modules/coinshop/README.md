# Script module: coin shop

Panel module `coinshop` for the game resource `te_coinshop`: vehicles for coins, categories, drops, settings, Tebex
packages, vouchers, and players' coin accounts (changed only through orders the resource books).

- **Needs:** no other module. Off on a new installation; switch it on under Settings → Modules.
- **Rights:** `canViewCoinshop`, `canManageCoinshop`, `canManageCoinshopCoins` (only an administrator grants the last).
- **Panel database:** `coinshop_action_log` (`src/main/resources/db/changelog/modules/coinshop.yaml`).
- **Game database:** the tables of `te_coinshop`; the page shows a hint while they are missing.
- **User guide:** `docs/handbook/coinshop.md`.
