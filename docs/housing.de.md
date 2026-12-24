# Häuser

`te_housing` ist eine eigenständige Spiel-Resource für Häuser aus dem Repository [te-scripts](scripts.de.md)
([README](https://github.com/TopicElite/te-scripts/blob/main/te_housing/README.md)). Sie braucht kein Panel-Modul und spricht das
Framework nur über [te_bridge](bridge.de.md) an, läuft also auf ESX, QBCore und Qbox.

Was sie kann: Kauf und Miete über ein Maklerbüro (Makler, Besichtigungen, Verträge, Miete aufs Firmenkonto),
Schlüssel mit einzelnen Rechten, ein oder zwei Hauslager, Einrichtung drinnen und auf einem gezeichneten Grundstück,
Überwachungskameras, Hauspflege (Zimmerpflanze, Strom auf Guthaben, Defekte), Hausgaragen mit `te_garage`, einen
Briefkasten, eine Klingel und Einbrüche mit Spuren für die Polizei. Die Tabellen (`te_housing_*`) legt sie beim ersten
Start an.

## Installation

`te_housing-<version>.zip` aus seinen [Releases in te-scripts](scripts.de.md#install) neben `te_bridge`
entpacken, genauso wie [te_bridge](bridge.de.md#te_bridge-beschaffen), und danach starten:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_housing
```

Optional, vor `te_housing` gestartet: `te_garage` (Hausgaragen, [Fahrzeug-Skripte](vehicle-scripts.de.md)),
`te_economy` (Preise), `te_hud` ([HUD und Funk](hud-radio.de.md): Einträge im Radialmenü und die Geschicklichkeitsspiele bei
Einbrüchen und Reparaturen).

Admins für Häuser bekommen das ACE-Recht `te_housing.admin`:

```cfg
add_ace group.admin te_housing.admin allow
```

## Einstellungen

Die Zeilen, die du änderst, aus `config/config.default.lua` in eine `config/config.lua` daneben kopieren; te_bridge
liest und mischt sie. `config.default.lua` selbst nie ändern, jedes Update ersetzt sie. Eine Liste (Innenräume,
Shells, Möbelkatalog …) ersetzt die Standardliste als Ganzes. Mindestens ändern: den Job des Maklerbüros
(`Agents.job`, sein Firmenkonto bekommt Miete, Kautionen und Provision), den Standort des Büros, die Behörden-Jobs und
die Preise. Texte gibt es auf Englisch und Deutsch (`Locale` = `en` oder `de`).

## Beute beim Einbruch

Ein Einbrecher findet an zwei Stellen Beute: an den Fundstellen (Safe, Schublade, Schrank), die immer zufällige Dinge aus
`Robbery.items` geben, und im Lager des Hauses. Was in diesem Lager liegt, bestimmt `Robbery` in der Config. Die
Standardwerte behalten das Verhalten früherer Versionen.

| Einstellung in `Robbery` | Standard | Bedeutung |
|---|---|---|
| `cooldown` | `2880` | Minuten, die ein Haus nach einem Einbruch Ruhe hat (je Haus: `robCooldown` in `HouseOverrides`) |
| `residents` | `'any'` | wer für einen Einbruch auf dem Server sein muss: `'any'` (egal), `'online'` (mindestens ein Bewohner) oder `'offline'` (keiner). Bewohner sind der Besitzer und alle mit Schlüssel, nie der Einbrecher |
| `lootSpots` | `true` | `false`: keine Fundstellen, nur das Lager |
| `stash.source` | `'mixed'` | `'real'` = Sachen der Bewohner, `'virtual'` = Zufallsbeute, die Bewohner verlieren nichts, `'mixed'` = beides |
| `stash.realChance`, `stash.virtualChance` | `100`, `100` | nur bei `'mixed'`: Prozent je Einbruch, dass dieser Teil dabei ist |
| `realLootChance` | `15` | Prozent je Stapel der Bewohner, dass der Einbrecher ihn findet |
| `stash.real.stashes` | `{ 1 }` | welche Hauslager zählen: `{ 1 }`, `{ 2 }` oder `{ 1, 2 }` |
| `stash.real.residents` | `'any'` | wie `residents`, schützt aber nur die Sachen der Bewohner; die Zufallsbeute bleibt |
| `stash.real.order` | `'random'` | welche Stapel zuerst kommen, wenn eine Grenze greift: `'random'` (zufällig) oder `'first'` (ab dem ersten Fach) |
| `stash.real.minStacks`, `maxStacks` | `0`, `0` | mindestens / höchstens so viele Stapel, `0` = keine Grenze |
| `stash.real.maxPieces` | `0` | höchstens so viele Stück eines Stapels, `0` = der ganze Stapel |
| `stash.real.maxWeight` | `0` | Gewicht von allem zusammen in der Einheit des Inventars, `0` = keine Grenze |
| `stash.real.allow`, `block` | leer | nur diese Items / nie diese Items (`block` gewinnt); `*` steht für beliebigen Text, Groß- und Kleinschreibung ist egal |
| `warehousePart` | `30` | Zufallsbeute ohne passende Tabelle: Prozent der Zeilen von `items`, jede einmal; eine Zeile `cash` wird zum Item `cash` oder `money`, je nachdem, wie das Inventar es nennt |
| `stash.virtual.tables` | leer | eigene Zufallsbeute: `items` mit `name`, `min`, `max`, `weight` (Gewichtung), `drawsMin` bis `drawsMax` Ziehungen, auf Wunsch nur für einen Innenraum (`interior`) oder ein Risiko (`risk`: `'low'`, `'medium'`, `'high'`) des Hauses. Es zählt die erste passende Tabelle |

Sachen der Bewohner wandern wirklich ins Beutelager. Was der Einbrecher dort liegen lässt, geht am Ende des Einbruchs in
das Lager zurück, aus dem es kam. Beim Start prüft der Server diese Einstellungen und schreibt je Fehler eine Zeile in die
Konsole (`config, Robbery: …`), etwa bei einem Item, das das Inventar nicht kennt, einer leeren Tabelle oder einer Chance
über 100, und nennt, was stattdessen gilt.

**Realistisch:** nur, was die Bewohner wirklich besitzen, aus beiden Lagern, und nur, wenn einer von ihnen reagieren kann.

```lua
return {
    Robbery = {
        realLootChance = 25,
        residents = 'online',
        lootSpots = false,
        stash = {
            source = 'real',
            real = { stashes = { 1, 2 }, maxStacks = 6, maxPieces = 20,
                block = { 'weapon_*', '*key*', 'phone', 'id_card' } },
        },
    },
}
```

**Locker:** immer Zufallsbeute, bei der Hälfte der Einbrüche dazu ein paar Kleinigkeiten der Bewohner; sind sie offline,
verlieren sie nichts.

```lua
return {
    Robbery = {
        realLootChance = 30,
        stash = {
            source = 'mixed',
            realChance = 50,
            real = { residents = 'online', maxStacks = 2, maxPieces = 5, block = { 'weapon_*', '*key*', 'phone' } },
        },
    },
}
```

**Nur Zufall:** Die Bewohner verlieren nie etwas; Häuser mit hohem Risiko lohnen sich mehr.

```lua
return {
    Robbery = {
        stash = {
            source = 'virtual',
            virtual = { tables = {
                { risk = 'high', drawsMin = 4, drawsMax = 6, items = {
                    { name = 'goldbull',        min = 1, max = 2, weight = 20 },
                    { name = 'md_goldnecklace', min = 1, max = 3, weight = 80 },
                } },
                { drawsMin = 1, drawsMax = 3, items = {
                    { name = 'md_goldring',     min = 1, max = 2, weight = 70 },
                    { name = 'md_goldearings',  min = 1, max = 2, weight = 30 },
                } },
            } },
        },
    },
}
```

## Was du selbst mitbringst

- **Innenräume.** Die Standard-Innenräume gehören zum Spiel, eine zusätzliche Karte ist nicht nötig. Die Büros und die
  Eclipse-Penthouses (`modern_1` bis `modern_3`, `eclipse_penthouse`, `eclipse_suite`) sind nur da, solange
  [bob74_ipl](https://github.com/Bob74/bob74_ipl) oder eine ähnliche Resource sie lädt (die Rezepte von QBCore und Qbox
  bringen es mit). Auf einem Server ohne diese Resource die Zeilen aus `Interiors` herausnehmen. Ein Haus behält die
  Punkte, mit denen es angelegt wurde; eine berichtigte Vorlage zählt also nur für neue Häuser.
- **Shells.** Die Standardliste nennt die K4MB1 Starter Shells, die nicht mitgeliefert werden. Ein Shell-Paket deiner
  Wahl installieren oder `Shells.list` ersetzen. Eine Shell, deren Modell nicht gestreamt wird, fällt von selbst aus
  den Makler-Listen, die Serverkonsole nennt sie einmal; ein Haus in so einer Shell lässt sich weder betreten noch
  ausrauben, der Spieler bekommt die Meldung „Innenraum nicht verfügbar“. MLO-Häuser brauchen keine Shell.
- **Inventar.** Lager öffnet nur deine Inventar-Resource über te_bridge, am Punkt, an dem die Bewohner sie im Haus
  aufgestellt haben; das Hausmenü zeigt Gewicht, Slots und Ausbau, aber keine Items. Es geht mit jedem
  Inventar, das Lager hat ([Liste](bridge-api.de.md#inventar)); Lager-Logs brauchen ox_inventory oder qb-inventory ab 2.1,
  und nur ox_inventory ändert die Slots eines gerade offenen Lagers. Hauslager öffnet nur der Server: niemand öffnet
  eins vom Client aus über seinen Namen, nur der Server nach seinen Prüfungen am Lagerpunkt. Das gilt mit
  ox_inventory und qb-inventory 2.x. qb-inventory 1.x, lj-inventory und ps-inventory öffnen jedes Lager, das ein Client
  nennt; te_bridge kann es nur sofort wieder schließen. qs-inventory hat eigene Client-Events, die te_bridge nicht sieht.
  Mit diesen vier schreibt te_housing beim Start eine Warnung in die Konsole.
- **Musik im Baumodus.** Ohne Datei spielt der Baumodus seine eigene ruhige Klangkulisse. Für ein eigenes Stück eine
  `.ogg` nach `html/dist` legen und `Props.music.file` setzen.

## Befehle

Jeder Befehl hört auf seinen englischen Namen und mit `Locale = 'de'` zusätzlich auf den deutschen in Klammern. Der
englische Name funktioniert immer. Rechte prüft das Skript selbst (`te_housing.admin`, Makler), es gibt kein
Befehls-ACE.

| Befehl | Wer | Was |
|---|---|---|
| `/furnish` (de `/einrichten`) | Bewohner | Baumodus im Haus oder auf dem eigenen Grundstück |
| `/leavehouse` (de `/hausverlassen`) | jeder im Haus | der Weg hinaus, wenn die Option am Ausgang fehlt (ein gestörtes Target-Skript); bis 10 m um den Ausgang |
| `/createhouse` (de `/hauserstellen`) | Admins, Makler | Haus-Creator |
| `/evicthouse <Haus>` (de `/hausraeumen`) | Admins, Makler | beendet Miete oder Besitz nach einer Rückfrage; das Haus bleibt und kann neu vergeben werden |
| `/deletehouse <Haus>` (de `/hausloeschen`) | Admins, Makler | entfernt das Haus nach einer Rückfrage aus dem Katalog; ein Bewohner verliert es |
| `/housebuild` (de `/hausbau`), `/housetools` (de `/hauswerkzeug`) | Makler | Einrichtungsmodus des Maklers, Makler-Werkzeuge |
| `/houseplot [Haus]` (de `/grundstueck`), `/showhouseplots` (de `/grundstueckezeigen`) | Admins, Makler | Grundstück zeichnen, Grenzen in der Nähe zeigen |
| `/gethousepoint <Punkt>` (de `/hauspunktlesen`), `/showhousepoints [Innenraum]` (de `/hauspunktezeigen`), `/shellpoints` (de `/shellpunkte`) | Admins, Makler | Punkt für die Config lesen, Punkte eines Innenraums zeigen, Punkte einer Shell ablaufen |
| `/fixhousepoints` (de `/hauspunktereparieren`) | Admins, Makler | fehlende Punkte bei allen Häusern ergänzen |
| `/givehouseprop <Haus> <Modell> [Anzahl]` (de `/hausmoebelgeben`), `/houserobreset [Haus]` (de `/einbruchzuruecksetzen`) | Admins, Konsole | Möbel vergeben, Sperre nach einem Einbruch aufheben |

`/evicthouse` und `/deletehouse` sichern das Lager in der Tabelle `te_housing_stash_backup`, bevor es geleert wird, und zahlen die Kaution einer
Miete vom Firmenkonto zurück. Lässt sich ein Lager nicht lesen, passiert nichts.

Makler arbeiten am Tresen des Büros. Preis, Kaution und Miete müssen in `Agents.limits` liegen; der Kunde sieht jeden Betrag
und was sofort fällig ist, und unterschreibt genau das. Vor jeder Bezahlung am Haus fragt das Skript mit dem Preis nach.

Die Namen unter `Commands`, `Plot` und `Props` in der Config sind die englischen.

## Exporte (Server)

`GetOwnedHouses(identifier)` listet die Häuser eines Charakters, `GrantHouseProp(houseId, model, amount)` legt ein
Möbelstück in den Bestand eines Hauses (etwa als Belohnung). Die Garagen-Exporte nutzt `te_garage`.
