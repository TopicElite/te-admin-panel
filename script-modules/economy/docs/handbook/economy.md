# Price catalogue

The price catalogue belongs to the script module **Price catalogue** (resource `te_economy`). It appears in the menu
once an administrator switches the module on.

## Price catalogue { #economy data-rights="canViewEconomy" }

Menu **Economy → Price catalogue**. te_economy keeps one price list for all scripts: every script reports its start
values, and you set your own prices and a multiplier per category. The panel keeps no copy of its own: it reads and
writes the tables of te_economy in the game database of the server you pick at the top. The in-game menu and the
console of te_economy write the same rows, so a change made in the game shows up here and the other way round.

| Tab | Content |
|---|---|
| **Prices** | Every key with start value, own price, the price in the game and its range; filter by category, resource, key or name, and whether it has an own price |
| **Categories** | The categories with their multiplier and its range |
| **Revisions** | Every change as a revision: time, author, comment and the values it changed |

**In game** is what te_economy answers: the base value (own price, else start value) times the category multiplier,
kept inside the range and rounded. Percentages, ratios and counts ignore the multiplier. A key marked *no start
value* is no longer reported by any script; its price stays, but it cannot be reset.

If te_economy is not running on the main server, or its tables are missing on the chosen server, a notice says so.
te_economy creates its tables at its first start.

### Changing prices { #economy-edit data-rights="canEditEconomy" }

- **Price**: *Edit* opens the page of a key. Enter the base value, inside the range its script reported, and a
  comment.
- **Reset**: drops the own price, so the start value of the script applies again.
- **Multiplier**: on the *Categories* tab, inside the range of the category.
- **Rollback**: on the *Revisions* tab, *Roll back* puts back every value the chosen revision had. It is saved as a
  new revision, so it can be rolled back as well. It is refused when the history since then is incomplete (a
  change made by SQL by hand without its history rows), and for a revision that does not exist or is already the
  current one.

If someone changed exactly this price or multiplier after you opened the page, in the game or here, nothing is saved: the
message names the current value and who changed it, and your input stays in the form. Save again to replace it. Changes of
other entries do not matter; only a rollback is refused after any newer change, because it would take that back too.

A range bounded on one side only reads *from 0* or *up to 10*, one without bounds *no limit*. Money amounts are shown
with two decimals in your language; in the input fields you type them plainly, with a dot or a comma.

Every save needs a comment and becomes a new revision with you as the author. te_economy loads it within seconds;
if the panel cannot reach the server's bridge, at the latest after 10 seconds. Every change is also in the panel's
log under *Settings → Log*.
