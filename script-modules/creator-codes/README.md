# Script module: creator codes

Panel module `creator-codes` for the game resource `te_creatorcode`: streamers' creator codes that new players
redeem in the game, rewards per tier, and a log of every change.

- **Needs:** the module `twitch` (streamers and their tier); the money of the rewards is read from
  the game tables of `te_economy` when present. Off on a new
  installation; switch it on under Settings → Modules.
- **Right:** `canManageCreatorCodes` (create, rename and delete codes, rewards). Whoever has it also sees the Twitch
  pages.
- **Panel database:** `creator_code_action_log` (`src/main/resources/db/changelog/modules/creator-codes.yaml`).
- **Game database:** the tables of `te_creatorcode`; the panel shows a hint while they are missing.
- **User guide:** `docs/handbook/creator-codes.md`.
