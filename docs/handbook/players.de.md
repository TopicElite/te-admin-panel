# Spieler

Die Spielerliste enthält alle Spieler, die das Panel kennt: jeden, der dem Discord-Server beigetreten ist
oder sich mit dem Spielserver verbunden hat. Discord-Bots kommen nicht hinzu; der eigene Bot (Autor automatischer
Sanktionen) und Bots aus älteren Versionen stehen mit der Marke **Bot** in der Liste. Zu jedem Spieler gibt es eine **Akte** mit Kennungen,
Charakteren, Notizen und Sanktionen.

## Spielerliste { #player-list }

1. Klicke in der Seitenleiste auf **Benutzer**.
2. Die Tabelle zeigt Name, Discord-ID, Discord-Tag, FiveM-Status, Tags, **Erster Join**, **Letzter Join**
   (bei importierten Spielern leer, bis sie wieder auf den Server joinen) und **Spielzeit**. Ein Klick auf einen Spaltenkopf sortiert, die Sortierung merkt sich das Panel.
3. Tippe ins Suchfeld. Gesucht wird nach Name, Discord-ID, FiveM-Name, Lizenz und Steam-ID; die Liste
   aktualisiert sich beim Tippen, ohne `Enter`.
4. Grenze die Liste bei Bedarf über die Filter ein: **Streamer**, **Donator**, **Online**, **Beobachtung**
   und – mit dem Recht für Analyse-Beobachtungen – **Analyse**.
5. Klicke bei einem Spieler auf **Anzeigen**, um seine Akte zu öffnen.

### FiveM-Suche { #fivem-search }

Suchst du einen Spieler über seinen Charakter, klicke auf **FiveM Suche**. Fülle mindestens eines der Felder
**Vorname**, **Nachname**, **Job** oder **Gang** aus; alle ausgefüllten Felder müssen zutreffen. Solange der
Filter aktiv ist, steht über der Liste ein Hinweis mit den gefundenen Charakteren. **Filter entfernen** hebt
ihn wieder auf.

Die FiveM-Suche liest die Charaktere aus der Spiel-Datenbank, die Liste zeigt aber nur Spieler, die das Panel
schon kennt. Findet sie Charaktere und die Liste bleibt bei **Benutzer: 0**, gehören diese Charaktere zu
Spielern, die weder dem Discord noch dem Spielserver beigetreten sind, seit das Panel läuft, und die auch nicht
importiert wurden. Sie erscheinen nach ihrem nächsten Beitritt; ältere Bestände holt ein Administrator über
den Import herein. Ohne Spieler gibt es auch keinen Weg vom Charakterprofil zur Akte.

## Die Spielerakte { #player-file }

### Kopf und Kennzahlen { #header }

Oben in der Akte stehen Name, Discord-Tag und Abzeichen: **Owner**, **Admin** oder **Team**, wenn der Spieler
zum Team gehört, **Beobachtung**, Rollen wie Streamer, und der aktuelle Discord-Status (etwa
„Discord-Timeout bis …“, „Discord gebannt“ oder „Nicht auf dem Discord“). Dieser Status kommt live aus Discord.

Ein gelbes Warndreieck neben dem Namen bedeutet **Mehrere IDs erkannt**, ein rotes **Geteilte IDs mit
anderen Usern**: Andere Konten nutzen dieselben Kennungen. Ein Klick zeigt die Details und verlinkt die
anderen Konten.

Darunter stehen Discord-ID, **Discord Beitritt** und **Discord Verlassen**, die Datenbank-ID und – sobald der
Spieler auf dem Server war – **Erster Join** und **Spielzeit**. Ist der Spieler zugleich Teammitglied, führt
**Team-Profil** zu seinem Eintrag im Team (siehe [Team](team.md)).

Rechts im Kopf liegen die Aktionsknöpfe. Du siehst nur die, für die du ein Recht hast: **Beobachtung**,
**Notiz**, **Verwarnen**, **Temp. Bannen**, **Bannen**, **Discord Timeout** und **Discord Bann**. Wie du
sanktionierst, steht unter [Sanktionen](sanctions.md).

### Reiter der Akte { #tabs }

| Reiter | Inhalt |
|---|---|
| **Charaktere** | Alle Charaktere mit Job, Gang, letztem Login, Online- und Einreise-Status; **Details ›** öffnet den Charakter (siehe [Charaktere](characters.md)) |
| **IDs** | FiveM-Namen und alle Kennungen: Lizenzen, Steam, Xbox Live, FiveM, Hardware-IDs |
| **Security** | Discord-Kontoalter, Security-Whitelist und CheaterStats-Einträge (siehe [Security und CheaterStats](players.md#security)) |
| **Anticheat** | Screenshots und Videos vom Anticheat (siehe [Screenshots und Videos](players.md#anticheat-media)) |
| **Rechte** | FiveM-Gruppen und einzelne ACEs des Spielers, global oder je Charakter |
| **Tickets** | Alle Discord-Tickets des Spielers mit Kategorie, Status und Datum; bei gelöschten Tickets das Transcript, wenn du es sehen darfst |
| **Reports** | Reports aus dem Spiel, die der Spieler erstellt hat oder in denen er erfasst wurde, dazu ein Report-Verbot (siehe [Reports aus dem Spiel](discord.md#reports)) |

Manche Reiter erscheinen nur, wenn es Inhalt gibt oder du das passende Recht hast. FiveM-Gruppen und ACEs ändern darf nur, wer FiveM-Rechte
verwalten darf, und nie bei sich selbst (außer Admins).

### Aktivitäten { #activity }

Rechts in der Akte steht der Verlauf. **Alle** zeigt alles in zeitlicher Reihenfolge: Sanktionen und deren
Widerruf, Notizen, Beobachtungen, Discord-Beitritt und -Austritt, Online-/Offline-Zeiten von Spieler und
Charakter und Einreisen. Die weiteren Reiter filtern: **Verwarnungen**, **Temp. Banns**, **Banns**, **Discord**,
**Notizen**, **Analyse** und **Beobachtungen**.

Sanktionen siehst du nur mit dem Recht **Sanktions-Aktivitäten anzeigen**. Ohne es fehlen die Reiter
**Verwarnungen** bis **Discord**, und über dem Verlauf steht, dass Sanktionen ausgeblendet sind — auch eine
Verwarnung, die du gerade selbst vergeben hast, erscheint dann nicht.

## Notizen anlegen { #notes data-rights="canCreateUserNotes" }

Notizen halten Beobachtungen zu einem Spieler fest. Alle Teammitglieder, die Spieler einsehen dürfen, sehen
sie.

Typische Anlässe:

- auffälliges Verhalten, das noch keine Sanktion rechtfertigt
- Hinweise auf Regelbrüche, die noch geprüft werden
- Absprachen mit dem Spieler
- positive Hinweise

So legst du eine Notiz an:

1. Öffne die Akte und klicke oben auf **Notiz**.
2. Wähle bei Bedarf unter **Template auswählen** eine Vorlage.
3. Schreibe die Notiz: Was hast du beobachtet, wann, gibt es Beweise?
4. Klicke auf **Notiz erstellen**. Die Notiz erscheint sofort im Verlauf.

!!! tip "Guter Notizstil"
    Datum, Uhrzeit, Beobachtung, Kontext: „Am 15.06. gegen 21 Uhr mit auffällig hoher Geschwindigkeit
    gesehen, Clip liegt im Support-Kanal. Noch keine Sanktion, erstes Vorkommen.“

Notizen entstehen auch an anderer Stelle: über das Kontextmenü **Notiz anlegen** an einem Discord-Nutzer und
automatisch aus der Dokumentation eines Voice-Supports (siehe [Voice-Support](discord.md#voice-support)).

## Notizen bearbeiten { #edit-notes data-rights="canEditUserNotes" }

1. Suche die Notiz im Verlauf (Reiter **Alle** oder **Notizen**).
2. Klicke auf **Bearbeiten**, passe den Text an und klicke auf **Notiz speichern**.

Jede Änderung bleibt nachvollziehbar: **Verlauf** an der Notiz zeigt alle früheren Fassungen. Ändere Notizen
nur, um Fehler zu korrigieren oder Veraltetes zu aktualisieren.

## Notizen löschen { #delete-notes data-rights="canDeleteUserNotes" }

1. Klicke an der Notiz auf **Löschen**. Eine Rückfrage gibt es nicht.
2. Hast du dich vertan, klicke in der Meldung „Notiz gelöscht.“ oben auf **Rückgängig**. Die Meldung bleibt stehen,
   bis du sie schließt oder die Seite verlässt.

Eine gelöschte Notiz verschwindet nicht spurlos: Im Verlauf steht danach „Notiz gelöscht“, und über
**Verlauf** sind Inhalt und Änderungen weiter einsehbar. **Wiederherstellen** an dieser Karte holt die Notiz
auch später noch zurück; der Knopf braucht dieselben Rechte wie das Löschen (bei Analyse-Notizen zusätzlich
`canDeleteAnalyzeNotes`).

## Beobachtung { #observation data-rights="canChangeObservation canChangeObservationAnalyse" }

Die Beobachtung markiert einen Spieler als auffällig. Die Markierung sieht das ganze Team in der Akte und in der
Spielerliste (Filter **Beobachtung**). Ist ein Discord-Kanal dafür eingerichtet, meldet das Panel dort den Start
der Beobachtung und jedes Mal, wenn der Spieler auf den Server kommt.

Setze eine Beobachtung, wenn ein Spieler mehrfach negativ aufgefallen ist, ein begründeter Verdacht geprüft wird
oder das Team beim nächsten Kontakt besonders aufmerksam sein soll.

1. Klicke in der Akte auf **Beobachtung**. Der Dialog zeigt den aktuellen Stand.
2. Gib einen **Grund** an.
3. Klicke auf **Status ändern**. Der Status wird umgeschaltet: Eine aktive Beobachtung endet, eine inaktive
   beginnt.

Mit dem Recht für Analyse-Beobachtungen gibt es zusätzlich den Schalter **Analyse-Beobachtung**. Er ändert eine
getrennte Markierung, die nur Teammitglieder mit diesem Recht sehen.

!!! tip
    Lege zusätzlich eine Notiz an, warum du den Spieler beobachtest. So weiß das Team, worauf es achten soll.

## Analyse-Notizen { #analysis data-rights="canViewAndCreateAnalyzeNotes" }

Analyse-Notizen sind für ausführlichere, interne Einschätzungen gedacht, etwa bei Verdacht auf koordiniertes
Cheating oder um Beweise vor einer Entscheidung zusammenzufassen. Sie sieht nur, wer Analyse-Notizen einsehen
darf; sie stehen im Reiter **Analyse**.

1. Klicke in der Akte auf **Notiz**.
2. Setze den Schalter **Analyse-Notiz**.
3. Schreibe deine Einschätzung und klicke auf **Notiz erstellen**.

Bearbeiten und Löschen funktionieren wie bei normalen Notizen, brauchen aber eigene Rechte für Analyse-Notizen.
Kurze Beobachtungen gehören in normale Notizen.

## Whitelist { #whitelist data-rights="canWhitelist canRevokeWhitelist" }

Im Kopf der Spielerakte steht das Abzeichen **Whitelist**, sobald der Spieler gewhitelistet ist; der Tooltip sagt,
wann und von wem.

- **Erteilen:** Klicke auf **Whitelist erteilen** (`canWhitelist`). Das Panel hält die Whitelist fest und vergibt die
  Discord-Rolle, die unter **Einstellungen → Discord** „Whitelist vergeben“ zugeordnet ist. Ohne zugeordnete Rolle
  wird die Whitelist nur im Panel festgehalten; der Knopf weist darauf hin.
- **Entziehen:** Klicke auf **Whitelist entziehen** (`canRevokeWhitelist`), gib einen Grund ein und bestätige. Das
  Panel markiert die Whitelist als entzogen und nimmt die Discord-Rolle weg.

## Einreise { #immigration data-rights="canWhitelist" }

**Aktivitäten → Einreise** zeigt die Charaktere, die auf die Einreise warten und online sind, die Beamten im
Einreise-Dienst und die letzten 50 Einreisen.

- **Ausstehende Charaktere** kommen live vom Game-Server, wenn das Einreise-Skript sie meldet (der Betreiber trägt
  dafür ein paar te_bridge-Aufrufe ins Skript ein, siehe die Bridge-Doku für Entwickler); dann zeigt die
  Spalte **Auf dem Server**, wie lange sie schon warten. Sonst liest das Panel sie aus der Spiel-Datenbank (nur den
  Charakter, den ein Spieler gerade spielt).
- **Einreisen** lässt einen Charakter einreisen. Du musst selbst im Spiel sein; dein Charakter zählt als
  Beamter. Lässt sich das Einreise-Skript nicht aus dem Panel auslösen, sagt die Meldung das; dann reist du
  den Spieler im Spiel ein.
- Jede Einreise, im Spiel oder aus dem Panel, steht im Log und in der Aktivität des Spielers und zählt für den
  Beamten in der [Support-Aktivität](team.md#support-activity).

Zeigt die Seite einen Hinweis, dass der Einreise-Status aus der Datenbank abgeschaltet ist, kennt die
Zuordnung der Spiel-Datenbank noch keine Einreise; die Live-Liste geht trotzdem. Ein Administrator richtet das unter
**Einstellungen → Server → Datenbank** ein.

## Sanktionshistorie { #sanction-history data-rights="canViewUserSanctionsActivity admin" }

Die Reiter **Verwarnungen**, **Temp. Banns**, **Banns** und **Discord** zeigen alle Sanktionen des Spielers. Jede
Karte nennt:

- die Art (Verwarnung, verbale Verwarnung, temporärer oder permanenter Bann, Discord-Timeout oder -Bann)
- Datum, Grund und wer sie ausgesprochen hat
- bei temporären Sanktionen das Ende
- bei aufgehobenen Sanktionen den Widerrufsgrund, wann und von wem
- bei Banns eine txAdmin- oder Anticheat-ID und einen Hinweis „Ban-Evasion“, wenn der Bann von einem anderen
  Konto übernommen wurde

Eine serverweite Liste aller Sanktionen findest du unter **Aktivitäten → Benutzer**; dort filterst du nach Art.

!!! tip
    Schau vor jeder neuen Sanktion in die Historie. So weißt du, ob der Spieler schon vorbelastet ist.

## Aktionen am FiveM-Konto { #fivem-account data-rights="canKickFiveMPlayer canChangeLicenseForFiveMCharacter canManageCharSlots" }

Im Reiter **Charaktere** findest du, je nach Recht:

!!! note "Vorbedingung"
    Den Reiter **Charaktere** gibt es erst, wenn das Panel den Spieler in der Spiel-Datenbank findet: Er war über
    seine Kennungen (Lizenz, Discord) mit einem FiveM-Konto auf dem Server und hat mindestens einen Charakter. Bei
    einem Spieler, der nur aus Discord oder einem Import bekannt ist, fehlt der Reiter, und damit auch **Kick**,
    **Lizenz ändern** und **Charakter-Slots**. Gekickt werden kann nur, wer gerade auf dem Server ist.

- **Kick**: wirft den Spieler mit Grund vom Server.
- **Lizenz ändern**: überträgt alle Charaktere von einer alten auf eine neue Lizenz, etwa nach einem neuen
  Rockstar-Konto. Ist der Spieler online, wird er dabei gekickt.
- **Charakter-Slots**: wie viele Charaktere der Spieler anlegen darf. Ändere die Zahl und klicke auf
  **Speichern**. Nur sichtbar, wenn der Server mehrere Charaktere je Spieler erlaubt und das Panel weiß, wo
  das Multichar-Skript die Slots ablegt.

## Security und CheaterStats { #security data-rights="canViewSecurityWhitelist" }

Der Reiter **Security** zeigt das Alter des Discord-Kontos, ob der Spieler auf der Security-Whitelist steht
(mit Grund und welche Prüfungen ignoriert werden) und die gespeicherten CheaterStats-Ergebnisse:

- **Server-Einträge**: auf welchen anderen Servern der Spieler auffällig wurde.
- **Sonstige CS-Abfragen**: weitere Abfragen wie die erweiterte Suche nach Lizenz oder Name.

Jede Abfrage kostet Tokens. Auslösen darfst du sie nur mit eigenem Recht; gespeicherte Ergebnisse siehst du
trotzdem. Mit dem Recht zum Bearbeiten der Whitelist kannst du den Spieler hier hinzufügen, den Eintrag ändern
oder entfernen. Einstellungen dazu: [Administration](administration.md).

## Screenshots und Videos vom Anticheat { #anticheat-media data-rights="canTriggerAnticheatMedia" }

Ist der Spieler online, löst du im Reiter **Anticheat** einen **Screenshot** oder ein Video aus (Länge in
Sekunden, dann **Video aufnehmen**). Die Aufnahmen erscheinen in der Liste darunter und lassen sich öffnen oder
löschen.
