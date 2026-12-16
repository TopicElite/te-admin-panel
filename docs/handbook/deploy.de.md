# Deploy-Anfragen und Roadmap

Unter **Deploy-Anfragen** werden Änderungen an Resources von einem Server auf einen anderen gebracht, meist vom
Testserver auf den Live-Server. Niemand kopiert dafür selbst Dateien: Wer entwickelt, reicht eine
**Anfrage** ein, wer die Freigabe hat, überträgt sie. So ist jede Änderung nachvollziehbar, wird vorher
gesichert, lässt sich zurückrollen und bringt ihren Changelog-Text für die Spieler gleich mit.

Welche Server zur Auswahl stehen, richtet ein Admin unter **Einstellungen → Server** ein
([Server](../servers.md#deploy-anfragen)).

## Ablauf { #flow }

1. Jemand reicht eine Anfrage ein. Sie steht auf **Ausstehend**, das Team bekommt eine Meldung im Discord.
2. Jemand mit Übertragungsrecht startet den Transfer. Das Panel sichert zuerst die betroffenen Pfade auf
   dem Zielserver und kopiert dann die Dateien von der Quelle. Einen eigenen Freigabe-Schritt gibt es nicht:
   Der Start des Transfers ist die Freigabe, es entscheidet also, wer auf diesen Server übertragen darf.
3. Läuft alles durch, steht die Anfrage auf **Deployed**.
4. Mit **Changelog senden** gehen die Changelog-Zeilen aller deployten Anfragen gesammelt ins Discord.
   Die Anfragen stehen danach auf **Veröffentlicht**.

Auch **Veröffentlichen** auf den Inventar- und Garagen-Seiten legt eine Deploy-Anfrage an
([Spielinhalte](game-content.md)). Sie läuft danach denselben Weg.

## Deploy-Anfrage erstellen { #create data-rights="canCreateDeployRequest" }

In der Deploy-Liste oben rechts **+ Neue Anfrage**.

1. **Kategorie** wählen: Maps, Fahrzeuge, Kleidung oder Skripts.
2. **Änderungstyp** wählen: Neu, Geändert, Entfernt oder Fix.
3. **Changelog-Text** schreiben. Er ist für die Spieler sichtbar, also ohne Entwicklerwissen verständlich
   formulieren. **Ein Punkt je Zeile:** jede Zeile wird im Discord-Changelog und auf der Website ein
   eigener Punkt mit dem Emoji des Änderungstyps. Höchstens 10 Punkte mit je 200 Zeichen; Zähler und
   Vorschau unter dem Feld zeigen, wie es aussieht. Ein „-“ oder „•“ am Zeilenanfang entfernt das Panel.
4. Optional **🔒 Nur intern** anhaken: Die Zeile erscheint dann nicht im Changelog für die Spieler,
   sondern nur im [Team-Log](#team-log).
5. Optional **Plane-Tickets** verknüpfen (Kürzel oder Titel suchen). Ohne Plane sagt das Feld nur, dass Plane
   nicht angebunden ist; lass es leer. Mit Plane setzt das Panel den Status der Tickets dann selbst, je nach Fortschritt der Anfrage
   ([Plane](../integrations.md#plane)).
6. **Transfer-Modus** wählen (siehe unten). Im Zweifel bleibt es bei „Kopieren / Aktualisieren“.
7. **Server** wählen: **Quelle** und **Ziel**. Vorausgewählt sind der Arbeitsserver und das Standard-Ziel
   aus den Server-Einstellungen. Quelle und Ziel müssen verschiedene Server sein; „Nur löschen“ braucht
   keine Quelle.
8. Über **📁 Datei/Ordner hinzufügen** die betroffenen **Pfade** auswählen. Der Browser zeigt den Ordner
   `resources/` der Quelle, du tippst also nichts von Hand ab.
9. Optional eine **Interne Notiz** für das Team, etwa Abhängigkeiten oder Hinweise für die Übertragung.
10. **Anfrage einreichen**. Oben bestätigt eine Meldung die Anfrage mit ihrer Nummer; ebenso nach Bearbeiten,
    Zurückziehen und Abhaken.

### Transfer-Modi { #transfer-modes }

| Modus | Was beim Transfer passiert |
|---|---|
| 📤 Kopieren / Aktualisieren | Standard. Die Dateien der Quelle werden über den Stand auf dem Ziel kopiert. Dateien, die es auf der Quelle nicht mehr gibt, bleiben auf dem Ziel liegen |
| 🔁 Löschen + Neu-Upload | Die Pfade werden auf dem Ziel zuerst vollständig gelöscht und dann frisch von der Quelle kopiert. Nötig, wenn Dateien umbenannt oder entfernt wurden und alte Reste sonst hängen bleiben |
| 🗑️ Nur löschen (kein Upload) | Die Pfade werden auf dem Ziel gelöscht, es wird nichts kopiert. Für Inhalte, die ersatzlos verschwinden sollen |

!!! warning "Die beiden Lösch-Modi räumen wirklich ab"
    Was in diesen Pfaden auf dem Ziel liegt und nicht auf der Quelle, ist nach dem Transfer weg. Es bleibt
    nur die Sicherung, und die hebt das Panel nur so viele Tage auf, wie ein Admin eingestellt hat
    (Standard 7). Danach ist der alte Stand endgültig verloren und lässt sich nicht mehr zurückrollen.

### Anfrage ändern oder zurückziehen { #edit-withdraw }

Solange deine Anfrage auf **Ausstehend** steht, kannst du sie in der Liste über **✏️ Bearbeiten** ändern
oder über **🗑️ Zurückziehen** entfernen. Beides geht nur bei den eigenen Anfragen.

Admins können jede Anfrage bearbeiten, außer während eines Transfers oder Rollbacks. Ist eine Anfrage schon
übertragen, bleiben Pfade, Transfer-Modus und Server fest, damit Sicherung und Rollback dazu passen; Text,
Kategorie und Notiz lassen sich weiter ändern.

!!! warning "Zurückziehen löscht den Eintrag endgültig"
    Er taucht in keiner Liste und in keinem Changelog wieder auf. Die Dateien bleiben auf der Quelle,
    kommen aber nie auf dem Ziel an. Wer sie doch braucht, legt eine neue Anfrage an.

## Status { #status }

Oben in der Liste filterst du nach **Alle**, **Ausstehend**, **Deployed** und **Veröffentlicht**.

| Status | Bedeutung |
|---|---|
| ⏳ Ausstehend | Eingereicht, noch nicht übertragen |
| 🔄 Transfer läuft | Die Dateien werden gerade übertragen |
| ❌ Fehlgeschlagen | Der Transfer ist abgebrochen, der alte Stand wurde aus der Sicherung wiederhergestellt |
| ✅ Deployed | Auf dem Ziel angekommen, der Changelog fehlt noch |
| 📢 Veröffentlicht | Deployed und im Discord-Changelog bekanntgegeben |
| 🔄 Rollback läuft | Der Stand von vor dem Transfer wird gerade zurückgespielt |
| ↩️ Zurückgerollt | Das Ziel steht wieder auf dem Stand von vor dem Transfer |
| ❌ Rollback fehlgeschlagen | Das Zurückrollen ist abgebrochen; solange die Sicherung noch da ist, lässt es sich wiederholen |

In der Spalte **Pfade** steht unter den Pfaden, von welchem auf welchen Server die Anfrage geht.

## Anfragen übertragen { #transfer data-rights="canManageDeployRequests&canTransferDeployRequestsTest canManageDeployRequests&canTransferDeployRequestsLive" }

Übertragen, Zurückrollen und Abhaken brauchen **Deploy-Anfragen verwalten** und zusätzlich das Recht
für die Art des Zielservers: **Deploy-Anfragen auf Testserver übertragen** oder **Deploy-Anfragen auf
Live-Server übertragen**. Fehlt es, siehst du bei der Anfrage keinen Knopf.

1. Changelog-Text, Pfade, Server und Transfer-Modus der Anfrage prüfen.
2. **🚀 Transfer starten** klicken. Der Dialog nennt Quelle, Ziel und alle Pfade; bei den Lösch-Modi sagt
   er ausdrücklich, was gelöscht wird. Mit **Übertragen** bestätigen.
3. Unter der Zeile klappt der **Transfer-Fortschritt** auf: Balken mit Prozent und Tempo, darunter jede
   Datei. Die Seite darf offen bleiben; nach dem Neuladen erscheint ein laufender Transfer wieder, und am
   Ende aktualisiert sich die Liste selbst.
4. Schlägt der Transfer fehl, stellt das Panel den vorherigen Stand selbst wieder her. Die Anfrage steht auf
   **Fehlgeschlagen** und lässt sich mit **🔁 Erneut versuchen** wiederholen.
5. Unter dem Changelog-Text klappt danach **📄 Transfer-Protokoll** auf. Gab es Warnungen, etwa von der
   SSH-Verbindung, ist es gelb markiert und die Warnungen stehen oben.

Hat der Ersteller die Anfrage geändert, während du den Dialog offen hattest, startet nichts und die Seite
lädt neu. So wird nie etwas anderes übertragen als das, was du bestätigt hast. Startet ein Transfer nicht
(geändert, läuft schon, oder eine Anfrage ohne Pfade), nennt die Seite den Grund in einem roten Hinweis.

!!! note "Vor jedem Transfer wird gesichert"
    Das Panel legt den bisherigen Stand der betroffenen Pfade auf dem Ziel beiseite, bevor es etwas
    anfasst. Jeder Versuch bekommt seine eigene Sicherung. Einen Pfad, den es auf dem Ziel noch nicht gibt,
    muss es nicht sichern; das Transfer-Protokoll sagt dann genau das statt „gesichert“.

### Einen Transfer zurückrollen { #rollback }

Bei deployten und veröffentlichten Anfragen steht **↩️ Rollback**, solange die Sicherung existiert. Er
setzt die Pfade auf dem Ziel auf den Stand von vor dem Transfer zurück; Pfade, die neu waren, werden
entfernt, ebenso Ordner, die der Transfer dafür angelegt hat und die danach leer sind. Der Dialog nennt
das Datum, bis zu dem die Sicherung gilt. Ist ein Rollback fehlgeschlagen, heißt der Knopf **🔁 Rollback
erneut versuchen**.

Nach dem Rollback steht in der Spalte mit den Zeiten **↩️ Zeitpunkt von Person**, und unter dem
Changelog-Text klappt **↩️ Rollback-Protokoll** auf: welcher Pfad aus der Sicherung zurückkam und welcher
entfernt wurde.

!!! warning "Die Sicherung lebt nur begrenzt"
    Nach Ablauf der eingestellten Tage (Standard 7) verschwindet der Knopf, und der alte Stand ist nicht
    mehr wiederherstellbar. Was in der Zwischenzeit auf dem Ziel an denselben Pfaden geändert wurde,
    überschreibt ein Rollback ebenfalls. Zeigt der Zielserver inzwischen auf einen anderen Host oder Ordner,
    lehnt das Panel den Rollback ab.

### Von Hand abhaken { #manual }

Bei offenen und fehlgeschlagenen Anfragen steht neben dem Transfer-Knopf **Manuell transferiert, abhaken
✅** — für den Fall, dass die Dateien auf anderem Weg auf den Zielserver gekommen sind. Er ändert nichts
auf dem Server, sondern hakt die Anfrage nur als deployed ab: Das Panel legt keine Sicherung an, einen
Rollback gibt es dann nicht. Im Transfer-Protokoll steht oben, dass von Hand abgehakt wurde. Prüfe vorher
selbst, dass die Dateien wirklich auf dem Zielserver liegen. Ältere Anfragen ohne geprüfte Pfadliste haben
nur diesen Weg.

!!! note "Quelle und Ziel im selben Ordner"
    Zeigen Quell- und Zielserver auf denselben `resources/`-Ordner oder liegt einer im anderen, lehnt das
    Panel die Anfrage schon beim Anlegen ab. Steht eine solche Anfrage trotzdem in der Liste, etwa weil ein
    Server danach umgestellt wurde, steht dort ein roter Hinweis statt des Transfer-Knopfs: die Server der
    Anfrage ändern.

## Changelog ins Discord senden { #changelog data-rights="canManageDeployRequests" }

Oben in der Deploy-Liste steht **📋 Changelog senden** mit der Zahl der bereiten Zeilen. Der Dialog baut
daraus die Discord-Nachricht.

1. **📋 Changelog senden** öffnen. Je deployter Anfrage steht dort ihre Zeile, ein Punkt je Zeile.
   Änderungen am Text speichern beim Verlassen des Felds. Je Zeile kannst du zwischen öffentlich und
   **🔒 intern** umschalten oder sie mit **×** verwerfen.
2. Gleiche öffentliche Zeilen bekommen das Schild **doppelt**; eine davon verwerfen.
3. Über **+ Zeile ohne Deploy-Anfrage** kommt eine Zeile dazu, die zu keiner Anfrage gehört.
4. Rechts steht die **Vorschau**. Kopf und Fuß kommen aus der Vorlage **Changelog-Post** (Einstellungen →
   Discord → Vorlagen). Bei Bedarf **Accent-Farbe** ändern oder Bausteine ergänzen (**+ Text**,
   **─ Trenner**, **📋 Section**). Erst die Zeilen ordnen, dann die Bausteine: jede Änderung an einer Zeile
   baut die Vorschau neu auf.
5. **Senden & Veröffentlichen**. Die Anfragen wechseln auf **Veröffentlicht**. Ein sehr langer Changelog
   wird auf mehrere Nachrichten verteilt.

Interne Zeilen kommen nicht in den Post, werden aber beim Senden mit abgehakt.

!!! tip "Tippfehler im gesendeten Changelog?"
    Der Link **Gesendete Changelogs bearbeiten** unten im Dialog führt zu den gesendeten Changelogs. Dort
    öffnet sich jede Nachricht im Embed-Builder und lässt sich in Discord korrigieren, ohne neu gepostet zu
    werden ([Gesendete Embeds](embed-builder.md#sent)).

Senden geht nur auf der Panel-Instanz, die an Discord sendet
([Zwei Instanzen, ein Bot](../discord.md#zwei-instanzen-ein-bot)).

## Team-Log { #team-log }

**🔒 Team-Log** oben in der Deploy-Liste zeigt alle internen Changelog-Zeilen, neueste zuerst. Sie kommen
nie in den Discord-Post und nie auf die Website. Filtern lässt sich nach Kategorie, suchen nach Text,
Ticket, Name oder Anfrage-Nummer.

## Roadmap { #roadmap }

Unter **Roadmap** stehen Plane-Tickets mit den Labels, die ein Admin für die Roadmap ausgewählt hat, dazu
Punkte ohne Ticket. Spieler sehen nur Punkte, die **freigeschaltet** sind und einen **Spielertitel**
haben, und nur in den öffentlichen Abschnitten.

| Abschnitt | Für Spieler sichtbar |
|---|---|
| Release geplant, Im Testing, In Progress, In Planung | ja |
| Ausgeblendet, Erschienen, Entfernt | nein, nur das Team |

Bei Tickets bestimmt der Status in Plane den Abschnitt. Welcher Plane-Status zu welchem Abschnitt gehört
und welcher als „live“ gilt, legt ein Admin in den Plane-Zuordnungen fest
([Roadmap und Website](../integrations.md#roadmap-und-website)). Wechselt ein Ticket auf den Live-Status,
gilt der Punkt als **Erschienen**. Statuswechsel kommen nach etwa 20 Sekunden an, die offene Seite
aktualisiert sich selbst. Ist das automatische Veröffentlichen eingeschaltet, bearbeitet das Panel zwei
Minuten nach einem Abschnittswechsel eines freigeschalteten Punkts den Roadmap-Post im Discord von selbst;
mehrere Wechsel kurz hintereinander werden eine Bearbeitung.

Den Bereich eines Punkts liefert das gleichnamige Plane-Modul. **Ohne Bereich lässt sich ein Punkt nicht
freischalten**; oben auf der Seite steht dann ein Hinweis.

### Roadmap pflegen { #roadmap-manage data-rights="canManageDeployRequests" }

| Knopf | Was er tut |
|---|---|
| **Freischalten** / **Zurückziehen** | Punkt für Spieler sichtbar machen oder wieder verstecken |
| **Bearbeiten** | Spielertitel, Kurztext für die Website, Bereich (überschreibt das Plane-Modul nur im Panel), Abschnitt (nur ohne Ticket), Plane-Ticket verknüpfen |
| **Als erschienen markieren** / **Doch nicht erschienen** | im Bearbeiten-Dialog; setzt den Punkt von Hand auf Erschienen oder nimmt das zurück. Ein „Doch nicht erschienen“ bleibt, bis das Ticket erneut auf den Live-Status wechselt |
| **+ Punkt ohne Ticket** | Punkt anlegen, der zu keinem Plane-Ticket gehört |
| **↻ Mit Plane abgleichen** | Abgleich sofort statt nächtlich |
| **Roadmap aktualisieren** | zeigt den neuen Post mit Vorschau und dem Vergleich zum letzten Stand; **Post bearbeiten** ändert den bestehenden Roadmap-Post. Reaktionen und Link bleiben, der Rollen-Ping löst nicht erneut aus |
| **Website-Daten neu schreiben** | schreibt die Dateien für die Website neu, falls eingerichtet |
| **Changelog-Archiv übernehmen** | nimmt ältere Changelog-Posts aus dem Discord-Kanal auf, damit sie auf der Website erscheinen. In Discord ändert sich nichts |

**Löschen** im Bearbeiten-Dialog (bei Punkten ohne Roadmap-Label oder mit in Plane gelöschtem Ticket) nimmt
einen Punkt nur aus dem Panel. Nach Plane schreibt die Roadmap nie etwas zurück.
