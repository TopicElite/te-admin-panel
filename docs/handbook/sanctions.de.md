# Sanktionen

Sanktionen sprichst du in der Akte eines Spielers aus (siehe [Spieler](players.md)). Das Panel kennt
Verwarnungen, temporäre und permanente Banns für den Spielserver sowie Timeouts und Banns auf dem Discord-Server.

## Grundsätze { #principles }

| Stufe | Wofür |
|---|---|
| **Verwarnung** | erstes oder leichtes Vergehen; der Spieler wird informiert |
| **Temporärer Bann** | wiederholtes Vergehen oder schwerer Einzelfall; Sperre bis zu einem festen Zeitpunkt |
| **Permanenter Bann** | sehr schweres Vergehen oder wiederholter Missbrauch trotz früherer Sanktionen |

Welche Stufe für welchen Verstoß gilt, legen eure Regeln fest. Vor jeder Sanktion:

1. Beweise sichern (Screenshot, Video, Uhrzeit, Ort).
2. Die Sanktionshistorie des Spielers prüfen.
3. Bei Unsicherheit erst nachfragen, dann handeln.
4. Einen klaren, nachvollziehbaren Grund angeben – ein anderes Teammitglied muss die Entscheidung später
   verstehen können.

!!! note
    Je Teammitglied sind höchstens fünf Sanktionen pro Minute möglich (Spielserver und Discord zusammen).

## Sanktionsvorlagen nutzen { #templates }

Für häufige Gründe gibt es Vorlagen. In den Dialogen für Verwarnung, temporären Bann, Bann und Notiz steht dann
das Feld **Template auswählen**:

1. Wähle die passende Vorlage. Der Text landet im Begründungsfeld.
2. Beim temporären Bann setzt eine Vorlage mit Dauer auch das Ende des Banns.
3. Passe den Text an den konkreten Fall an, bevor du bestätigst.

Vorlagen anlegen und pflegen: [Sanktionsvorlagen verwalten](groups.md#sanction-templates).

## Verwarnung aussprechen { #warn data-rights="canWarn" }

Eine Verwarnung hält ein Fehlverhalten offiziell fest. Sie passt etwa beim ersten Verstoß gegen leichtere Regeln
oder als letzte Warnung vor einem Bann.

1. Öffne die Akte und prüfe die Sanktionshistorie.
2. Klicke auf **Verwarnen**.
3. Wähle eine Vorlage oder schreibe den **Grund der Verwarnung**.
4. Setze bei Bedarf **Verbale Verwarnung**: Dann ist es nur eine mündliche Ermahnung, keine offizielle
   Verwarnung. Sie steht trotzdem in der Akte.
5. Setze **Benutzer benachrichtigen**, wenn der Spieler eine Nachricht auf Discord und im Spiel bekommen soll.
6. Klicke auf **Verwarnung erstellen**.

!!! tip "Guter Grund"
    „Beleidigung eines anderen Spielers im Chat (15.06., 20:30 Uhr), auf die Chatregeln hingewiesen.“ –
    nicht nur „Beleidigung“.

## Temporären Bann aussprechen { #temp-ban data-rights="canTempBan" }

Ein temporärer Bann sperrt den Spieler bis zu einem festen Zeitpunkt vom Server.

1. Öffne die Akte und prüfe die Sanktionshistorie.
2. Klicke auf **Temp. Bannen**.
3. Wähle eine Vorlage oder schreibe den **Grund des Banns**.
4. Setze unter **Bann endet am** Datum und Uhrzeit, mindestens zehn Minuten in der Zukunft. Darüber zeigt das
   Panel die daraus folgende Dauer.
5. Setze bei Bedarf **Benutzer benachrichtigen**.
6. Klicke auf **Bann erstellen**. Ist der Spieler online, fliegt er sofort vom Server.

## Permanenten Bann aussprechen { #ban data-rights="canBan" }

Der permanente Bann ist die schwerste Sanktion. Er passt etwa bei Cheats mit klaren Beweisen oder bei
wiederholtem Missbrauch trotz temporärer Banns.

!!! warning "Vor jedem permanenten Bann"
    Sichere alle Beweise und sprich dich ab, wie es eure Regeln vorsehen.

1. Öffne die Akte und klicke auf **Bannen**.
2. Wähle eine Vorlage oder schreibe einen ausführlichen **Grund des Banns**.
3. Setze bei Bedarf **Benutzer benachrichtigen**.
4. Klicke auf **Permanent bannen**. Der Spieler wird sofort und dauerhaft gesperrt.

## Banns aus txAdmin und vom Anticheat { #external-bans }

Banns, die in txAdmin oder vom Anticheat verhängt werden, landen ebenfalls in der Akte, mit txAdmin- bzw.
Anticheat-ID. Ist ein Discord-Kanal für Banns eingerichtet, erscheinen sie dort als Meldung. War das Panel in dem
Moment nicht erreichbar, kommen sie nach, sobald es wieder läuft: In der Akte stehen sie mit der echten Uhrzeit,
die Discord-Meldung trägt den Hinweis „Nachgeliefert, eigentlich um …“.

## Ban-Evasion { #ban-evasion }

Verbindet sich jemand mit Kennungen eines gebannten Kontos über ein anderes Konto, übernimmt das Panel den Bann
auf das neue Konto. Die Karte in der Akte zeigt dann „Ban-Evasion – Kopiert von“ mit einem Link zum
ursprünglichen Konto.

## Sanktionen widerrufen { #revoke data-rights="canRevokeWarn canRevokeTempBan canRevokeBan" }

Widerrufe eine Sanktion, wenn sie auf falschen Informationen beruhte, nach einem erfolgreichen Einspruch oder bei
einem technischen Fehler (etwa einem doppelten Eintrag). Bist du unsicher, kläre es vorher ab.

Widerrufene Sanktionen bleiben in der Akte sichtbar, mit Widerrufsgrund, Zeitpunkt und wer sie aufgehoben hat.

### Verwarnung widerrufen { #revoke-warn data-rights="canRevokeWarn" }

1. Suche die Verwarnung im Verlauf (Reiter **Alle** oder **Verwarnungen**).
2. Klicke auf **Verwarnung widerrufen**.
3. Gib den **Grund des Widerrufs** an und bestätige im Dialog mit **Verwarnung widerrufen**.

### Bann aufheben { #revoke-ban data-rights="canRevokeTempBan canRevokeBan" }

1. Suche den aktiven Bann im Verlauf (Reiter **Alle**, **Temp. Banns** oder **Banns**).
2. Klicke auf **Bann aufheben**.
3. Gibt es zu dem Bann Ban-Evasion-Kopien, erscheint der Schalter **Verknüpfte Banns aufheben**. Setze ihn, um
   den ursprünglichen Bann und alle Kopien mit aufzuheben.
4. Gib den **Grund des Widerrufs** an und bestätige im Dialog mit **Bann aufheben**. Der Spieler kann sich danach wieder
   verbinden.

Ein temporärer Bann, dessen Ende vorbei ist, trägt im Verlauf das Abzeichen **Abgelaufen** und hat keinen Knopf
**Bann aufheben** mehr: Er wirkt nicht mehr, es gibt nichts aufzuheben.

Temporäre und permanente Banns brauchen jeweils ein eigenes Recht zum Aufheben.

### Banns vom Anticheat aufheben { #anticheat-unban data-rights="canRevokeBan" }

Einen Anticheat-Bann (WaveShield) hebt das Panel an zwei Stellen auf: im Panel und beim Anticheat. Am
aufgehobenen Bann steht danach „WaveShield: …“.

| Anzeige | Bedeutung |
|---|---|
| bei WaveShield entbannt | alles in Ordnung |
| war bei WaveShield schon frei | jemand hat den Bann dort schon direkt aufgehoben – in Ordnung |
| nur im Panel | der Bann hatte keine Anticheat-ID, es zählt nur das Panel |
| rot: bei WaveShield NICHT entbannt | der Spieler kommt weiter nicht auf den Server, meist weil der Anticheat gerade neu startete |

Im letzten Fall klicke auf **Bei WaveShield erneut senden**.

Auch ein importierter Zeitbann kann eine Anti-Cheat-ID tragen (Datei-Import, Feld *Anti-Cheat-Bann-ID*). Beim
Aufheben geht die Entbannung ebenfalls an den Anti-Cheat, die Akte zeigt dieselbe Zeile „WaveShield: …“. Ein
**Erneut senden** gibt es bei Zeitbanns nicht: Steht sie rot da, hebe den Bann direkt im Anti-Cheat auf.

## Massen-Entbannung { #mass-unban data-rights="canMassRevokeBan&canRevokeBan" }

Bannt der Anticheat in kurzer Zeit viele Spieler zu Unrecht, hebst du die Banns gesammelt auf statt einzeln:
Seitenleiste → **Massen-Entbannung**.

1. **Erkennung zuerst abschalten.** Deaktiviere die fehlerhafte Erkennung im Anticheat selbst, sonst bannt er die
   Spieler beim nächsten Verbinden erneut. Die Seite warnt, solange die letzte passende Bann-Meldung keine
   15 Minuten alt ist.
2. **Banns sammeln:** Wähle **Von** und **Bis** (höchstens 7 Tage), die Quelle (Anti-Cheat, Sicherheitsbann,
   txAdmin) und die Erkennung, dann **Vorschau aktualisieren**. Banns von Teammitgliedern sind nie dabei; sie
   stehen nur als „geschützt“ darunter.
3. **Vorschau prüfen:** Lies die Hinweise an den Zeilen, etwa „früher schon N Anti-Cheat-Banns“ oder „hat
   zusätzlich einen aktiven Staff-Ban“, und nimm einzelne Spieler über das Häkchen heraus. Abgewählte bleiben
   gebannt.
4. **Aufheben:** Schreib eine Begründung (mindestens 10 Zeichen; jeder Bann bekommt „Massen-Entbannung #…:
   Begründung“, in der Systemsprache des Panels). Lass **Spieler über Discord benachrichtigen** an oder nimm es heraus. Klicke auf
   **… Banns aufheben** und tippe zur Bestätigung die Anzahl ein. Die Entbannung läuft im Hintergrund weiter,
   auch wenn du die Seite schließt.
5. **Ergebnis:** Die Seite der Aktion zeigt je Bann das Ergebnis. War der Anticheat nicht erreichbar, versucht
   es das Panel von selbst erneut, danach per **Fehlgeschlagene erneut an WaveShield senden**.
6. **Nachzügler:** Kamen nach dem Ausführen weitere passende Banns herein, stehen sie unter **Nachzügler** und
   lassen sich mit derselben Begründung aufheben.

!!! note
    Ins Team geht **eine** Sammelmeldung statt einer je Bann. Die Spieler bekommen ihre Nachricht erst, wenn sie
    auch beim Anticheat frei sind.

!!! warning "Rückgängig nur im Panel"
    **Rückgängig machen** geht 7 Tage lang (Anzahl eintippen). Die Banns sind dann im Panel wieder aktiv, wer
    online ist, wird gekickt. Beim Anticheat bleiben die Spieler frei – die Panel-Sperre hält sie trotzdem vom
    Server fern.

Unter **Bisherige Massen-Entbannungen** findest du alle früheren Aktionen.

## Discord-Timeout und Discord-Bann { #discord data-rights="canDiscordTimeout canRevokeDiscordTimeout canDiscordBan canRevokeDiscordBan" }

Diese Sanktionen gelten nur auf dem **Discord-Server**, nicht auf dem Spielserver. Sie stehen in der Akte im
Reiter **Discord**, unter **Aktivitäten → Benutzer** (Filter **Discord**) und als Meldung im Discord-Kanal für
Timeouts und Banns.

1. Öffne die Akte. Im Kopf steht der aktuelle Discord-Status, live aus Discord.
2. Klicke auf **Discord Timeout** oder **Discord Bann**.
3. Gib einen **Grund** an. Beim Timeout wählst du die **Dauer** (bis 28 Tage), beim Bann unter **Nachrichten
   löschen**, wie weit zurück die Nachrichten des Nutzers gelöscht werden (bis 7 Tage).
4. Klicke auf **Timeout vergeben** bzw. **Discord-Bann vergeben**.

Zum Aufheben nutzt du die Karte im Verlauf (Reiter **Alle** oder **Discord**): **Timeout aufheben** bzw.
**Bann aufheben**, jeweils mit Grund.

**Auch in Discord:** Dieselben Aktionen gibt es als `/mod timeout`, `/mod timeout-aufheben`, `/mod bann` und
`/mod entbannen`, mit denselben Rechten. Über Rechtsklick → Apps gibt es außerdem **Discord-Sanktion** und
**Notiz anlegen** an einem Nutzer sowie **Sanktionieren** an einer Nachricht; die Nachricht wird dabei als Beweis
gesichert. Details: [Discord-Sanktionen](discord.md#discord-sanctions).

**Beweise:** Wurden in Discord Beweise angehängt, steht auf der Karte im Verlauf **Beweise: #1 · #2 …**. Jeder
Link öffnet die gesicherte Nachricht.

**Nichts geht verloren:** Timeouts und Banns, die jemand direkt in Discord vergibt, und solche aus der Zeit, als
das Panel nicht lief, erscheinen automatisch in der Akte. Aufheben lassen sie sich ganz normal.

!!! warning "Grenzen"
    Wer eine Rolle gleich oder über der Rolle des Bots hat, lässt sich nicht sanktionieren. Ein Timeout geht nur
    bei Nutzern, die auf dem Server sind; bannen geht auch nachträglich. Sendet diese Panel-Instanz nicht an
    Discord, sind die Knöpfe ausgegraut.
