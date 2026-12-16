# Discord Schritt für Schritt einrichten

Diese Seite führt durch alles, was du in Discord für das Panel tust, von der ersten Anwendung bis zu
Rollen und Kanälen, und sagt zu jedem Wert, wo er im Panel hingehört. Die Nachschlage-Seiten dahinter
sind [Owner und der erste Start](owner-and-permissions.de.md) (Login) und [Discord](discord.de.md)
(Bot, Rollen, Kanäle, Vorlagen).

Du brauchst ein Discord-Konto, das deinen Community-Server besitzt oder verwaltet, und ein Panel, das
schon läuft ([Installation](installation.de.md)).

| Schritt | Wo | Ergebnis |
|---|---|---|
| 1. Entwicklermodus | Discord-App | Du kannst IDs kopieren |
| 2. Anwendung anlegen | Developer Portal | Eine Anwendung für Login und Bot |
| 3. Login (OAuth2) | Developer Portal → `/setup` | Client-ID, Client-Secret, Redirect |
| 4. Bot | Developer Portal | Bot-Token, Intents, privater Bot |
| 5. Bot einladen | Discord | Der Bot ist Mitglied deines Servers |
| 6. Rollen-Reihenfolge | Discord → Servereinstellungen → Rollen | Der Bot darf Rollen vergeben |
| 7. Verbinden | Panel → Einstellungen → Discord | Status „verbunden“ |
| 8. Rollen und Kanäle | Panel → Einstellungen → Discord | Team, Whitelist, Log-Kanäle … |

## 1. Entwicklermodus einschalten

In der Discord-App: **Benutzereinstellungen → Erweitert → Entwicklermodus**. Danach bietet ein
Rechtsklick auf einen Server, einen Kanal, eine Rolle oder eine Person *ID kopieren* an. Das brauchst
du für deine eigene Discord-ID (`PANEL_OWNERS`) und für die Server-ID.

## 2. Anwendung anlegen

1. Öffne das [Discord Developer Portal](https://discord.com/developers/applications) und melde dich
   mit deinem Discord-Konto an.
2. **New Application**, gib ihr einen Namen (zum Beispiel den Namen deines Panels), stimm den
   Bedingungen zu und leg sie an.
3. Optional: Unter **General Information** ein Icon hochladen. Spieler sehen Name und Icon auf der
   Login-Seite von Discord und am Bot.

Nimm **eine** Anwendung für Login und Bot. Die Einrichtungs-Führung baut den Einladungslink des Bots
aus der Client-ID des Logins; mit zwei Anwendungen musst du diesen Link selbst bauen (Schritt 5).

## 3. Login (OAuth2)

Das Panel meldet alle über Discord an. Beim ersten Start ist es im Einrichtungsmodus und fragt diese
Werte auf `/setup` ab ([erster Start](owner-and-permissions.de.md)).

1. In der Anwendung: **OAuth2**.
2. **Client ID:** kopieren.
3. **Client Secret → Reset Secret**, bestätigen und kopieren. Discord zeigt es nur einmal; ist es
   weg, setz es neu und trag das neue im Panel ein.
4. **Redirects → Add Redirect:** die Adresse, die `/setup` anzeigt, zum Beispiel
   `https://panel.example.com/login/oauth2/code/discord`. Sie muss genau passen (Schema, Host, Port,
   Pfad). Speichere die Änderung unten auf der Seite.
5. Im Panel auf `/setup`: Client-ID und Client-Secret eintragen, dann mit *Mit Discord anmelden*
   testen.

Spätere Änderungen gehen über **Einstellungen → Anmeldung**. Öffnest du das Panel unter einer zweiten
Adresse (zum Beispiel einem Test-Port), trag auch diesen Redirect ein.

## 4. Bot

1. In der Anwendung: **Bot**.
2. **Reset Token**, bestätigen und den Token kopieren. Er wird nur einmal gezeigt. Wer ihn hat,
   steuert den Bot: nie in geteilte Dateien, Screenshots oder Chats.
3. **Privileged Gateway Intents:** **Server Members Intent** und **Message Content Intent**
   einschalten. Das Panel braucht die Mitglieder für Team-Rollen, Whitelist und Logs und den
   Nachrichteninhalt für Tickets, Spam-Falle und Nachrichten-Logs. *Presence Intent* ist nicht nötig.
4. **Bot privat machen** (empfohlen): zuerst **Installation → Install Link** auf *None* stellen, dann
   **Bot → Public Bot** ausschalten. Sonst könnte jeder mit der Client-ID deinen Bot auf seinen eigenen
   Server holen. Solange ein Install-Link gesetzt ist, lässt Discord *Public Bot* nicht ausschalten.
5. Änderungen speichern.

## 5. Bot einladen

Am einfachsten über den Einladungslink im Panel: **Einstellungen → Führung → Discord-Bot** zeigt ihn,
sobald die Client-ID des Logins gespeichert ist. Er fragt genau die Berechtigungen an, die das Panel
nutzt, nie *Administrator* (Liste in der [Einrichtungs-Führung](setup-guide.de.md)).

Ohne den Link des Panels: **OAuth2 → URL Generator**, Scopes `bot` und `applications.commands`,
unter *Bot Permissions* dieselben Berechtigungen anhaken, den erzeugten Link öffnen und deinen Server
wählen.

Nur wer auf diesem Server *Server verwalten* darf, kann den Bot hinzufügen.

## 6. Rollen-Reihenfolge auf deinem Server

Discord lässt einen Bot nur Rollen vergeben oder entziehen, die **unter seiner eigenen höchsten Rolle**
liegen, und er kann nur Mitglieder timeouten oder bannen, deren höchste Rolle ebenfalls darunter liegt.

1. **Servereinstellungen → Rollen.**
2. Zieh die Rolle des Bots (sie trägt den Namen der Anwendung) über jede Rolle, die das Panel vergeben
   soll: die Whitelist-Rolle, Auto-Rollen und die Rollen der Rollenvergabe-Panels.
3. Lass sie **unter** deinen Admin-Rollen, wenn das Panel Admins nicht sanktionieren können soll.

Kanal-Berechtigungen können den Bot trotzdem aussperren: Verbietet eine Kategorie allen *Kanal
ansehen*, gib dort der Rolle des Bots Zugriff (Tickets, Voice-Support, Log-Kanäle).

## 7. Bot im Panel verbinden

1. Rechtsklick auf deinen Server in Discord → **Server-ID kopieren**.
2. Im Panel: **Einstellungen → Discord** (oder der Schritt **Discord-Bot** der Führung), Bot-Token und
   Server-ID eintragen, speichern.
3. Der Status wechselt nach wenigen Sekunden auf *verbunden*, ohne Neustart. Steht dort
   *fehlgeschlagen*, steht der Grund daneben: meist ein falscher Token, ein fehlender Intent
   (Schritt 4) oder der Bot ist nicht auf dem Server (Schritt 5).

## 8. Rollen und Kanäle

Sobald der Bot verbunden ist, listet **Einstellungen → Discord** jede Rolle und jeden Kanal, die das
Panel nutzt, jeweils als Auswahl mit den Rollen und Kanälen deines Servers. Nichts ist Pflicht; ein
leerer Eintrag schaltet die Funktion ab. Die üblichen ersten Entscheidungen:

- **Team:** Wer sich im Panel anmelden darf und als Teammitglied zählt. Ohne Auswahl kommen nur
  Owner und Admins hinein.
- **Whitelist:** Die Rolle, die Spieler zum Betreten des Spielservers brauchen, und der Schalter
  *Whitelist erforderlich* ([Whitelist](discord.de.md#whitelist)). Der Schalter
  *Discord-Mitgliedschaft erforderlich* (standardmäßig an) entscheidet, ob Spieler überhaupt auf deinem
  Discord-Server sein müssen ([Discord-Mitgliedschaft](discord.de.md#discord-membership)).
- **Kanäle:** Wohin das Panel postet (Logs, Live-Benachrichtigungen, Tickets, Voice-Support). Die
  Schritte **Rollen** und **Kanäle** der Führung zeigen dieselben Einträge.

Was jeder Eintrag bewirkt: [Rollen und Kanäle](discord.de.md#rollen-und-kanale). Die Texte, die der
Bot postet, änderst du unter **Einstellungen → Discord → Vorlagen**
([Nachrichtenvorlagen](discord.de.md#nachrichtenvorlagen)).

## Wenn etwas nicht geht

| Anzeichen | Ursache |
|---|---|
| Login: „invalid redirect_uri“ auf der Discord-Seite | Der Redirect aus Schritt 3 weicht von der Adresse des Panels ab (http/https, Port, Schrägstrich am Ende) |
| Login scheitert, im Log steht `invalid_client` | Falsches Client-Secret, oder es wurde im Portal neu gesetzt |
| Die Login-Seite meldet, die Anmeldung sei *abgelaufen oder in einem anderen Fenster begonnen* (Log: `authorization_request_not_found`) | Das Panel kennt die Anmeldung nicht mehr, die Discord bestätigt hat: Das Panel wurde neu gestartet, die Session ist abgelaufen, oder die Bestätigung kam aus einem alten Tab. Kein Fehler in der Einrichtung; einfach noch einmal anmelden |
| Status *fehlgeschlagen*, Grund nennt Intents | Schritt 4.3 nicht gespeichert |
| Status *fehlgeschlagen*, Bot nicht auf dem Server | Schritt 5, oder die Server-ID gehört zu einem anderen Server |
| Rollen werden nicht vergeben oder entzogen | Die Rolle des Bots liegt unter der Rolle (Schritt 6) |
| In einem Kanal erscheint nichts | Eine Kanal-Berechtigung verbietet dem Bot *Kanal ansehen* oder *Nachrichten senden* |
| Zwei Panels posten alles doppelt | Beide nutzen denselben Bot; schalte bei einem *Diese Instanz sendet an Discord* aus ([zwei Instanzen](discord.de.md#zwei-instanzen-ein-bot)) |
