# Import

Der Import-Bereich (**Administration → Import**, `/import`) übernimmt Spieler und Sanktionen aus anderen
Systemen: txAdmin, dem Discord-Server und CSV/JSON-Dateien (auch für Banns, die aus einem Anti-Cheat
exportiert wurden). Er ist für die
Ersteinrichtung und für spätere Nachträge gedacht; der laufende Discord-Abgleich und der Anti-Cheat-Zulauf
bleiben in ihren eigenen Modulen.

Er braucht das Modul **Import** (`import`, setzt *Sanktionen* voraus) und das Recht **Daten importieren**
(`canImportData`). Dieses Recht vergibt nur ein Admin; Admins haben es ohnehin.

## So läuft ein Import

1. **Quelle wählen** und eine Datei hochladen oder einen Server auswählen.
2. **Vorschau (Probelauf).** Für jede Art von Eintrag zeigt das Panel, wie viele *neu*, *schon
   vorhanden*, *nicht zuordenbar*, ein *Konflikt* (siehe Regeln) und *durch Optionen ausgelassen* sind, jeweils mit ein paar
   Beispielen (je Beispiel drei Kennungen, die Discord-Kennung zuerst, der Rest als „+N weitere“). Geschrieben
   wird noch nichts. Findet die Quelle nichts, sagt die Vorschau das, und der Import lässt sich nicht starten.
   Ist nichts darin neu (etwa dieselbe txAdmin-Datei noch einmal hochgeladen), sagt die Vorschau auch das, und
   der Knopf heißt **Bekannte Spieler abgleichen**: So ein Lauf legt nichts an und ergänzt bei Spielern, die das
   Panel kennt, nur fehlende Kennungen, Namen und die höhere Spielzeit; die Vorschau zählt, wie viele davon
   neue Kennungen bekommen.
3. **Optionen.** Welche Arten von Einträgen; nur aktive Sanktionen (nicht aufgehoben, nicht abgelaufen);
   ein Zeitraum (mit Zeitraum fallen Einträge ohne Datum weg); ein Präfix für jeden Grund (vorbelegt
   je Quelle, z. B. `[Import txAdmin]`; ein geleertes Feld heißt „ohne Präfix“); das Teammitglied, das als Aussteller einspringt, wenn der Autor in der Quelle
   unbekannt ist; und ob der Autor aus der Quelle übernommen wird, wenn er Teammitglied im Panel ist.
4. **Starten.** Der Import läuft im Hintergrund, ein Eintrag nach dem anderen; die Seite zeigt den
   Fortschritt. Ein fehlerhafter Eintrag wird im Protokoll vermerkt und übersprungen. Es läuft immer nur
   ein Import gleichzeitig.
5. **Bisherige Importe.** Jeder Lauf bleibt als Import mit seinen Zählern und seinem Protokoll erhalten; das
   Protokoll endet immer mit einer Zeile, die die Zähler zusammenfasst, Optionen und Protokoll erscheinen in der
   Sprache des Lesers. Die Worte des Panels in importierten Gründen („Kein Grund angegeben“, „Autor in txAdmin: …“,
   „Aufgehoben in …“) schreibt der Import in der Systemsprache, weil Discord und das Spiel sie ebenfalls zeigen.
   **Rückgängig machen** löscht alles, was dieser Import angelegt hat — Sanktionen, Notizen, neue Spieler
   und hinzugefügte Kennungen. Was vorher schon da war, bleibt. Zum Bestätigen tippst du die Zahl der
   angelegten Einträge ein.

Rückgängig machen behält, was inzwischen in Gebrauch ist, und nennt es im Protokoll: Spieler, die
seitdem auf den Spielserver gejoint sind oder sich im Panel angemeldet haben, und Zeilen, die die
Datenbank noch braucht (zum Beispiel ein Bann, der wegen Bann-Umgehung kopiert wurde). Spielzeit, erster
Join und Namen, die ein Lauf in vorhandene Spieler übernommen hat, werden nicht zurückgesetzt.

**Letzter Join bleibt nach einem Import leer**, auch wenn txAdmin weiß, wann ein Spieler zuletzt online war. Das
Panel setzt ihn erst, wenn der Spieler auf den Spielserver joint; daran erkennt Rückgängig einen Spieler, der seit
dem Import gespielt hat (bleibt), gegenüber einem, der nur aus dem Import kommt (wird gelöscht). Mit dem nächsten
Join füllt er sich.

## Regeln

- **Der Import schreibt nur ins Panel.** Banns gehen nicht an den Spielserver, den Anti-Cheat oder
  Discord. Nutze danach die normalen Sanktionsfunktionen, wenn du das willst. Wird ein importierter Bann mit
  Anti-Cheat-Bann-ID später aufgehoben, geht die Entbannung an den Anti-Cheat, bei Banns wie bei Zeitbanns.
- **Spieler werden nur über Kennungen zugeordnet** (`license`, `license2`, `discord`, `steam`, `fivem`,
  `xbl`, `live`), nie über den Namen. Ein Eintrag ohne Treffer legt einen neuen Panel-Benutzer an, wenn
  er eine Discord-ID trägt — jeder Panel-Benutzer ist ein Discord-Benutzer. Ohne Discord-ID ist er
  *nicht zuordenbar*: Das Protokoll des Batches nennt jeden solchen Eintrag mit seiner ID in der Quelle, dem
  Spielernamen und seinen Kennungen (die ersten 100 je Lauf). Ergänze Lizenz oder Discord-ID des Spielers in der
  Quelle und starte den Import erneut — Vorhandenes wird übersprungen — oder lege den Spieler vorher an (etwa
  per txAdmin-Import), damit seine Lizenz bekannt ist. Ein Eintrag mit `discord:0` oder einer negativen Discord-ID ist *ungültig*: Die
  Vorschau zeigt ihn eigens, der Lauf überspringt den ganzen Eintrag (kein Spieler, keine Sanktion; der Batch
  zählt ihn als nicht zuordenbar und nennt ihn im Protokoll).
- **Lizenz und Discord-ID entscheiden.** Sie stehen je für genau einen Menschen. `license2`-, Steam-, FiveM-
  (Cfx.re-), Xbox- und Microsoft-Kennungen können geteilt sein — zwei Spieler auf einem Cfx.re-Konto kommen in
  echten Daten vor —, deshalb zählen sie nur bei Einträgen ohne Lizenz und ohne Discord-ID, und nur, wenn genau
  ein Spieler passt. Ein Eintrag, dessen eigene Discord-ID dem Panel neu ist, ist ein neuer Spieler, auch wenn er
  eine solche Kennung mit jemandem teilt. Zeigen die Kennungen eines Eintrags auf verschiedene Spieler (die Lizenz
  auf den einen, die Discord-ID auf einen anderen; oder eine geteilte Kennung auf mehrere), ist er ein *Konflikt*:
  Die Vorschau zeigt ihn eigens, der Lauf überspringt ihn (der Batch zählt ihn als nicht zuordenbar und nennt ihn
  im Protokoll). Eine Sanktion trifft immer genau einen Spieler.
- **Keine Doppelten.** Jeder importierte Eintrag merkt sich seine Quelle und seine ID in dieser Quelle.
  Ein zweiter Lauf mit denselben Daten überspringt, was schon da ist. Banns und Verwarnungen, die schon
  vor dem Import-Bereich aus txAdmin oder dem Anti-Cheat kamen, gelten ebenfalls als vorhanden.
- Uploads: höchstens 64 MB je Datei, nur Text (JSON oder CSV). Ein Reverse Proxy vor dem Panel braucht
  mindestens dieselbe Body-Größe (nginx: `client_max_body_size 70M`).

## Quellen

### txAdmin

Spieler (Kennungen, Name, Spielzeit, Notiz), Banns, Zeitbanns und Verwarnungen aus der
`playersDB.json` von txAdmin (`txData/<profile>/data/playersDB.json`). Mit der `admins.json`
(`txData/<profile>/admins.json`) ordnet das Panel die Admin-Namen aus txAdmin über ihre Discord-ID den
Teammitgliedern zu; die Zuordnung bleibt gespeichert und gilt auch für txAdmin-Banns, die live vom
Spielserver kommen.

- **Lade** beide Dateien **hoch**, oder
- **lies sie von einem Server**: Der Server braucht Dateizugriff (lokal oder SSH) und seinen Ordner
  *txAdmin-Profil* unter **Einstellungen → Server**. Bleibt der leer, nimmt das Panel `default` neben
  dem Datenordner, wenn dieser direkt in einem Ordner namens `txData` liegt (der Aufbau von txAdmin
  selbst).

### Discord

Banns des Discord-Servers mit ihrem Grund und laufende Timeouts, als Discord-Sanktionen in den
Spielerakten. Wer wann gebannt hat, kommt aus dem Audit-Log, das Discord nur 45 Tage aufbewahrt; die
Vorschau sagt, wie viele Banns ohne bekannten Autor kommen. Der Bot braucht *Mitglieder bannen* und
*Audit-Log anzeigen*.

### Banns des Anti-Cheats

Neue Banns des Anti-Cheats kommen von selbst ins Panel, solange der Spielserver läuft (Modul
*Sanktionen*). Ältere Banns exportierst du aus dem Anti-Cheat und nutzt den Datei-Import unten; ordne die
Bann-ID dem Feld **Anti-Cheat-Bann-ID** zu, damit das Entbannen den Anti-Cheat erreicht. Die ID wird an
Banns und Zeitbanns gespeichert und in der Spielerakte gezeigt (*Anti-Cheat-ID*).

### Datei (CSV oder JSON)

Banns, Verwarnungen oder Notizen aus anderen Systemen. CSV mit `;`, `,` oder Tab als Trennzeichen und
einer Kopfzeile, oder JSON als Liste von Objekten (oder ein Objekt, das so eine Liste enthält;
verschachtelte Felder werden zu `a.b`). Nach dem Hochladen ordnest du Spalten den Feldern zu:

| Feld | Bedeutung |
|---|---|
| Eindeutige ID des Eintrags | ID des Eintrags im anderen System. Ohne sie werden Zeilen an ihrem Inhalt unterschieden |
| Kennungen | Mehrere Kennungen mit Präfix in einer Spalte (`license:…, discord:…`) |
| License, License 2, Discord-ID, Steam, FiveM, Xbox Live, Microsoft Live | Je eine Kennung; das Präfix wird ergänzt, wenn es fehlt |
| Spielername | Nur in der Vorschau angezeigt, nie zum Zuordnen benutzt |
| Grund / Text | Grund der Sanktion, Text der Notiz |
| Autor (Name), Autor (Discord-ID) | Der Autor; nur die Discord-ID wird einem Teammitglied zugeordnet |
| Zeitpunkt, Ablauf, Aufgehoben, Aufgehoben am | Epoch-Sekunden oder -Millisekunden, ISO 8601 oder `dd.MM.yyyy[ HH:mm[:ss]]` (Zeitzone des Panels) |
| Anti-Cheat-Bann-ID | Wird am Bann gespeichert (auch am Zeitbann), damit das Entbannen den Anti-Cheat erreicht |

Eine Bann-Zeile mit Ablauf wird zum Zeitbann. Der *Name der Quelle* (z. B. `oldpanel`) wird Teil der
ID jedes Eintrags, damit zwei Systeme mit denselben Zeilen-IDs nicht kollidieren. Zuordnungen lassen
sich unter einem Namen speichern. **Herunterladen** neben einer gespeicherten Zuordnung liefert eine JSON-Datei
mit dem Namen; unter **Zuordnung laden (Datei oder JSON)** wählst du diese Datei in einem anderen Panel (oder
fügst ihr JSON ein). Ohne eingetippten Namen gilt der Name aus der Datei; eine Zuordnung gleichen Namens wird
ersetzt.
