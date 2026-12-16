# Fraktionen

Unter **Fraktionen** in der Seitenleiste führt das Team alles zu den Fraktionen des Servers: Stammdaten, Mitglieder,
Fraktionswarns, Bündnisse, interne Dokumentation und öffentliche Bekanntmachungen. Es gibt genau zwei Seiten: die
Liste und die Detailseite einer Fraktion, auf der alles steht und direkt bearbeitet wird.

## Fraktionsliste { #list }

Die Tabelle zeigt alle Fraktionen mit Typ, Status (Phase), Job, Mitgliederzahl, Warns und Testphase. Oben filterst
du nach Phase (**Aktiv**, **Testphase**, **Pausiert**, **Aufgelöst**), Typ (**Legal**, **Illegal**, **Neutral**) und
**Mit aktiven Warns**. Filter aus verschiedenen Gruppen gelten zusammen. Die Suche findet Name, Kürzel oder Job;
die meisten Spalten lassen sich sortieren. Der Name führt zur Detailseite.

### Fraktion anlegen { #create data-rights="canManageFactions admin" }

**+ Neue Fraktion** fragt nur Name, Kürzel, Typ, **FiveM-Job** und Farbe ab. Den Job wählst du, wenn die Fraktion im
Spiel ein eigener Job ist; ohne Job (**— kein Job (Mitglieder manuell) —**) pflegst du die Mitglieder von Hand.
Alles Weitere trägst du danach auf der Detailseite nach.

## Detailseite { #detail }

Oben stehen Name, Typ, Farbe und Phase, darunter die Kennzahlen: Job, Mitglieder, Warns, Führung, Offiziell seit,
Testphase, Aufbauschutz, Aufgelöst seit, Angelegt, Standort und die Beschreibung. Bei illegalen Fraktionen kommen
**Routen** dazu und, wenn ein Admin eine Platzregel eingestellt hat (Einstellungen `factions.base-slots` und
`factions.max-extra-slots`), **Slots**: die Grundplätze plus die zugekauften. Sind mehr Mitglieder verknüpft als
Plätze da, warnt die Seite, verhindert aber nichts.

Mit dem Recht zum Verwalten hat jedes Feld einen Stift: anklicken, Wert ändern, **Speichern**. Ein Sammelformular
gibt es nicht.

### Phasen { #phases }

Die Phase änderst du nur über die Knöpfe oben; jede Phase zeigt nur die erlaubten Übergänge.

| Phase | Knöpfe |
|---|---|
| **Entwurf** | **Testphase starten** (Start, Dauer der Testphase und Aufbauschutz in Tagen) |
| **Testphase** | **Testphase vorzeitig beenden** → Aktiv |
| **Aktiv** | **Pausieren**, **Auflösen** |
| **Pausiert** | **Wieder aktiv**, **Auflösen** |
| **Aufgelöst** | **Reaktivieren** |

**Auflösen** verlangt einen Grund; Grund, Datum und Bearbeiter stehen danach unter „Aufgelöst seit“. Eine
abgelaufene Testphase ändert die Phase nicht von selbst: Die Seite markiert sie nur, entscheiden muss das Team.

!!! note "Vom Server ausgeschaltet"
    Ein Admin kann Warns, Bündnisse und die Testphase ausschalten (Einstellungen `factions.warns`,
    `factions.alliances`, `factions.trial`). Dann fehlen Reiter, Knöpfe und Entwürfe; Gespeichertes bleibt und
    erscheint wieder, sobald es an ist. Ohne Testphase hat ein **Entwurf** den Knopf **Aktiv setzen** statt
    **Testphase starten**, Testphase und Aufbauschutz werden nicht angezeigt.

## Mitglieder { #members }

Der Reiter **Mitglieder** führt zwei Quellen zusammen:

| Quelle | Bedeutung |
|---|---|
| **Job** | Charaktere, die beim hinterlegten FiveM-Job angestellt sind oder ihn gerade aktiv haben. Kommt live aus dem Spiel. |
| **Manuell** | Von Hand verknüpfte Charaktere, z. B. bei Fraktionen ohne eigenen Job. |
| **Job + manuell** | Beides; Rolle und Notiz kommen aus der manuellen Verknüpfung. |

Ein Charakter mit Zweitjob kann in zwei Fraktionen auftauchen, das ist gewollt. Im Bossmenü suspendierte Mitglieder
sind ausgegraut. Mit dem Recht, Charaktere anzusehen, führt ein Klick auf den Namen zur
[Charakterseite](characters.md). Ist die FiveM-Datenbank nicht erreichbar, steht ein Hinweis da; eine leere Liste
heißt dann nicht, dass es keine Mitglieder gibt.

### Charakter verknüpfen { #link-character data-rights="canManageFactions admin" }

**+ Charakter verknüpfen**: Charakter suchen, optional Rolle und Notiz eintragen, **Verknüpfen**. **Entfernen** löst
nur manuelle Verknüpfungen; Job-Mitglieder ändern sich über den Job im Spiel oder auf der Charakterseite.

### Alle Mitglieder entlassen { #dismiss-all data-rights="canManageFactions&canChangeJobForFiveMCharacter admin" }

Steht die Fraktion auf **Aufgelöst**, gibt es oben **Alle Mitglieder entlassen**. Alle Charaktere verlieren die
Anstellung im Job der Fraktion, genau wie beim Entfernen auf der Charakterseite; war es ihr aktiver Job, sind sie
danach arbeitslos. Manuelle Verknüpfungen werden gelöscht, die Namen bleiben im Verlauf. Zur Bestätigung tippst du
den Fraktionsnamen ein. Scheitert es bei einem Charakter, nennt die Meldung ihn; die übrigen werden trotzdem
entlassen. Danach lässt sich auch der Job löschen, siehe [Jobs](jobs-world.md#jobs).

## Warns { #warns }

Der Reiter **Warns** zeigt alle Fraktionswarns mit laufender Nummer („2. Fraktionswarn“).

- **Warns werden nie gelöscht.** Abgelaufene und aufgehobene bleiben ausgegraut in der Liste.
- Abgelaufene zählen bei der Nummer weiter mit, aufgehobene nicht.
- **+ Warn aussprechen** (mit Verwalter-Recht): Grund, Warndauer in Tagen und das Datum. Ein älterer Warn lässt
  sich mit früherem Datum nachtragen; der Ablauf rechnet dann ab diesem Datum.
- **Aufheben** nimmt einen Fehleintrag mit Grund zurück; die Nummern der späteren Warns rücken nach.

## Bündnisse, Dokumentation und Bekanntmachungen { #alliances-docs-announcements }

- **Bündnisse**: **+ Neues Bündnis** reicht ein Bündnis mit einer Partner-Fraktion und Bedingungen ein.
  **Genehmigen** macht es aktiv, **Abschließen** beendet oder hebt es auf, jeweils mit Datum.
- **Dokumentation**: interne Einträge mit Titel, Datum des Vorgangs und Text. Ein Eintrag kann mehrere Fraktionen
  betreffen und steht dann bei jeder.
- **Bekanntmachungen**: öffentliche Texte. **+ Neue Bekanntmachung** legt einen an; in der Testphase bzw. nach
  dem Auflösen gibt es vorbelegte Entwürfe (**Testphase posten**, **Aufgelöst posten**), ein Warn und ein Bündnis
  haben eigene. Die vorbelegten Texte kommen aus den Discord-Vorlagen (Einstellungen → Discord → Vorlagen, Gruppe
  „Fraktions-Bekanntmachungen“); im Dialog vor dem Speichern änderbar. Gespeichert wird zunächst
  nur im Panel. **Nachricht veröffentlichen** postet den Text in den Discord-Kanal für Fraktions-Bekanntmachungen;
  das geht nur, wenn dieses Panel an Discord sendet, sonst steht dort ein Hinweis. **Zurückziehen** nimmt die
  Bekanntmachung zurück und löscht auch die Discord-Nachricht.

## Verlauf { #history }

Der Reiter **Verlauf** zeigt jede Änderung an Stammdaten und Phase mit altem und neuem Wert, Bearbeiter und Zeit.
Warns, Bündnisse, Dokumentation und Bekanntmachungen führen ihre eigene Historie in ihrem Reiter.

## Job { #job-activity }

Der Reiter erscheint nur bei Fraktionen mit hinterlegtem FiveM-Job und mit dem Modul **Jobs**.

### Reiter Job { #job-tab data-rights="canViewJobs" }

Die Ränge des Jobs mit Belegung und Boss-Recht, nur zur Ansicht. Bearbeitet wird auf der Job-Seite, siehe
[Jobs](jobs-world.md#jobs).
