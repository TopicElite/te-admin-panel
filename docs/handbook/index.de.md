# Handbuch

Das Handbuch erklärt die Arbeit mit dem Panel für das Team: Spieler und Sanktionen, Daten aus dem Spiel,
das Menü im Spiel, Tickets und die Werkzeuge. Es steht im Panel unter **Handbuch** und passt dort zur
installierten Version. Wie man das Panel installiert und einrichtet, steht im Teil
[Administration](../index.md), wie man daran mitarbeitet, im Teil [Entwicklung](../contributing.md).

Du siehst im Panel nur die Bereiche und Abschnitte, für die du Rechte hast. Fehlt dir etwas, das du für
deine Arbeit brauchst, frag die Teamleitung. Öffnest du eine Seite ohne das nötige Recht (etwa über einen
Link), landest du auf dem Dashboard mit der Meldung, dass dir dafür das Recht fehlt.

## Bereiche { #areas }

| Bereich | Worum es geht |
|---|---|
| [Spieler](players.md) | Spielerliste, Akte, Notizen, Beobachtung, Analyse, Sanktionshistorie |
| [Sanktionen](sanctions.md) | Verwarnungen und Banns vergeben und aufheben, Vorlagen, Massen-Entbannung, Discord-Timeout und -Bann |
| [Charaktere und Fahrzeuge](characters.md) | Charaktere, Fahrzeuge, Lager und Handy-Apps aus der Spiel-Datenbank |
| [Fraktionen](factions.md) | Fraktionen, ihre Mitglieder und Verwarnungen |
| [Spielinhalte](game-content.md) | Items, Shops, Ankauf, Crafting |
| [Jobs und Welt](jobs-world.md) | Jobs mit Rängen, Karten-Blips, NPCs, Fahrstühle, Bevölkerung |
| [IC-Menü](ic-menu.md) | das Admin-Menü im Spiel (`te_staff`) |
| [Team](team.md) | Teammitglieder, Rechte, Abwesenheit, Support-Aktivität, Bewertungen |
| [Discord](discord.md) | Tickets, Voice-Support, Reports aus dem Spiel, Discord-Sanktionen, Begrüßung, Logs |
| [Deploy](deploy.md) | Deploy-Anfragen, Roadmap und Changelog |
| [txAdmin](txadmin.md) | Server starten und stoppen, Restart-Plan, Konsole, Resources, Configs |
| [Live-Map](livemap.md) | Spieler live auf der Karte |
| [Embed-Builder](embed-builder.md) | Discord-Nachrichten bauen, senden und nachträglich ändern |
| [Twitch](twitch.md) | Streamer und Live-Meldungen |
| [API-Tokens](api-tokens.md) | das Panel aus Skripten und KI-Werkzeugen nutzen |
| [Administration im Panel](administration.md) | Einstellungen, Einrichtungs-Führung, Module, Import, Sicherheit |
| [Gruppen und Vorlagen](groups.md) | Tool-, IC- und ACE-Gruppen, Sanktionsvorlagen |
| [Rechte-Referenz](permissions.md) | alle Panel- und IC-Rechte mit Erklärung |

## Überall im Panel { #everywhere }

Ein paar Dinge funktionieren auf jeder Seite gleich.

### Suche mit Strg + K { #search }

`Strg` + `K` (am Mac `⌘` + `K`) öffnet von jeder Seite aus ein Suchfeld. Es findet Benutzer, Charaktere,
Kennzeichen und Telefonnummern in einem Rutsch: zwei Zeichen tippen, mit den Pfeiltasten wählen, mit
`Enter` öffnen. Angezeigt wird nur, was du ohnehin sehen darfst.

### Rückfragen beim Löschen { #confirmations }

Wie streng das Panel nachfragt, hängt davon ab, was verloren geht:

- **Umkehrbar** — wird sofort ausgeführt; unten erscheint eine Meldung mit **Rückgängig**, zum Beispiel bei
  Notizen und Abwesenheiten.
- **Endgültig** — ein Dialog nennt die Folge und will eine Bestätigung.
- **Schwerwiegend** — zusätzlich tippst du den Namen ein, zum Beispiel bei Charakteren, Garagen, Gruppen,
  Sanktionsvorlagen oder Servern. Der Name wird auf dem Server geprüft, nicht nur im Browser.

Alle Rückfragen sind Dialoge im Panel: `Esc` bricht ab, der Fokus liegt am Anfang auf **Abbrechen**.

### Dateien hochladen { #file-upload }

Jedes Feld für eine Datei sieht gleich aus: ein Feld mit dem Dateinamen und dem Knopf **Datei wählen**. Du
kannst die Datei auch einfach auf das Feld ziehen. Was das Panel annimmt (Bild, CSV, JSON …), steht am Feld;
der Inhalt wird beim Hochladen geprüft, nicht nur die Endung.

### Design und Sprache { #design }

Unter **Profil → Design und Sprache** stellst du ein, was nur für dich gilt:

- **Theme** — Pure Black, Dunkel oder Hell.
- **Ecken** — kantig oder abgerundet.
- **Dichte** — *Komfortabel* oder *Kompakt*; Kompakt bringt mehr Zeilen auf den Bildschirm.
- **Akzentfarbe** — eine der angebotenen Paletten.
- **Sprache** — Deutsch, Englisch oder die Systemsprache des Panels, die die Admins eingestellt haben.

Akzentfarbe und Ecken gelten auch für dein IC-Menü im Spiel, die Dichte nicht.

### Neuerungen (Changelog) { #changelog }

Nach einem Update des Panels erscheint einmal ein Fenster **Neue Änderungen** mit den Release-Notes der neuen
Version. **Verstanden** schließt es für dich. Alle Einträge stehen unter **Changelog**; ist die Liste leer,
führt ein Link zu den Release-Notes auf GitHub.

Die Einträge legt das Panel beim Start selbst an, in jeder Sprache, für die es Notes gibt; du liest sie in
deiner Sprache (sonst Englisch). Admins können sie wie eigene Einträge bearbeiten oder löschen; Bearbeiten
ändert nur die Fassung in deiner Sprache. Ein gelöschter Release-Eintrag kommt nicht wieder. Eigene Einträge
(**+ Neuer Changelog**) bleiben daneben möglich.

## Hinweise { #notes }

!!! tip "Fragen sind immer richtig"
    Niemand erwartet, dass du alles sofort weißt. Wende dich an einen Admin, wenn etwas unklar ist.

!!! warning "Sanktionen wirken"
    Verwarnungen, Banns und andere Sanktionen haben echte Folgen für Spieler. Lies die Anleitung zu
    [Sanktionen](sanctions.md), bevor du handelst, und halte dich an die Regeln eures Servers.
