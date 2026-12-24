# Coin-Shop

Der Coin-Shop gehört zum Skript-Modul **Coin-Shop** (Resource `te_coinshop`). Er erscheint im Menü, sobald ein Administrator das Modul einschaltet.

## Coin-Shop { #coinshop data-rights="canViewCoinshop" }

Menü **FiveM Daten → Coin-Shop**. Hier verwaltest du den Shop, in dem Spieler Fahrzeuge mit Coins kaufen. Jede
Änderung ist nach wenigen Sekunden bei allen Spielern im Spiel, auch in Shops, die gerade offen sind. Die Seite
aktualisiert sich selbst, sobald jemand anderes etwas ändert oder im Spiel gekauft wird; tippst du gerade, erscheint
stattdessen ein Hinweis mit **Neu laden**.

| Reiter | Inhalt |
|---|---|
| **Fahrzeuge** | Katalog je Kategorie, mit Preis, Rabatt, Bestand und Status |
| **Kategorien** | Kategorien des Shops mit Reihenfolge und Veröffentlichung |
| **Drops** | Geplante Veröffentlichungen mit Countdown |
| **Einstellungen** | Shop offen oder zu, Liefergarage, Store-Link, Probefahrt und ihre Dauer |
| **Tebex-Pakete** | Welches Tebex-Paket wie viele Coins bringt |
| **Gutscheine** | Codes mit Coins, Einlösungen und Ablauf; darunter alle Einlösungen |
| **Käufe** | Alle Käufe, Suche nach Charakter, Fahrzeug oder Kennzeichen |
| **Konten** | Charakter suchen (Name oder Identifier); die Kontoseite zeigt Stand, Aufträge und Verlauf |
| **Aufträge** | Die letzten Aufträge aus dem Panel an den Server und ihr Ergebnis |
| **Protokoll** | Jede Änderung aus dem Panel |

!!! tip "Gleichnamige Figuren"
    Gibt es zwei Figuren mit demselben Namen, achte bei **Konten** auf „Zuletzt im Spiel“. Die zuletzt gespielte
    steht oben.

### Shop pflegen { #coinshop-manage data-rights="canManageCoinshop" }

1. **Fahrzeuge**: oben die Kategorie wählen. **+ Fahrzeug** legt eins an; **Bearbeiten** öffnet Modell
   (Spawnname), Name im Shop, Kategorie, Bild-URL (mit Vorschau), Preis, Rabatt mit Enddatum, Lagerbestand
   (-1 = unbegrenzt), Kofferraum, **Probefahrt möglich**, **Aktiv (im Shop)** und **Veröffentlichen ab**. Zum
   Umsortieren eine Zeile am Griff ⠿ ziehen und **Reihenfolge speichern**.
2. **Kategorien**: anlegen, umbenennen, an- und abschalten, mit Veröffentlichungszeit versehen und per Ziehen
   sortieren. Löschen geht nur bei leeren Kategorien.
3. **Drops**: Fahrzeuge oder Kategorien auswählen, bei **Erscheint am** den Zeitpunkt setzen und **Drop planen**.
   Bis dahin sieht sie niemand, danach erscheinen sie von selbst mit „Neu“. Geplante Drops lassen sich
   **Verschieben**, **Jetzt** veröffentlichen oder **Zurückziehen** (dann ausgeschaltet).
4. **Einstellungen** und **Tebex-Pakete** pflegen und speichern.

!!! note "Im Spiel sofort neu laden"
    Den Knopf oben rechts brauchst du nur, wenn jemand direkt in der Datenbank etwas geändert hat. Änderungen aus
    dem Panel schickt es von selbst an alle.

### Coins und Gutscheine { #coinshop-coins data-rights="canManageCoinshopCoins" }

- **Coins ändern** (Kontoseite): **Aktion** (**Geben**, **Abziehen**, **Stand setzen auf**), Anzahl Coins und
  **Grund** (Pflicht, steht im Verlauf des Spielers), dann **Auftrag stellen**. Das Panel bucht nie selbst, sondern
  gibt den Auftrag an den Server; das Ergebnis erscheint nach wenigen Sekunden oben und unter
  **Aufträge aus dem Panel**. Läuft der Server nicht, wartet der Auftrag.
- **Gutschein anlegen** (Reiter **Gutscheine**): Code (leer = Zufallscode), Coins, **Einlösungen** (wie viele
  Spieler ihn nutzen können; jeder nur einmal, auch mit einem anderen Charakter), optional **Gültig bis** und eine Notiz. **Löschen** entfernt einen
  Gutschein.

!!! danger "Coins und Gutscheine sind Echtgeld wert"
    Gib bei jeder Änderung einen nachvollziehbaren Grund an. Dieses Recht vergibt nur ein Administrator.

## Rechte { #rights }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Coin-Shop | `canViewCoinshop` | Coin-Shop ansehen (Katalog, Drops, Konten, Verlauf) | Coin-Shop mit Konten, Aufträgen und Protokoll ansehen |
| Coin-Shop | `canManageCoinshop` | Coin-Shop verwalten (Fahrzeuge, Kategorien, Drops, Einstellungen, Tebex-Pakete) | Katalog, Drops, Einstellungen und Pakete ändern, Shop im Spiel neu laden |
| Coin-Shop | `canManageCoinshopCoins` | Coins vergeben und Gutscheine anlegen (nur Admin vergibt) | Coins eines Charakters geben, abziehen oder setzen, Gutscheine anlegen und löschen; nur Admin vergibt |

| Seite (Menüweg) | Pfad | Recht |
|---|---|---|
| **FiveM Daten → Coin-Shop** | `/fivem/coinshop` | `canViewCoinshop` |
