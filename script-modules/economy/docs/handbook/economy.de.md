# Preiskatalog

Der Preiskatalog gehört zum Skript-Modul **Preiskatalog** (Resource `te_economy`). Er erscheint im Menü, sobald ein
Administrator das Modul einschaltet.

## Preiskatalog { #economy data-rights="canViewEconomy" }

Menü **Wirtschaft → Preiskatalog**. te_economy führt eine Preisliste für alle Skripte: Jedes Skript meldet seine
Startwerte, du legst eigene Preise und je Kategorie einen Multiplikator fest. Das Panel hält keine eigene Kopie: Es
liest und schreibt die Tabellen von te_economy in der Game-DB des Servers, den du oben wählst. Das Menü im Spiel und
die Konsole von te_economy schreiben dieselben Zeilen, eine Änderung im Spiel siehst du also hier und umgekehrt.

| Reiter | Inhalt |
|---|---|
| **Preise** | Jeder Schlüssel mit Startwert, eigenem Preis, dem Preis im Spiel und seinem Bereich; Filter nach Kategorie, Resource, Schlüssel oder Name und danach, ob er einen eigenen Preis hat |
| **Kategorien** | Die Kategorien mit Multiplikator und dessen Bereich |
| **Revisionen** | Jede Änderung als Revision: Zeit, Autor, Kommentar und die geänderten Werte |

**Im Spiel** ist, was te_economy antwortet: der Grundwert (eigener Preis, sonst Startwert) mal Multiplikator der
Kategorie, im Bereich gehalten und gerundet. Prozente, Verhältnisse und Anzahlen bleiben vom Multiplikator unberührt.
Ein Schlüssel *ohne Startwert* wird von keinem Skript mehr gemeldet; sein Preis bleibt, lässt sich aber nicht
zurücksetzen.

Läuft te_economy auf dem Hauptserver nicht oder fehlen seine Tabellen auf dem gewählten Server, sagt ein Hinweis das.
te_economy legt seine Tabellen beim ersten Start an.

### Preise ändern { #economy-edit data-rights="canEditEconomy" }

- **Preis**: *Bearbeiten* öffnet die Seite eines Schlüssels. Grundwert im Bereich eintragen, den sein Skript gemeldet
  hat, dazu einen Kommentar.
- **Zurücksetzen**: entfernt den eigenen Preis, dann gilt wieder der Startwert des Skripts.
- **Multiplikator**: im Reiter *Kategorien*, im Bereich der Kategorie.
- **Zurückrollen**: im Reiter *Revisionen* setzt *Zurückrollen* jeden Wert auf den Stand der gewählten Revision
  zurück. Das wird als neue Revision gespeichert und lässt sich selbst wieder zurückrollen. Abgelehnt wird es, wenn
  der Verlauf seitdem unvollständig ist (eine Änderung per SQL von Hand ohne ihre Verlaufszeilen), und für eine
  Revision, die es nicht gibt oder die schon die aktuelle ist.

Hat jemand genau diesen Preis oder Multiplikator geändert, nachdem du die Seite geöffnet hast, im Spiel oder hier, wird
nichts gespeichert: Die Meldung nennt den aktuellen Wert und wer ihn geändert hat, deine Eingabe bleibt im Formular.
Speichere noch einmal, um ihn zu ersetzen. Änderungen anderer Einträge stören nicht; nur das Zurückrollen wird nach jeder
neueren Änderung abgelehnt, weil es sie mit zurücknähme.

Ein Bereich mit nur einer Grenze heißt *ab 0* oder *bis 10*, einer ohne Grenzen *ohne Grenze*. Geldbeträge stehen mit
zwei Nachkommastellen in deiner Sprache; in den Eingabefeldern tippst du sie schlicht, mit Punkt oder Komma.

Jedes Speichern braucht einen Kommentar und wird eine neue Revision mit dir als Autor. te_economy lädt sie innerhalb
von Sekunden; erreicht das Panel die Bridge des Servers nicht, spätestens nach 10 Sekunden. Jede Änderung steht
außerdem im Protokoll des Panels unter *Einstellungen → Protokoll*.
