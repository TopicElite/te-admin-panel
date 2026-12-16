# Discord

Das Panel spricht mit einem Discord-Server (Guild) über einen Bot deiner eigenen Discord-Anwendung.
Der Bot ist optional: Das Panel startet auch ohne ihn, und alle Discord-Funktionen bleiben aus, bis er
verbunden ist. Seiten, die den Bot brauchen, zeigen „Discord-Bot nicht eingerichtet" mit einem Link auf „Einstellungen → Discord", statt
mit einem Fehler abzubrechen.

## Bot verbinden

Richtest du Discord zum ersten Mal ein? [Discord Schritt für Schritt einrichten](discord-setup.de.md)
geht den ganzen Weg von der Anwendung bis zu Rollen und Kanälen. Die Kurzfassung:

Der Schritt **Discord-Bot** der [Einrichtungs-Führung](setup-guide.de.md) zeigt diese Anleitung neben
den Feldern und baut aus der Client-ID des Logins den Einladungslink mit den nötigen Berechtigungen.

1. Öffne das [Discord Developer Portal](https://discord.com/developers/applications) und nimm dieselbe
   Anwendung wie für den Login (oder eine neue).
2. **Bot → Reset Token** und kopiere den Token.
3. **Bot → Privileged Gateway Intents:** Schalte **Server Members Intent** und **Message Content
   Intent** ein. Ohne sie lehnt Discord die Verbindung ab, und der Status zeigt „fehlgeschlagen".
4. **OAuth2 → URL Generator:** Scopes `bot` und `applications.commands`, dann lädst du den Bot auf
   deinen Server ein.
5. Im Panel: **Einstellungen → Discord**, trag den Token und die Server-ID ein (Rechtsklick auf den
   Server in Discord → *Server-ID kopieren*; dafür muss der Entwicklermodus an sein).

Das Panel verbindet sich, sobald beide Werte gesetzt sind, und baut die Verbindung neu auf, wenn sich
einer davon ändert. Ein Neustart ist nicht nötig.

Vorbelegen für automatisierte Installationen (nur beim ersten Start, danach gilt die Einstellungsseite):

```bash
PANEL_SETTING_DISCORD_BOT_TOKEN=your-bot-token
PANEL_SETTING_DISCORD_GUILD_ID=123456789012345678
```

## Status

| Status | Bedeutung |
|---|---|
| nicht eingerichtet | Token oder Server-ID fehlt |
| verbindet | Verbindung wird aufgebaut |
| verbunden | verbunden, der Bot ist Mitglied des Servers |
| fehlgeschlagen | Token ungültig, ein Intent ist im Portal nicht eingeschaltet oder der Bot ist nicht auf dem Server — die Einstellungsseite zeigt den Grund |

## Rollen und Kanäle

Sobald der Bot verbunden ist, listet **Einstellungen → Discord** auf, wofür das Panel Rollen und
Kanäle nutzt. Jeder Eintrag ist eine Auswahlliste mit den Rollen oder Kanälen deines Servers; IDs
tippst du nirgends ein. Was zu einem abgeschalteten Modul gehört, ist ausgeblendet und behält seinen
Wert. Rollen-Auswahlen bieten nur Rollen an, die eine Person haben kann: `@everyone` und Rollen, die
Discord verwaltet (die eigene Rolle des Bots, Integrationen, die Booster-Rolle), fehlen. Kanäle heißen `#name · Kategorie`,
Kategorien `📁 Name`, damit eine Kategorie nie wie ein Kanal aussieht.

**Nichts ist Pflicht.** Ein Eintrag ohne Auswahl schaltet die Funktion ab; das Panel protokolliert
das einmal. Dasselbe passiert, wenn eine gewählte Rolle oder ein gewählter Kanal in Discord gelöscht
wird. Die einzige Ausnahme ist eine verpflichtende [Whitelist](#whitelist).

Wichtige Rollen:

| Eintrag | Wirkung |
|---|---|
| Team | Mitglieder mit einer dieser Rollen dürfen sich anmelden und zählen als Teammitglieder. Ohne Auswahl können sich nur Owner und Admins anmelden. Namen, Farben und Reihenfolge kommen aus Discord (höchste Position zuerst). |
| Whitelist-Nachweis | Die Rolle, die Spieler brauchen, um dem FiveM-Server beizutreten. Wird nur geprüft, solange **Whitelist erforderlich** an ist, siehe [Whitelist](#whitelist). |
| Whitelist vergeben | Wird zusammen mit der Whitelist im Panel vergeben und entzogen. |
| Streamer, Donator | Werden in der Nutzerakte des Spielers angezeigt. |
| …-Ping | Wird in der passenden Nachricht erwähnt. |

Wer in Discord die letzte Team-Rolle verliert, wird im Panel gesperrt; seine Sitzungen und
API-Tokens enden. Eine geänderte Auswahl auf der Einstellungsseite sperrt dagegen nie jemanden: Das
Panel liest nur neu ein, wer zum Team gehört. So lässt sich eine falsche Auswahl korrigieren.

Jede Änderung landet im Protokoll.

Die Spam-Falle ist ein Kanal, auf den Bots hereinfallen: Wer dort schreibt, bekommt sieben Tage
Timeout und verliert seine Nachrichten der letzten 24 Stunden. Wähl dafür nie einen normalen Kanal.

## Whitelist

Der Schalter **„Whitelist erforderlich"** (Einstellungen → Discord, standardmäßig aus) entscheidet,
ob Spieler die Rolle „Whitelist-Nachweis" brauchen, um dem FiveM-Server beizutreten. Er wirkt ab dem
nächsten Beitritt.

| Schalter | Lage | Beitritt |
|---|---|---|
| aus | beliebig, auch mit gewählter Rolle | keine Whitelist-Prüfung |
| an | Rolle gewählt | nur Spieler mit der Rolle |
| an | keine Rolle gewählt, Rolle in Discord gelöscht oder Bot nicht verbunden | **niemand** |

Eine verpflichtende Whitelist, die sich nicht prüfen lässt, weist alle ab, statt alle hereinzulassen.
Der Spieler erfährt, dass die Whitelist gerade nicht geprüft werden kann, das Panel protokolliert den
Grund einmal, und der Discord-Reiter zeigt eine Warnung, bis das Problem behoben oder der Schalter aus
ist. Du darfst den Schalter einschalten, bevor du die Rolle wählst.

## Discord-Mitgliedschaft { #discord-membership }

Der Schalter **„Discord-Mitgliedschaft erforderlich"** (Einstellungen → Discord, standardmäßig an)
entscheidet, ob Spieler Mitglied des Discord-Servers sein müssen, um dem FiveM-Server beizutreten. Er
wirkt ab dem nächsten Beitritt.

| Schalter | Beitritt |
|---|---|
| an | nur Mitglieder des Discord-Servers; ohne verbundenen Bot lässt sich das nicht bestätigen, dann kommt **niemand** hinein |
| aus | keine Prüfung der Mitgliedschaft, auch ohne verbundenen Bot |

So oder so braucht ein Spieler ein verknüpftes Discord-Konto: Das Panel kennt Spieler über ihre
Discord-ID, und der Spielserver weist jeden ab, dessen FiveM-Verbindung keine Discord-Kennung trägt.
Eine verpflichtende Whitelist gilt auch bei ausgeschaltetem Schalter (und braucht weiter den Bot),
ebenso Banns und die Sicherheitsprüfungen.

## Nachrichtenvorlagen

**Einstellungen → Discord → Vorlagen** legt fest, wie die Nachrichten des Panels in Discord aussehen:
Team-Benachrichtigungen (Banns, Verwarnungen, Discord-Sanktionen, Sicherheit, Beobachtung,
Voice-Support, Deploy-Anfragen, Wartung), die privaten Hinweise an Spieler, der Changelog-Post, jede
Ticket-Nachricht (geöffnet, übernommen, übertragen, automatisch geschlossen, Schließ-Anfrage,
geschlossen, gelöscht …), der Bewertungs-Thread, `/help`, Übergaben an Plane, Reports aus dem Spiel, der
Twitch-Live-Post und die Entwürfe der Fraktions-Bekanntmachungen (Warn, Auflösung, Testphase, Bündnis: Titel
und Text füllen den Bekanntmachungs-Dialog vor, das Team kann sie vor dem Speichern noch ändern). Jede Art hat
je Sprache eine Vorlage:

| Feld | Wo es erscheint |
|---|---|
| Kopfzeile | kleine Zeile über dem Titel, z. B. `{ping}` oder `{panel.name}` |
| Titel, Text | Überschrift und Text; Discord-Markdown |
| Farbe | Farbbalken der Nachricht |
| Vorschaubild, Bild | Vorschaubild neben dem Titel, Bild unter dem Text: eine `https`-Adresse oder ein Platzhalter wie `{panel.logo}` |
| Fußzeile, Zeitstempel | Fußzeilen und, falls an, die Uhrzeit der Nachricht |

Listen, Codeblöcke und Knöpfe fügt das Panel zwischen Bild und Fußzeile ein; sie gehören nicht zur
Vorlage. Das neuere Nachrichten-Layout von Discord kennt keine Symbole in Kopf- oder Fußzeile, nimm
dafür das Vorschaubild.

**Platzhalter** schreibst du als `{name}`. Jede Vorlage bietet die globalen — `{panel.name}`,
`{panel.url}`, `{panel.logo}` (dein hochgeladenes Logo, nur wenn das Panel unter `https` läuft),
`{server.name}` (Community-Name aus Einstellungen → Erscheinungsbild, sonst der Name des
Discord-Servers), `{date}`, `{time}` — plus die ihrer Art, aufgelistet auf ihrer Seite (zum Beispiel
`{player.mention}`, `{reason}`, `{until}`). Beim Speichern werden unbekannte Platzhalter, ungültige
Farben und Adressen sowie Texte über den Grenzen von Discord abgelehnt.

Tippen musst du sie nicht: Gib in einem Feld `{` ein, dann öffnet sich an der Schreibmarke die Liste
der Platzhalter, die diese Vorlage erlaubt, mit kurzer Beschreibung und Beispielwert. Weitertippen
filtert, Pfeiltasten wählen, Enter oder Tab (oder ein Klick) fügt ein, Esc schließt. Der Knopf
„Platzhalter einfügen“ unter jedem Feld (oder Strg+Leertaste) öffnet dieselbe Liste. Einen
unbekannten Platzhalter markiert das Feld schon beim Tippen.

**Optionale Werte:** Eine Zeile, in der ein Platzhalter leer bleibt, fällt weg. `**Until:** {until}`
verschwindet bei einem dauerhaften Bann, `{ping}` bei einer nicht zugeordneten Rolle. Stell optionale
Werte deshalb in eine eigene Zeile.

Der Twitch-Live-Post bleibt ein klassisches Embed: Die Kopfzeile wird zu seiner Autorzeile, das
Vorschaubild zu seinem Symbol. Den Text über dem Embed legst du in der Twitch-Integration fest.

**Texte im Spiel** stehen auf derselben Seite: die Karten des FiveM-Verbindungsfensters (nicht auf
Discord, nicht auf der Whitelist, gebannt, vorübergehend gebannt, Security-Prüfung, …) mit
Oberzeile, Titel, Text und Fußzeile, und die Kick-Gründe (Bann, vorübergehender Bann, Wartung, …) als
ein Text, dazu die Meldungen im Spiel (Titel der Meldung nach einem Warn oder Bann aus dem Staff-Menü, der
Hinweis an Spieler, die ein `/report` erfasst hat, wenn „Erfasste Spieler benachrichtigen“ an ist). Sie haben keine Farbe, keine Bilder und keine Vorschau; `{date}` und `{time}` sind dort
reiner Text. Kick-Gründe und Verbindungskarten, die das Panel schickt, wirken sofort. Die Texte, die das
Staff-Menü `te_staff` zeigt, ohne das Panel zu fragen (fehlende Discord-ID, Warteschlange,
Wartungskarte, Knopf-Beschriftungen, Kicks aus dem Staff-Menü), holt sich der Spielserver alle fünf
Minuten. Die Adressen hinter den Knöpfen und das Logo der Karten stellst du auf dem Spielserver ein:
in `te_staff/config/config.lua`: `discordInvite`, `unbanUrl`, `cardLogo` (leer = kein Knopf, kein Logo).

**Sprachen:** Jede Vorlage gibt es auf Englisch und Deutsch, jede mit eigenem neutralem Standard.
Discord und das Spiel bekommen immer die Fassung der **Systemsprache** des Panels (Einstellungen →
Erscheinungsbild), nicht die Sprache dessen, der sie liest. Der Editor hat je Sprache einen Reiter (die
Systemsprache ist als „gesendet“ markiert); jeder Reiter hat seinen eigenen Text, wird einzeln
gespeichert und zurückgesetzt, und die Liste zeigt, welche Sprache du angepasst hast. Wechselst du die
Systemsprache, schickt das Panel ab dann die andere Fassung, prüfe also vorher ihren Reiter. Daten und
Zahlen, die das Panel als reinen Text schreibt (`{date}`/`{time}` im Spiel, Dauern, das
CheaterStats-Kontingent), richten sich ebenfalls nach der Systemsprache; Discord-Zeitstempel zeigt
Discord jedem Leser in seiner eigenen Sprache und Zeitzone.

Die Seite zeigt eine Live-Vorschau mit Beispielwerten. Ohne Änderungen gilt der neutrale Standard;
**Auf Standard zurücksetzen** holt ihn für die Sprache des Reiters zurück. Jede Änderung landet mit
ihrer Sprache im Protokoll. Vorlagen ändern nur Administratoren.

## Ticket-Nachricht

Die Ticket-Nachricht mit den Kategorie-Knöpfen richtest du unter **Administration → Ticket-Konfiguration** ein.
Speichern postet dort nie etwas: Eine vorhandene Ticket-Nachricht wird aktualisiert, eine neue postet erst
**Nachricht senden** nach einer Rückfrage, die den Kanal nennt. Kanal, Titel und Text dürfen leer bleiben. Jede
Änderung der Ticket-Konfiguration steht im Protokoll (Art *Ticket-Konfiguration*). Einzelheiten fürs Team: Seite
Discord im Handbuch, Abschnitt *Ticket-Konfiguration*.

## Zwei Instanzen, ein Bot

Ein Testsystem darf denselben Bot nutzen wie das Live-Panel. Discord liefert dann jedes Ereignis an
beide. Schalte bei einer von beiden **„Diese Instanz sendet an Discord"** aus: Diese Instanz liest
weiter Mitglieder und Rollen, postet aber nichts, vergibt keine Rollen, beantwortet keine Knöpfe oder
Befehle und registriert keine Slash-Befehle. Standardmäßig ist der Schalter an.

## Ohne Bot

- Owner und Admins können sich anmelden; andere Teammitglieder erst, wenn der Bot läuft, weil sich
  ihre Team-Rolle vorher nicht prüfen lässt.
- Hintergrundaufgaben, die Discord brauchen, werden übersprungen und einmal protokolliert.
- Benachrichtigungen werden nicht verschickt.
- Rollen und Kanäle lassen sich nicht auswählen; gespeicherte Auswahlen bleiben erhalten.
