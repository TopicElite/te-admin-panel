# Freizeit

Vier eigenständige Spiel-Resources aus dem Repository [te-scripts](scripts.de.md) für Beschäftigung neben der Arbeit:
Paintball, ein Einbruch und die Jagd. Sie brauchen kein Panel-Modul und sprechen Framework und alle anderen Skripte nur
über [te_bridge](bridge.de.md) an, laufen also unter ESX, QBCore und Qbox:

| Resource | Was sie tut | Tabellen |
|---|---|---|
| **te_arena** | Paintball: offene oder private Lobbys, zwei Teams, Runden mit Zeitlimit, Treffer bis zum Ausscheiden, Zuschauen, eine Live-Anzeigetafel in der Arena und eine Bestenliste; Übungsziele im Testmodus | `te_arena_stats`, `te_arena_matches` |
| **te_paintball_arena** | die Karte für te_arena: eine Halle unter dem Kortz Center mit Deckung (Fässer, Paletten, Sperrholzwände, Sandsäcke, eine Hütte, ein Turm) | keine |
| **te_humanelabs** | Einbruch ins Forschungslabor Humane Labs: ein Auftraggeber verkauft den Zugang, drei Wege hinein (Zugangskarte, Lüftungsschacht, Rolltor), eine Alarmstufe mit Wachtrupps in Wellen, Beute zum Fahrzeug tragen, ein Ankäufer; danach bleibt das Labor 72 Stunden zu | `te_humanelabs_state`, `te_humanelabs_cases` |
| **te_wildlife** | Wildtiere in Jagdgebieten, Jagd mit der Muskete und Ausnehmen, ein Wildhändler, Jagdlizenzen, ein Hehler, Ranger mit Meldungen zu Wilderei und Wildunfällen, eine Rangerstation mit Lizenzregister und Artenschutz | keine (Artenschutz im KVP des Servers) |

Die vollständige Beschreibung, Items und Einstellungen stehen im README jedes Ordners (englisch):
[te_arena](https://github.com/TopicElite/te-scripts/blob/main/te_arena/README.md),
[te_paintball_arena](https://github.com/TopicElite/te-scripts/blob/main/te_paintball_arena/README.md),
[te_humanelabs](https://github.com/TopicElite/te-scripts/blob/main/te_humanelabs/README.md),
[te_wildlife](https://github.com/TopicElite/te-scripts/blob/main/te_wildlife/README.md).

## Installieren

Die Archive aus ihren [Releases in te-scripts](scripts.de.md#install) neben `te_bridge` entpacken und die gewünschten
danach starten. te_arena braucht seine Karte und startet nach ihr:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_paintball_arena
ensure te_arena
ensure te_humanelabs
ensure te_wildlife
```

Jede braucht te_bridge 1.2.0 oder neuer (te_paintball_arena ist nur eine Karte). Die Tabellen entstehen beim ersten Start. Einstellungen: die Zeilen, die du änderst, aus `config.default.lua` in eine
`config.lua` daneben kopieren; sie ist reine Daten (Punkte sind Tabellen wie `{ x = , y = , z = , w = }`, kein
`vector4`). Texte gibt es auf Englisch und Deutsch (`Locale = "en"` oder `"de"`).

## Was sie von te_bridge nehmen

| Bereich | te_arena | te_humanelabs | te_wildlife |
|---|---|---|---|
| Framework (Spieler, Job, Geld, Items) | ✓ | ✓ (auch Einsatzkräfte im Dienst) | ✓ (auch Ranger im Dienst) |
| `target` | ✓ Eingang und Terminal | ✓ | ✓ Kadaver und Händler |
| `hud`, Bedürfnisse | ✓ HUD aus, Hunger/Durst bleiben in der Arena gleich | | |
| Inventarsperre | ✓ während einer Runde | | |
| `voice` (Funk) | ✓ Teamfunk (mit pma-voice oder mumble-voip ersetzt er den Funkkanal des Spielers für das Spiel) | | |
| `anticheat` | ✓ Schonfrist bei Teleports | | |
| `notify` | ✓ | ✓ | ✓ |
| `progress` | | ✓ | ✓ |
| `minigame` | | ✓ Schacht, Kameras, Kühlraum | |
| `dispatch` | | ✓ stiller Alarm | ✓ Wilderei und Wildunfälle |
| `duty` | | ✓ | ✓ |
| `licenses` | | | ✓ Jagd- und Angellizenz, Register |
| `log` | | ✓ | ✓ |

Ohne Skript für einen optionalen Bereich läuft die Resource ohne diesen Teil weiter: ohne Sprach-Skript kein Teamfunk,
ohne Minispiel-Skript gehen Schacht, Kameras und Kühlraum im Labor nicht, ohne Lizenz-Skript kann jeder
Wild verkaufen, Waffen brauchen das Lizenz-Item (siehe [Jagdlizenz](#jagdlizenz)). Bereiche und ihre Anbieter:
[te_bridge](bridge.de.md) und die [Bridge-Schnittstelle](bridge-api.de.md).

## Items

te_humanelabs und te_wildlife bringen ihre Items in `install/items/` mit: `ox_inventory.lua` für ox_inventory (auch
Qbox und ESX mit ox_inventory), `esx.sql` für das eigene Inventar von ESX und `qbcore.lua` für
`qb-core/shared/items.lua`. Die eintragen, die dein Server noch nicht hat; fehlende Items nennt die Konsole beim
Start. Item-Bilder sind nicht dabei. Mit dem Panel legst du sie stattdessen unter **FiveM-Konfiguration → Items** an
([Items aus der Datenbank](items.de.md)). te_humanelabs braucht für das Beladen eines Fahrzeugs ein Inventar mit
Kofferräumen (ox_inventory, qb-inventory 2.x). te_arena bringt seinen Markierer als gestreamte Waffe mit (`WEAPON_PAINTBALL`).

## Jagdlizenz

Der Block `LicenseRule` in der Config von te_wildlife legt fest, wer eine Jagdlizenz braucht und was als eine zählt.
Wildhändler und Wilderei-Meldung nutzen dieselbe Regel. Der Standard:

| Was | Einstellung | Server mit Lizenz-Skript (QBCore, Qbox, ESX mit esx_license) | Server ohne |
|---|---|---|---|
| Munition und andere Ausrüstung kaufen | `needs.buy = 'script'` | mit Lizenz | alle |
| Wild an den Händler verkaufen | `needs.sell = 'script'` | mit Lizenz | alle |
| Waffen kaufen (`WEAPON_…`, auch das Messer) | `needs.weapons = 'always'` | mit Lizenz | mit Lizenz (dem Item) |
| Jagen ohne Wilderei-Meldung | `needs.hunting = 'always'` | mit Lizenz | mit Lizenz (dem Item) |

- `needs.*`: `'always'` (immer), `'never'` (nie) oder `'script'` (nur auf einem Server mit Lizenz-Skript). `required = false`
  schaltet Lizenzen ganz ab.
- `source`: `'license'` = die Lizenz des Lizenz-Skripts, `'item'` = ein Item im Inventar, `'any'` (Standard) = eins von
  beiden. `name` ist die Lizenz im Skript (`hunting`), `item` das Item (`hunting_license`).
- `borrowed = false`: Ein Item, das auf einen anderen Charakter ausgestellt ist, zählt nicht. Ein Item ohne Namen (aus einem
  anderen Shop oder in einem Inventar ohne Metadaten wie dem eigenen von ESX) zählt immer.
- Ein Eintrag in `Shop.equipment` kann abweichen: `license = false` braucht nie eine, `license = 'hunting'` oder `'fishing'`
  braucht immer diese.
- `instead` in einem Eintrag nennt andere Item-Namen für dieselbe Sache; verkauft wird der erste, den dein Inventar kennt
  (`ammo-musket`, auf QBCore `shotgun_ammo`). Was das Inventar nicht kennt, wird nicht angeboten, die Konsole nennt es.
- Der Händler öffnet, sobald ein Spieler irgendetwas mit ihm handeln darf; Gesperrtes sagt, was fehlt.
- `Shop.access = 'ranger'` bedient nur die Jobs aus `Ranger.jobs` und fragt nach keiner Lizenz.

Ältere Einstellungen gelten weiter: `Shop.withoutLicenseScript` (`'everybody'`, `'nobody'`) geht beim Händler auf einem Server
ohne Lizenz-Skript vor, `Hunting.requireLicense = false` erlaubt die Jagd ohne Lizenz.

**Vergeben:** `/huntinglicense <Server-ID>` stellt die Lizenz aus, `/huntinglicense <Server-ID> remove` zieht sie ein (deutscher
Name `/jagdschein`, auch in der Konsole, ACE `command.huntinglicense`). Der Spieler muss online sein. Mit Lizenz-Skript
landet die Lizenz dort, sonst bekommt der Spieler das Item mit seinem Namen. `remove` nimmt auch die eigenen Items des
Spielers; ein Item, das jemand anderes bei sich hat, bleibt dort. Das Lizenzregister der Rangerstation kennt nur, was ein
Lizenz-Skript auflistet, nie Items.

| Server | Was vorzubereiten ist |
|---|---|
| QBCore, Qbox | nichts: Die Lizenz ist `licences.hunting` in den Charakter-Metadaten. Auf Qbox kann auch die Polizei sie vergeben: `hunting = true` bei `validLicenses` von qbx_police, dann `/grantlicense <id> hunting` |
| ESX mit esx_license | die Lizenzart einmal: `INSERT INTO licenses (type, label) VALUES ('hunting', 'Jagdlizenz');`, danach `esx_license` neu starten |
| ESX ohne esx_license | das Item aus `install/items/esx.sql` (mit ox_inventory aus `ox_inventory.lua`) |
| ein anderes Lizenz-Skript | in `integrations.licenses` von te_bridge eintragen (`export:<resource>:<funktion>`). te_bridge kann es dann nur fragen, der Befehl gibt also das Item aus; zum Ausstellen braucht es einen Anbieter mit `grant` und `revoke` in `custom/` von te_bridge |

Beispiele für `te_wildlife/config.lua`:

```lua
-- QBCore/Qbox: die Lizenz ist eine Karte in der Tasche, verkaufen darf jeder
return { LicenseRule = { source = 'item', needs = { buy = 'never', sell = 'never' } } }
```

```lua
-- ESX mit esx_license: nur die Lizenz des Skripts zählt, für alles
return { LicenseRule = { source = 'license', needs = { buy = 'always', sell = 'always' } } }
```

```lua
-- gar keine Lizenzen, auf jedem Framework
return { LicenseRule = { required = false } }
```

## Befehle

| Resource | Befehl (deutscher Name) | Wer |
|---|---|---|
| te_arena | `/paintball` (`/paintballmenue`): öffnet das Lobby-Menü wieder | alle in der Lobby |
| te_arena | Testmodus mit Übungszielen | ACE `te_arena.test` |
| te_humanelabs | `/humanelabs` (`/laborstatus`), `/humanelabsreset` (`/laborzuruecksetzen`), `/humanelabsstop` (`/laborstopp`), `/humanelabspoint` (`/laborpunkt`) | ACE `command.<englischer Name>` |
| te_wildlife | `/wildlife` (`/wildtiere`), `/wildlifezones` (`/wildzonen`), `/wildlifepoint` (`/wildpunkt`); `/huntinglicense <Server-ID> [remove]` (`/jagdschein`); Konsole `wildlife_logtest` (`wildtiere_logtest`) | ACE `command.<englischer Name>` |

Der englische Name gilt immer, der deutsche mit `Locale = "de"`; das ACE des englischen Namens deckt beide ab. Eigene
Namen gehören in `Commands` der jeweiligen Resource: [Befehlsnamen](bridge.de.md#befehlsnamen).

## Hinweise

- **Schwarzgeld**: Der Hehler von te_wildlife (`Fence.account`) sowie Kontakt und Käufer von te_humanelabs
  (`Contract.account`, `Buyer.account`) nutzen `black`. QBCore und Qbox haben kein solches Konto: dort `cash` oder `bank`
  eintragen. Bis dahin behält der Spieler seine Ware, eine Meldung sagt es, die Konsole nennt die Einstellung.
- **te_arena** lässt Spieler nur am Eingang eine Lobby öffnen oder betreten (`EntranceReach`). Wer die Arena anders
  verlässt (Admin, Krankenhaus), verlässt nach `OutsideSeconds` auch die Lobby.
- **Karten**: Nur te_arena braucht eine zusätzliche Karte, te_paintball_arena. te_humanelabs nutzt das Labor des Spiels
  selbst, te_wildlife steht am Sheriffbüro in Paleto Bay und draußen. Verändert eine eigene Karte deines Servers das
  Labor oder das Büro, die Punkte in der Config neu setzen (`/humanelabspoint`, `/wildlifepoint` geben deine Position
  aus).
- **te_paintball_arena**: Die gestreamten Dateien verweisen in den Binärdateien über Namen und Hash aufeinander. Nur
  gemeinsam umbenennen und die Einstellung `Assets` von te_arena mitziehen.
- **te_wildlife** exportiert `HasLicense(source | characterId, type)` (`hunting` folgt `LicenseRule`) und `IsProtected(speciesId)` für andere
  Skripte. Waffen vom Wildhändler bekommen eine Seriennummer und landen in einem Waffenregister, wenn te_bridge eines
  kennt.
- **te_humanelabs** prüft die Ergebnisse seiner Minispiele auf dem Server. Der Auftraggeber verkauft nur, wenn genug
  Polizei im Dienst ist (Einstellung in seiner Config).
