# Twitch

Der Bereich **Twitch** macht zwei Dinge: Er postet im Discord, sobald ein hinterlegter Streamer live geht,
hält den Beitrag aktuell und räumt ihn beim Offlinegehen ab. Und er zeichnet auf, wie lange und vor wie
vielen Zuschauern gestreamt wurde.

Die Verbindung zu Twitch richtet ein Admin ein ([Integrationen](../integrations.md#twitch)). Discord-Posts
gehen nur von der Panel-Instanz aus, die an Discord sendet
([Zwei Instanzen, ein Bot](../discord.md#zwei-instanzen-ein-bot)).

## Die Streamer-Übersicht { #overview }

Die Tabelle **Überwachte Streamer** zeigt für jeden hinterlegten Account Stufe, ob er gerade live ist, Titel, Kategorie, Zuschauer und ob ein Discord-Konto verknüpft ist. Status, Titel und Zuschauer
aktualisieren sich von selbst. **Anzeigen** öffnet die Seite eines Streamers.

!!! warning "Die Zahlen entstehen erst beim Zusehen"
    Twitch gibt vergangene Zuschauerzahlen nicht heraus. Die Statistik stammt nur aus der laufenden Messung
    des Panels. Was nicht mitgeschrieben wurde, ist **dauerhaft weg und lässt sich nicht nachladen**: für die
    Zeit vor dem Einrichten gibt es keine Daten, und für einen pausierten oder gelöschten Streamer entsteht
    keine.

## Die Streamer-Seite { #streamer-page }

Die Seite eines Streamers fasst alles zusammen:

- **Stammdaten:** wann er im Panel angelegt wurde, wie alt sein Twitch-Account ist, wann er zuletzt live war.
- **Creator-Stufe, Discord-Verknüpfung und Notiz:** mit dem Recht **Streamer verwalten** direkt auf der Seite
  änderbar (Stift neben dem Wert).
- **Wochen-Kennzahlen:** Streams, Streamzeit, Ø- und Höchst-Zuschauerzahl, mit Pfeilen zum Blättern durch die
  Kalenderwochen.
- **Stream-Historie:** die einzelnen Streams mit Zeitraum, Dauer, Zuschauern, Titel und Kategorie.

!!! note "Ein Stream zählt in die Woche, in der er begonnen hat"
    Ein Stream über Mitternacht am Sonntag bleibt vollständig in der alten Woche. In die Zukunft lässt sich
    nicht blättern.

Ist die Titel-Whitelist aktiv, steht neben jeder Kennzahl eine zweite Spalte **mit unserem Titel**: nur die
Streams, deren Titel auf die Whitelist passt. Ohne aktive Whitelist zählt jeder Stream, und die Spalte
entfällt.

Die **Creator-Stufe** (Creator, Creator Plus, Creator Ultra) vergibt immer ein Mensch. Die Wochenzahlen sind
Entscheidungsgrundlage, heben oder senken die Stufe aber nie von selbst. „Nicht eingestuft“ ist ein gültiger
Zustand und die Voreinstellung.

## Streamer verwalten { #manage-streamers data-rights="admin canManageTwitchStreamers" }

### Streamer hinzufügen { #add-streamer }

1. In der Übersicht **+ Streamer** klicken.
2. Den **Twitch Account** eintragen. Er wird bei Twitch geprüft; ein Tippfehler wird abgelehnt statt still
   angelegt.
3. Optional einen **Discord-User** verknüpfen, eine **Creator-Stufe** setzen und eine **Notiz** hinterlegen.
   Alles lässt sich später auf der Streamer-Seite ändern.
4. **Hinzufügen**.

### Pausieren statt löschen { #pause }

**Pausieren** (auf der Streamer-Seite) stoppt die Abfrage: kein Discord-Post mehr und keine neuen Messwerte.
Die bisherige Historie bleibt erhalten und läuft weiter, sobald du ihn mit **Aktivieren** wieder einschaltest.
Das ist der richtige Weg für jemanden, der gerade nicht streamt.

!!! danger "Löschen nimmt die Historie mit"
    Mit dem Streamer verschwinden alle aufgezeichneten Streams, Zeiten und Zuschauerzahlen, endgültig.
    Eine offene Live-Nachricht in Discord wird gelöscht. Wer nur eine Pause macht, wird pausiert, nicht gelöscht.

## Twitch-Benachrichtigungen einstellen { #notifications data-rights="admin canManageTwitchConfig" }

Unter der Streamer-Tabelle liegt die Karte **Konfiguration**.

| Einstellung | Was sie bewirkt |
|---|---|
| Benachrichtigungs-Kanal | Der Discord-Kanal, in dem die Live-Beiträge erscheinen |
| Ping-Rolle | Die Rolle, die beim Livegehen erwähnt wird, nur beim ersten Post je Stream, nicht bei jeder Aktualisierung |
| Nachrichtentext | Der Text über dem Beitrag. Platzhalter wie `{displayName}`, `{title}`, `{game}`, `{viewers}` und `{url}` werden beim Senden eingesetzt; die erlaubten stehen unter dem Feld |
| Titel-Whitelist | Kommagetrennte Stichwörter. Ein Treffer im Stream-Titel genügt, Groß- und Kleinschreibung ist egal |
| Titel-Whitelist aktiv | Schaltet die Titelprüfung ein. Ist sie aus, gilt jeder Titel als passend |
| Twitch-Benachrichtigungen aktiv | Hauptschalter für die Discord-Posts |

Farbe, Titel und Felder des Beitrags stehen in der Vorlage **Twitch: live** unter Einstellungen → Discord →
Vorlagen; die pflegen Admins ([Nachrichtenvorlagen](../discord.md#nachrichtenvorlagen)).

!!! warning "Die Titel-Whitelist entscheidet mit, ob überhaupt gepostet wird"
    Passt der Titel zu keinem Stichwort, entsteht kein Beitrag, und ein stehender Beitrag wird gelöscht,
    sobald der Streamer den Titel ändert. Eine zu enge Whitelist lässt Streamer also unbemerkt verschwinden.

!!! note "Der Hauptschalter stoppt die Posts, nicht die Messung"
    Auch mit abgeschalteten Benachrichtigungen zeichnet das Panel Streamzeiten und Zuschauerzahlen weiter
    auf. Nicht mehr gemessen wird erst, wenn ein Streamer **pausiert** wird.

!!! note "Rollen vergibt das Panel nicht"
    Die Ping-Rolle ist nur Ziel der Erwähnung. Zuweisen müssen sich die Mitglieder sie im Discord selbst.
