# Wirtschaft

Spiel-Resources aus dem Repository [te-scripts](scripts.de.md), rund um Geld, Coins und Waren.
Framework und alle anderen Skripte sprechen sie nur über [te_bridge](bridge.de.md) an, laufen also unter ESX, QBCore
und Qbox. te_economy, te_coinshop und te_creatorcode haben ein optionales Skript-Modul im Panel; te_banking, te_sellshop
und te_crafting laufen über ihre Config-Dateien:

| Resource | Was sie tut | Panel-Modul | Tabellen |
|---|---|---|---|
| **te_economy** | ein Preiskatalog für alle Skripte: Skripte melden Startwerte, du änderst Preise und Kategorie-Multiplikatoren live im Spiel, an der Konsole oder im Panel; Geldfluss-Statistik aus den Buchungen von te_bridge | Preiskatalog (`economy`) | `te_economy_*` |
| **te_coinshop** | Fahrzeuge gegen Coins: Spieler kaufen Coins in deinem Tebex-Shop (oder bekommen Gutscheincodes), lösen sie im Spiel ein und geben sie in einem Showroom mit Probefahrt aus | Coin-Shop (`coinshop`) | `te_coinshop_*` |
| **te_creatorcode** | Creator Codes: Ein neuer Spieler löst einmal den Code eines Streamers ein, Spieler und Streamer bekommen die Belohnungen der Stufe des Streamers (Geld, Items, ein Fahrzeug, Coins) | Creator Codes (`creator-codes`, braucht Twitch) | `te_creatorcode_codes`, `te_creatorcode_redemptions`, `te_creatorcode_pending`, `te_creatorcode_rewards` |
| **te_banking** | eine Bank: Privat-, Gemeinschafts- und Firmenkonten, Kontoauszug, Überweisungen, Rechnungen, Daueraufträge, Geldautomaten mit PIN, Bonität, Pfändung; Anbieter der te_bridge-Bereiche `banking`, `society`, `billing` | — (Config-Datei) | `te_banking_*` |
| **te_sellshop** | Händler, die Spielern an festen Orten Gegenstände abkaufen, Auszahlung bar, als Schwarzgeld oder aufs Konto; optional Job-Regeln, Öffnungszeiten, Limits und dynamische Preise | — (Config-Datei) | `te_sellshop_counters`, `te_sellshop_sales`, `te_sellshop_pending` |
| **te_crafting** | Werkbänke: Spieler stellen aus Zutaten Gegenstände her, in einer persönlichen Warteschlange, die Neustarts übersteht; abgeholt wird an der Werkbank | — (Katalog in der Config-Datei) | `te_crafting_orders` |

te_creatorcode stammt von **mrenvi** und **TopicElite**. Die vollständige Beschreibung, Befehle und Exports stehen im
README jedes Ordners (englisch): [te_economy](https://github.com/TopicElite/te-scripts/blob/main/te_economy/README.md),
[te_coinshop](https://github.com/TopicElite/te-scripts/blob/main/te_coinshop/README.md),
[te_creatorcode](https://github.com/TopicElite/te-scripts/blob/main/te_creatorcode/README.md),
[te_banking](https://github.com/TopicElite/te-scripts/blob/main/te_banking/README.md),
[te_sellshop](https://github.com/TopicElite/te-scripts/blob/main/te_sellshop/README.md),
[te_crafting](https://github.com/TopicElite/te-scripts/blob/main/te_crafting/README.md).

## Installieren

Die Archive aus ihren [Releases in te-scripts](scripts.de.md#install) neben `te_bridge` entpacken und danach starten,
te_economy vor den Skripten, die dort Preise abfragen, te_creatorcode nach te_coinshop (Coin-Belohnungen):

```cfg
ensure oxmysql
ensure te_bridge
ensure te_economy
ensure te_coinshop
ensure te_creatorcode
ensure te_banking
ensure te_sellshop
ensure te_crafting

set sv_tebexSecret "dein-tebex-geheimschluessel"   # set, nie setr
add_ace group.admin te_coinshop.admin allow
add_ace group.admin command.economy allow
add_ace group.admin command.crafting_orders allow
add_ace group.admin command.crafting_cancel allow
```

Jede von ihnen braucht te_bridge 1.2.0 oder neuer und oxmysql. Die Tabellen entstehen beim ersten Start.
Einstellungen: die Zeilen, die du änderst, aus `config.default.lua` in eine `config.lua` daneben kopieren (te_banking,
te_sellshop und te_crafting haben beide in `config/`). Texte gibt es auf Englisch und Deutsch (`locale`).

## Im Panel

Die Module unter *Einstellungen → Module* einschalten ([Module](modules.de.md)). Sie lesen und schreiben die
Spiel-Datenbank des Hauptservers; die Resource muss ihre Tabellen dort also schon angelegt haben.
te_banking (`settings`), te_sellshop (`merchants`) und te_crafting (`catalog`) haben kein Modul; mit te_bridge 1.2.0
stehen ihre Blöcke nach dem Start der Resource als JSON auf [Live-Konfiguration](handbook/game-content.de.md#live-config),
und eine dort veröffentlichte Revision hat Vorrang vor der Datei, ohne Neustart.

- **Coin-Shop** (`coinshop`): Katalog, Preise, Rabatte, Bestand, Coin-Pakete, Gutscheine und Live-Einstellungen,
  direkt in die Tabellen von te_coinshop in der Spiel-Datenbank geschrieben; eine Änderung ist nach Sekunden im Spiel.
  Coins bucht das Panel nie selbst: Es legt einen Auftrag in `te_coinshop_actions` ab, te_coinshop bucht ihn.
  Handbuch: [Coin-Shop](handbook/coinshop.de.md).
- **Creator Codes** (`creator-codes`, unter Twitch): Codes, Stufen und Belohnungen je Streamer, mit den Einlösungen.
  Handbuch: [Creator Codes](handbook/creator-codes.de.md).
- **Preiskatalog** (`economy`): Preise und Kategorie-Multiplikatoren von te_economy auf jedem Server mit Spiel-
  Datenbank, mit Revisionsliste und Rollback. Er schreibt dieselben Tabellen und Revisionen wie das Menü im Spiel und
  die Konsole, eine Änderung im Spiel erscheint also im Panel und umgekehrt; jede Änderung braucht einen Kommentar
  und wirkt binnen Sekunden. Handbuch: [Preiskatalog](handbook/economy.de.md).

Die Resources laufen auch ohne Panel; dann pflegst du sie über ihre Config und ihre Konsolen- und Admin-Befehle:

- **te_coinshop**: der Ausstellungsraum aus `catalog` und die Tebex-Pakete aus `packages` seiner `config.lua`. Beide
  kommen beim Start nur in ihre Tabellen, solange diese leer sind; hat eine Tabelle Zeilen (aus der Config, dem Panel
  oder per SQL), gilt die Tabelle und nichts wird überschrieben. Coins mit `/coinshop_give`, `/coinshop_remove`,
  `/coinshop_set`, `/coinshop_coins`, Gutscheine mit `/coinshop_code`, `coinshop_reload` und `coinshop_release` in
  der Konsole; die Live-Einstellungen kommen aus der Config. Einzelheiten unter [te_coinshop](#te_coinshop).
- **te_creatorcode**: Codes mit den Konsolenbefehlen `creatorcode_add <Code> <Twitch-Name> <Discord-ID> <Stufe>`,
  `creatorcode_remove <Code>` und `creatorcode_list` (auch für Spieler mit dem ACE `command.<Name>`); Belohnungen aus
  `seedRewards`, das `te_creatorcode_rewards` einmal beim Anlegen der Tabelle füllt, danach per SQL in dieser Tabelle.
- **te_economy**: Preise kommen aus den Startwerten; ändern mit dem Menü `/economy` im Spiel, an der Konsole
  (`economy set`, `economy reset`, `economy rollback`) oder per SQL (unten).

## te_economy

- **Startwerte**: Skripte, die den Katalog nutzen (te_mechanic, te_garage, te_housing, te_phone, te_creatorcode …),
  melden beim Start ihre Preise mit ihren eigenen Standardwerten. Diese Startwerte gelten so, wie sie sind; eine
  frische Installation braucht also keine Einrichtung. Ohne te_economy nehmen diese Skripte ihre Config.
- **Menü im Spiel**: `/economy` (deutsch `/wirtschaft`) für Spieler mit dem ACE `command.economy`
  (`add_ace group.admin command.economy allow`). Es zeigt jeden Schlüssel mit Startwert und eigenem Preis, gefiltert
  nach Kategorie, Resource und Suchtext; es ändert Preise und Multiplikatoren der Kategorien, setzt einen Preis auf
  den Startwert zurück und rollt auf eine frühere Revision zurück. Jede Änderung braucht einen Kommentar (3 bis 255
  Zeichen) und wird eine neue Revision mit Autor und Zeit (`te_economy_revision`, die Werte in `te_economy_change`);
  sie wirkt sofort und wird über te_bridge protokolliert (Team-Aktion `economy`). Der Server prüft das Recht, min/max
  des Startwerts, den Bereich des Multiplikators und eine Ratenbegrenzung.
- **Admin-Werkzeug**: te_bridge listet das Menü zusätzlich (Bereich `admin`): im Hub `/teadmin` und, solange te_staff
  läuft, als Punkt *Preiskatalog* seiner unteren Leiste, wo der Katalog im Fenster von te_staff erscheint (dieselbe
  Seite, ohne eigenen Fensterrahmen). te_economy braucht te_staff nicht. Die ACE
  `command.economy` öffnet es immer; `staffRight` in `config.lua` lässt zusätzlich ein Recht von te_staff zählen, solange
  te_staff läuft (ein IC-Recht wie `"changemoney"` oder `"*"` für die Panel-Gruppe mit allen IC-Rechten; Standard
  `false`) im Hub und in der Leiste von te_staff; der Befehl `/economy` selbst braucht immer die ACE. Jede Anfrage des
  Menüs prüft auf dem Server dieselbe Regel ([Admin-Werkzeuge](bridge-api.de.md#admin-tools)).
- **Preis in der Konsole ändern**: `economy set <Schlüssel> <Wert> [Kommentar]` (der Schlüssel braucht einen
  Startwert oder einen eigenen Preis, der Wert bleibt in min/max des Startwerts), `economy reset <Schlüssel>
  [Kommentar]` (zurück zum Startwert), `economy multiplier <Kategorie> <Wert> [Kommentar]` und `economy rollback
  <Revision> [Kommentar]`. Jeder schreibt eine neue Revision (`applied_by = console`) und wirkt sofort. Per SQL: seine
  Zeile aus `te_economy_seed` mit deinem Wert nach `te_economy_item` kopieren, dann `te_economy_state.revision` um eins
  erhöhen; te_economy lädt innerhalb von 10 Sekunden neu. Skripte, die Preise zwischenspeichern, folgen über den State
  Bag `economyRev`. Das SQL dazu steht im README.
- **Kategorien**: je Kategorie eine Zeile in `te_economy_category` mit einem Multiplikator für alle ihre Preise
  (Werte in `pct`, `ratio` und `count` ignorieren ihn). Jeder Startwert legt die Zeile seiner Kategorie mit
  Multiplikator 1 an, wenn sie fehlt. Ein Eintrag, dessen Kategorie keine Zeile hat (von Hand geschrieben), stoppt das
  ganze Neuladen: te_economy behält die bisherigen Preise und nennt den Grund in der Server-Konsole.
- **Konsole**: `economy` (deutsch `wirtschaft`) zeigt Revision und Anzahlen, `economy price <Schlüssel>`,
  `economy prices <Präfix>`, `economy multiplier <Kategorie>`, `economy reload`, `economy set`, `economy reset`,
  `economy rollback`. Ein Spieler mit dem ACE bekommt stattdessen das Menü.
- **Geldfluss**: einmal pro Minute je Stunde, Resource, Grund und Konto (`te_economy_flow_hourly`) und je Tag und
  Charakter (`te_economy_char_daily`), aus den Buchungen, die te_bridge meldet (Bereich `banking`: te_banking, ein
  anderes Bank-Skript oder `qb-core`). Aufbewahrt `flowKeepDays` Tage (Standard 30), aus mit `flowEnabled = false`.
- **te_bridge-Bereich `prices`**: Solange te_economy läuft, wählt te_bridge es unter `auto`; te_banking
  (`priceSource = 'auto'`, der Standard) und te_sellshop (`priceSource = true`) melden ihre Startwerte dort und lesen ihre Preise
  von dort. Ihre Schlüssel bekommen eine eigene Kategorie: aus `te_banking:sharedAccount` wird
  `te_banking.shared_account` (Kategorie `te_banking`, camelCase wird snake_case), aus einem Item-Namen wie
  `goldchain` wird `items.goldchain` (Kategorie `items`). Ändern wie jeden anderen Schlüssel
  (`economy set items.goldchain 200`); der Multiplikator von `items` skaliert alle Item-Preise auf einmal. Diese
  Preise sind ganze Dollar (Einheit `usd`).

## te_coinshop

- **Katalog ohne Panel**: `catalog` in der Config, Kategorien mit ihren Fahrzeugen (`model`, `label`, `price`,
  optional `discount`, `stock`, `storage`, `image`, `testdrive`, `enabled`). Kommt nur in
  `te_coinshop_categories`/`te_coinshop_items`, solange beide leer sind; für eine geänderte Liste beide Tabellen leeren
  (`DELETE FROM te_coinshop_items; DELETE FROM te_coinshop_categories;`) und neu starten.
- **Tebex**: Pakete in Tebex anlegen und ihre IDs mit der Coin-Menge im Panel eintragen, ohne Panel in `packages` der
  Config (`{ id = <Paket-ID>, label = "1000 Coins", coins = 1000 }`, kommt in `te_coinshop_packages`, solange die
  leer ist; einzelne Zeilen auch per SQL). Spieler lösen die
  Transaktions-ID im Spiel ein (Präfix `tebex.prefix`, Standard `tbx-`); sie muss `Complete` sein, jede ID wird
  einmal gutgeschrieben. te_bridge schickt die Anfrage an Tebex und liest `sv_tebexSecret`; te_coinshop stellt selbst
  keine HTTP-Anfrage.
- **Shop**: `/coinshop` (deutsch `/muenzshop`) öffnet ihn; ein geschlossener Shop ist nur für das ACE
  `te_coinshop.admin` offen. Probefahrten laufen in einem eigenen Routing-Bucket für `testDrive.seconds`, danach kommt
  der Spieler zurück zum Start.
- **Admin-Befehle** (ACE `te_coinshop.admin` oder Konsole): `/coinshop_give`, `/coinshop_remove`, `/coinshop_set`,
  `/coinshop_coins`, `/coinshop_code`, `coinshop_reload`; nur Konsole `coinshop_release <Tebex-ID> <Grund>`.
- **Logo**: eine Datei in `web/assets/`, eine eigene Zeile `'web/assets/<datei>'` in `files` der `fxmanifest.lua`, der
  Dateiname in `brand.logo` (oder dort eine vollständige URL).
- Gekaufte Fahrzeuge kommen über te_bridge in die Fahrzeugtabelle des Frameworks, Schlüssel und Tank über ihre
  Bereiche `keys` und `fuel`.
- **Lackierung**: `vehiclePaint` in der Config (Standard Metallic-Weiß) ist der Lack gekaufter Fahrzeuge und der
  Probefahrt.
- **Liefergarage**: In `garage` der Config (oder im Panel) steht, wo ein gekauftes Fahrzeug wartet. Leer: eine
  öffentliche Garage des laufenden Garagen-Skripts (te_garage, qb-garages, qbx_garages, esx_garage 2); der Shop nennt
  sie. Für jedes andere Garagen-Skript einen Namen eintragen, wie das Skript ihn speichert, sonst gehört das Fahrzeug zu
  keiner Garage.

## te_creatorcode

- `/creatorcode <Twitch-Name>` (deutsch `/codeeinloesen`) löst ein, ohne Namen öffnet sich ein Eingabedialog. Einmal
  je Spieler (Rockstar-Lizenz; mit `redeemPer = "character"` mit jedem Charakter), nie der eigene Code, nur unter `maxPlaytimeHours` Spielzeit und mit `requireImmigration` erst nach der
  Einreise (te_bridge muss ein Einreise-Skript kennen; unbekannt = abgelehnt).
- `/creatorstats` (deutsch `/creatorstatistik`) zeigt einem Streamer, wie oft sein Code eingelöst wurde (Abgleich
  über Discord).
- **Codes ohne Panel** (Konsole oder ACE `command.<Name>`): `creatorcode_add <Code> <Twitch-Name> <Discord-ID>
  <Stufe>` (deutsch `creatorcode_anlegen`; Code a-z, 0-9, `_`, 2–50 Zeichen, klein gespeichert; Stufe 1–3; ein Code je
  Discord-Konto), `creatorcode_remove <Code>` (`creatorcode_loeschen`; Einlösungen und offene Belohnungen bleiben),
  `creatorcode_list` (`creatorcode_liste`).
- **Belohnungen**: Der Spieler bekommt sie sofort, der Streamer sofort, wenn er online ist, sonst beim nächsten Login.
  Das Geld je Stufe kommt aus der Config oder, wenn es läuft, aus dem Preiskatalog von `te_economy` (dann braucht
  jede Stufe dort ihren Schlüssel, sonst wird nichts eingelöst); Coins gehen an te_coinshop (ohne es warten die Coins des Streamers).
- **Spielzeit**: ESX kennt sie; unter QBCore und Qbox nur, wenn ein Skript die Metadate `playtime` schreibt.
  Unbekannte Spielzeit gilt als erlaubt.

## te_banking

- **Start** nach te_bridge (`ensure te_banking`, braucht te_bridge 1.2.0). Solange es läuft, wählt te_bridge es unter
  `auto` für `banking`, `society` und `billing`: Handy-Apps, Jobs und Shops buchen dann dort. Nennst du in te_bridge
  ein anderes Firmenkonto-Skript, bleibt das Firmengeld dort; te_banking liest und bucht es dann über te_bridge.
- **Privatkonto** = das Bankgeld des Frameworks; jedes andere Skript, das per Bank zahlt, läuft weiter und seine
  Buchungen erscheinen im Kontoauszug (lesbare Gründe über `settings.reasons`).
- **Filialen** (Blip und ein Bankangestellter hinter dem Schalter, `settings.teller`; ohne Angestellte ein
  Target-Punkt) öffnen das Bankfenster, **Geldautomaten** (Target an den Automaten-Props) dasselbe nach der PIN; ein
  Bankkarten-Item ist wahlweise (`atm.cardRequired`, Item `atm.cardItem`, Standard `bank_card`, Einträge in
  `install/items/`). Die erste PIN eines neuen Charakters
  wird nach dem Einloggen einmal angezeigt, danach bleibt nur ihr Hash (vergessen: in der Filiale neu setzen);
  `pin.maxFailures` falsche PINs sperren für `pin.lockMinutes`, das Tastenfeld zeigt die Restminuten.
- **Sicherheit**: jede Buchung prüft Rechte, Reichweite und Guthaben auf dem Server und läuft ganz oder gar nicht;
  Geld für einen Offline-Inhaber wartet in einer Tabelle und kommt beim nächsten Login; eine Rechnung wird genau
  einmal bezahlt.
- **Firmenkonten**: je Job und Recht (`view`, `deposit`, `withdraw`, `invoice`, `payInvoices`) der niedrigste Rang
  oder `'boss'`, in `settings.business`. Mit `invoice` allein schreibt ein Mitglied Rechnungen der Firma und sieht die
  selbst geschriebenen, nicht Kontostand und Buchungen. Jobs in `business.without` (Standard `unemployed`) haben kein Konto.
- **Rechnungen** der Jobs in `invoices.lockedJobs` lassen sich nicht ablehnen, die in `autoCollectJobs` werden nach dem
  Fälligkeitstag eingezogen (der Empfänger erfährt das beim Eingang), frühestens `invoices.autoCollectMinDays` Tage nach
  dem Ausstellen (Standard 1). Fällig ist eine Rechnung am Ende ihres Tages, in der Zeitzone des Servers; jeder überfällige Tag senkt die Bonität. Rechnungen
  anderer Skripte ohne Fälligkeit werden nie überfällig, außer `invoices.missingDueDays` setzt eine Frist. Konsole:
  `te_banking collect <Rechnungsnummer>`.
- **Pfändung**: ein Reiter für `garnish.job` ab `garnish.grade` (voll, teilweise über einem Schonbetrag, frei);
  `garnish.enabled = false` blendet ihn aus.
- **Gebühren** in `settings.fees` (unter 0 sperrt die Leistung). Läuft te_economy (Schlüssel
  `te_banking.<Gebühr in snake_case>`) oder ein anderer Preiskatalog hinter dem te_bridge-Bereich `prices`, gelten dessen
  Preise, und die Gebühren der Datei sind seine Startwerte; ohne Katalog gilt die Datei (`priceSource = 'auto'`, der
  Standard). `'config'` nimmt immer die Datei, `'bridge'` nur den Katalog: Ein fehlender Preis sperrt dann die Leistung.
## te_sellshop

- **Händler** stehen in `merchants` von `config/config.default.lua` (nach `config/config.lua` kopieren): feste `id`,
  Name, Ped, Position, Kartensymbol, Geldart (`cash`, `black`, `bank`; QBCore und Qbox kennen kein `black`, dort beim Beispielhändler `fence` ändern) und die Gegenstände mit Stückpreis; optional
  erlaubte oder gesperrte Jobs (unter QBCore/Qbox zählen Gang-Namen genauso), Öffnungszeiten (Spielzeit) und Limits je Spieler und Stunde, Tag oder Woche.
- **Verkaufen**: Der Spieler spricht das Ped über das Target-Skript an, wählt die Mengen und verkauft; der Server prüft
  alles, lässt den Fortschrittsbalken von te_bridge laufen und bucht alles oder nichts. Scheitert die Auszahlung, gibt
  es die Gegenstände zurück; was der Händler noch schuldet, wird beim nächsten Login gezahlt.
- **Preise aus einem Katalog**: Mit `priceSource` fragt der Ankauf zuerst den te_bridge-Bereich `prices`
  ([Integrationen](bridge-api.de.md)); te_economy (Schlüssel `items.<item>`) oder ein anderes Katalog-Skript meldet
  sich dort an und bekommt die Datei-Preise als Startwerte.
- **Metadaten**: Standardmäßig wird jeder Stapel angekauft; `metadata.mode = 'plain'` kauft nur Stapel ohne
  Metadaten, das Fenster sagt, wenn ein Gegenstand deshalb nicht zählt. Händler stehen auf dem Boden unter ihrem Punkt.
- **Log**: Kategorie `sellshop` von te_bridge (Verkäufe, verdächtige Anfragen); `sellshoplogtest` in der Serverkonsole
  schickt Testeinträge.
## te_crafting

- **Der Katalog ist anfangs leer**: eigene Rezepte und Werkbänke in `catalog` der `config/config.lua` eintragen;
  `example = true` lädt die aus `config/catalog.example.lua`, solange er leer ist, nur zum Testen.
- **Werkbänke** stehen an festen Punkten: unsichtbarer Target-Punkt oder sichtbares Objekt mit `model`. Öffnen,
  Starten und Abholen prüft der Server: Abstand (`range.open`), Jobs der Werkbank (Hauptjob, Multijob oder die
  Gang unter QBCore/Qbox, mit Mindestrang; eine Gang zählt als kriminelle Gruppe), gesperrte Jobs und die Sperren für Staatsdienst und kriminelle Gruppen (Jobtypen aus dem Framework
  über te_bridge, `jobTypes`).
- **Rezepte** haben ein Ergebnis, Stück je Durchgang, eine Spanne der Durchgänge, Sekunden je Durchgang, Zutaten
  (Menge 0 = Werkzeug, wird nicht verbraucht), optional eine Erfolgschance und Varianten mit denselben Zutaten. Das
  Fenster zeigt, was der Spieler dabeihat, gegen den Bedarf, und wie viele Durchgänge möglich sind.
- **Warteschlange**: Zutaten werden beim Start auf einmal geprüft und abgezogen; ein Auftrag läuft, die anderen
  warten. Je Werkbank läuft die Zeit nur, solange der Spieler dort bleibt (der Server prüft das), zusätzlich offline
  nach dem Ausloggen dort, oder immer. Fertige Aufträge warten an ihrer Werkbank, oder an jeder Werkbank mit Zugang,
  wenn der Betreiber das erlaubt; Abholen gibt, was der Spieler tragen kann, der Rest bleibt.
- **Angebot je Werkbank**: ihre Kategorien, optional auf einzelne Rezepte beschränkt, dazu Rezepte von anderswo;
  optionale Bodenmarkierung und Rezeptbilder.
- **Team** (Konsole oder ACE `command.<englischer Name>`): `crafting_orders <Server-ID oder Charakter-Kennung>`
  (deutsch `herstellauftraege`) listet die offenen Aufträge, `crafting_cancel <Auftrag> [refund]` (`herstellabbruch`)
  bricht einen ab, mit `refund` gibt es die Zutaten zurück; jeder Start, jedes Abholen und Abbrechen geht ins Log von
  te_bridge.

Eigene Befehlsnamen gehören in `commands` der jeweiligen Resource: [Befehlsnamen](bridge.de.md#befehlsnamen).
