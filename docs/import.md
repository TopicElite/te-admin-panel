# Import

The import area (**Administration → Import**, `/import`) takes over players and sanctions from other
systems: txAdmin, the Discord server and CSV/JSON files (also for bans exported from an anti-cheat). It is
meant for the first setup and for later additions; the running Discord sync and the anti-cheat feed stay in
their own modules.

It needs the module **Import** (`import`, needs *Sanctions*) and the permission **Import data**
(`canImportData`). Only an administrator grants that permission; administrators have it anyway.

## How an import runs

1. **Choose a source** and upload a file or pick a server.
2. **Preview (dry run).** For each kind of entry the panel shows how many are *new*, *already there*,
   *not matchable*, a *conflict* (see Rules) and *left out by the options*, with a few examples each
   (three identifiers per example, the Discord one first, the rest as "+N more"). Nothing is written yet. When the
   source holds nothing, the preview says so and the import cannot be started. When nothing in it is new
   (for example the same txAdmin file uploaded again), the preview says that too and the button reads
   **Update known players**: such a run creates nothing and only adds missing identifiers, names and the
   higher play time to players the panel knows; the preview counts how many of them get new identifiers.
3. **Options.** Which kinds of entries; only active sanctions (not revoked, not expired); a date range
   (entries without a date drop out when a range is set); a prefix for every reason (filled in per
   source, e.g. `[Import txAdmin]`; an emptied field means no prefix); the team member who stands in as author when the source author is unknown; and
   whether to take the author from the source when they are a team member of the panel.
4. **Run.** The import runs in the background, one entry at a time; the page shows the progress. A broken
   entry is noted in the protocol and skipped. Only one import runs at a time.
5. **Batch.** Every run is kept as a batch with its counters and protocol; the protocol always ends with a line
   that sums up the counters, and options and protocol show in the reader's language. The panel's own words in
   imported reasons ("No reason given", "Author in txAdmin: …", "Revoked in …") are written in the system
   language, because Discord and the game show them too. **Undo** deletes everything the
   batch created — sanctions, notes, new players and added identifiers. What existed before stays. To
   confirm, type the number of created entries.

Undo keeps what is in use by now and names it in the protocol: players who have joined the game server or
logged into the panel since, and rows the database still needs (for example a ban copied for ban evasion).
Play time, first join and names that a run merged into existing players are not reset.

**Last join stays empty after an import**, even where txAdmin knows when a player was last online. The panel sets
it only when the player joins the game server; that is how undo tells a player who has played since the import
(kept) from one who only came from the import (deleted). It fills in with the next join.

## Rules

- **The import writes only into the panel.** Bans do not go to the game server, the anti-cheat or Discord.
  Use the normal sanction functions afterwards if you want that. Lifting an imported ban that carries an
  anti-cheat ban id later sends the unban to the anti-cheat, for bans and temporary bans alike.
- **Players are matched only by identifiers** (`license`, `license2`, `discord`, `steam`, `fivem`, `xbl`,
  `live`), never by name. An entry without a match creates a new panel user when it carries a Discord id —
  every panel user is a Discord user. Without a Discord id it is *not matchable*: the batch log names each
  such entry with its id in the source, the player name and its identifiers (the first 100 per run). Add the
  player's license or Discord id to the source and run the import again — what is already there is skipped,
  or create the player first (for example by importing txAdmin) so that the license is known. An entry with
  `discord:0` or a negative Discord id is *invalid*: the preview shows it separately and the run skips
  the whole entry (no player, no sanction; the batch counts it as not matchable and names it in its log).
- **License and Discord id decide.** They stand for one person each. `license2`, Steam, FiveM (Cfx.re),
  Xbox and Microsoft ids can be shared — two players on one Cfx.re account happen in real data — so they
  only match an entry that carries neither a license nor a Discord id, and only when exactly one player
  fits. An entry whose own Discord id is new to the panel is a new player, even if it shares such an id
  with someone. When the identifiers of an entry point to different players (its license to one, its
  Discord id to another; or a shared id to several), it is a *conflict*: the preview shows it separately
  and the run skips it (the batch counts it as not matchable and names it in its log). A sanction is
  always put on exactly one player.
- **No duplicates.** Every imported entry remembers its source and its id in that source. A second run of
  the same data skips what is already there. Bans and warnings that came from txAdmin or the anti-cheat
  before the import area existed count as already there, too.
- Uploads: at most 64 MB per file, text only (JSON or CSV). A reverse proxy in front of the panel needs at
  least the same body size (nginx: `client_max_body_size 70M`).

## Sources

### txAdmin

Players (identifiers, name, play time, note), bans, temporary bans and warnings from txAdmin's
`playersDB.json` (`txData/<profile>/data/playersDB.json`). With `admins.json`
(`txData/<profile>/admins.json`) the panel maps txAdmin admin names to team members by their Discord id;
the mapping is kept and also used for txAdmin bans that arrive live from the game server.

- **Upload** both files, or
- **read them from a server**: the server needs file access (local or SSH) and its *txAdmin profile*
  folder under **Settings → Servers**. Left empty, the panel uses `default` next to the data folder when
  that lies directly in a folder named `txData` (txAdmin's own layout).

### Discord

Bans of the Discord server with their reason, and running timeouts, as Discord sanctions in the player
files. Who banned and when comes from the audit log, which Discord keeps for 45 days only; the preview says
how many bans come without a known author. The bot needs *Ban Members* and *View Audit Log*.

### Anti-cheat bans

New anti-cheat bans reach the panel on their own while the game server runs (module *Sanctions*).
For older bans, export them from the anti-cheat and use the file import below; map the ban id to the field
**Anti-cheat ban ID** so that unbanning reaches the anti-cheat. The id is kept on permanent and temporary
bans and shown in the player's record (*Anti-cheat ID*).

### File (CSV or JSON)

Bans, warnings or notes from other systems. CSV with `;`, `,` or tab as separator and a header row, or JSON
as a list of objects (or an object holding such a list; nested fields become `a.b`). After the upload you
map columns to fields:

| Field | Meaning |
|---|---|
| Unique id | Id of the entry in the other system. Without it, rows are told apart by their content |
| Identifiers | Several identifiers with prefix in one column (`license:…, discord:…`) |
| License, License 2, Discord, Steam, FiveM, Xbox Live, Microsoft Live | One identifier each; the prefix is added when missing |
| Player name | Shown in the preview only, never used for matching |
| Reason / text | Reason of the sanction, text of the note |
| Author (name), Author (Discord id) | The author; only the Discord id maps to a team member |
| Time, Expiry, Revoked, Revoked at | Epoch seconds or milliseconds, ISO 8601, or `dd.MM.yyyy[ HH:mm[:ss]]` (panel time zone) |
| Anti-cheat ban id | Kept on the ban (also on a temporary ban) so that unbanning reaches the anti-cheat |

A ban row with an expiry becomes a temporary ban. The *source name* (e.g. `oldpanel`) becomes part of every
entry's id, so two systems with the same row ids do not collide. Mappings can be saved under a name.
**Download** next to a saved mapping gives a JSON file that carries the name; under **Load a mapping (file
or JSON)** you choose that file on another panel (or paste its JSON). Without a name typed in, the name from
the file is used; a mapping with the same name is replaced.
