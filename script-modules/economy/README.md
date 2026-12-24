# Script module: price catalogue

Panel module `economy` for the game resource `te_economy`: prices and category multipliers per server, with
revisions and rollback. It works on the same tables as the in-game menu and the console of `te_economy`; the panel
keeps no copy of its own.

- **Needs:** no other module. Off on a new installation; switch it on under Settings → Modules.
- **Rights:** `canViewEconomy`, `canEditEconomy`.
- **Panel database:** none (changes are logged in the panel's audit log).
- **Game database:** the tables of `te_economy`, per server with a game database; the page shows a hint while they are missing.
- **User guide:** `docs/handbook/economy.md`.
