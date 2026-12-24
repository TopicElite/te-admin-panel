# Creator Codes

Creator Codes gehören zum Skript-Modul **Creator Codes** (Resource `te_creatorcode`); sie erscheinen im Bereich
[Twitch](twitch.md), sobald das Modul eingeschaltet ist. Das Modul braucht Twitch.

Die Streamer-Tabelle hat dann eine Spalte mit Code und Einlösungen, die Streamer-Seite eine Karte **Creator Code**
und die Übersicht einen Knopf **Creator Codes** zur Liste aller Codes. Ein gelöschter Streamer hinterlässt seinen
Code; er steht danach ohne Streamer in der Liste.

## Einlösen im Spiel { #redeeming }

Ein neuer Spieler kann im Spiel mit `/creatorcode` (auf Deutsch auch `/codeeinloesen`) einmal den Code eines Streamers einlösen. Das
Creator-Code-Skript erlaubt das nur neuen Spielern mit wenig Spielzeit, je Spieler einmal und nie mit dem
eigenen Code. Spieler und Creator bekommen dafür die Belohnung der Stufe: Geld, dazu Items, Fahrzeuge oder
Coins. Der Creator sieht im Spiel mit `/creatorstats` (auch `/creatorstatistik`), wie oft sein Code eingelöst wurde.

Ansehen kann die Codes jeder mit Zugang zur Twitch-Seite; anlegen, ändern und löschen nur, wer **Creator Codes
verwalten** hat. Codes aus der Server-Konsole (`creatorcode_add`) stehen ebenfalls hier.

## Einen Code anlegen { #create-code data-rights="admin canManageCreatorCodes" }

1. Die Seite des Streamers öffnen. Er braucht eine **Creator-Stufe** und eine **Discord-Verknüpfung**: Die
   Stufe bestimmt die Belohnung, an das verknüpfte Discord-Konto zahlt das Spiel den Anteil des Creators aus.
2. In der Karte **Creator Code** steht der Twitch-Name schon im Feld. Bei Bedarf anpassen (nur Buchstaben,
   Ziffern und `_`) und **Code anlegen**. Groß- und Kleinschreibung spielt beim Einlösen keine Rolle.

Der Code gilt sofort, ein Neustart ist nicht nötig. Jeder Discord-Nutzer kann nur einen Code haben.

## Stufe und Verknüpfung hängen am Code { #code-links data-rights="admin canManageCreatorCodes" }

- Änderst du die **Creator-Stufe**, ändert sich die Stufe des Codes mit und damit die Belohnung bei der
  nächsten Einlösung. Deshalb darf die Stufe eines Streamers mit Code nur ändern, wer auch Creator Codes
  verwalten darf. Entfernen lässt sich die Stufe erst, wenn der Code gelöscht ist.
- Änderst du die **Discord-Verknüpfung**, gehen Code und alle noch offenen Creator-Belohnungen an das neue
  Konto. Lösen lässt sich die Verknüpfung nicht, solange es den Code gibt.
- **Umbenennen** nimmt die bisherigen Einlösungen mit. Einen Namen, unter dem schon ein früherer Code
  eingelöst wurde, nimmt das Panel nicht an.
- **Code löschen**: Zur Bestätigung tippst du den Code ein. Die Einlösungen bleiben: Wer eingelöst hat, kann
  keinen zweiten Code einlösen, und offene Belohnungen bekommt der Creator beim nächsten Login trotzdem.

## Die Seite „Creator Codes“ { #codes-page }

Über **Creator Codes** in der Twitch-Übersicht erreichst du alle Codes:

- **Aktive Codes** mit Streamer, Stufe im Spiel und Einlösungen (gesamt und letzte 30 Tage). Weicht die
  Stufe im Spiel von der Creator-Stufe ab, steht dort **Stufe angleichen**.
- **Frühere Codes:** gelöschte Codes und wie oft sie eingelöst wurden.
- **Belohnungen je Stufe**, getrennt nach Einlöser und Creator: Items, Fahrzeuge und Coins hinzufügen, ändern
  oder entfernen. Das Geld wird hier nur angezeigt: Es kommt aus dem
  Preiskatalog der Resource `te_economy` (Schlüssel `event.creatorcode.*`), ohne sie aus der Config von `te_creatorcode`. Fahrzeuge landen eingeparkt in der Garage, die das Creator-Code-Skript vorgibt.
- Das **Protokoll** aller Änderungen aus dem Panel.

!!! warning "Beim Einlösen entsteht Geld"
    Jede Belohnung zahlt das Spiel bei jeder Einlösung neu aus, für den Spieler und für den Creator. Eine
    Änderung gilt ab der nächsten Einlösung; bereits ausgezahlte Belohnungen bleiben.

## Recht { #right }

| Recht | Name | Erlaubt |
|---|---|---|
| `canManageCreatorCodes` | Creator Codes verwalten | Creator Codes anlegen, umbenennen und löschen, Belohnungen je Stufe; beim Einlösen entsteht Geld im Spiel. Wer es hat, sieht auch die Twitch-Seiten |
