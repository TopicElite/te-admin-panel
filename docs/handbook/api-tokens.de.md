# Persönliche API-Tokens

Für Teammitglieder, die mit Skripten oder KI-Werkzeugen arbeiten: Ein persönlicher Token erledigt in deinem
Namen, was du beim Erstellen anhakst, etwa Deploy-Anfragen anlegen und pflegen, Changelog-Zeilen schreiben,
Items, Shops und Crafting pflegen oder txAdmin auf einem Testserver bedienen.

Ein Token kann nie mehr als du: Anhaken kannst du nur, wofür du selbst das Recht hast, und verlierst du ein
Recht, wirkt der Token sofort auch nicht mehr dafür. **Freigeben, übertragen, zurückrollen, den Changelog
senden und alles auf einem Live-Server kann ein Token nie**; das bleibt beim Team im Panel.

Welche Aufrufe es gibt und wie sie antworten, steht in der [API-Beschreibung](../api.md).

## Voraussetzung { #requirements }

Du brauchst das Recht **Persönliche API-Tokens erstellen**; das vergibt nur ein Admin. Dann steht im
Profil-Menü (unten links auf deinen Namen) der Punkt **API-Tokens**. Wer schon Tokens hat, sieht die Seite
auch ohne das Recht noch, um sie zu widerrufen.

## Token erstellen { #create data-rights="canUseApiTokens" }

1. **+ Neuer Token** klicken.
2. **Name** vergeben, etwa nach Gerät oder Werkzeug, damit du ihn später wiedererkennst.
3. **Berechtigungen** anhaken. Sie sind nach Bereich gruppiert (Deploy-Anfragen, Changelog, Inventar,
   txAdmin Testserver), unter jeder steht das Panel-Recht, das sie voraussetzt. Angeboten wird nur, wofür du
   das Recht hast. Das Schild **führt Befehle aus** markiert Berechtigungen, die auf dem Testserver etwas
   auslösen (Konsole, Resources, Neustart, Generieren).
4. **Nur von diesen IP-Adressen (Pflicht)**: Der Token funktioniert nur von den eingetragenen Adressen, bis
   zu 5 Adressen oder Netze (z. B. `2a02:810::/48`), durch Komma getrennt. Deine aktuelle IP steht schon
   drin, **Meine IP eintragen** fügt sie wieder hinzu. Ohne IP-Adresse lässt sich kein Token erstellen.
5. **Gültig für** 7, 30 oder 90 Tage wählen. Höchstens 5 aktive Tokens gleichzeitig.
6. **Erstellen**, dann den angezeigten Token (`tep_…`) sofort mit **In die Zwischenablage** kopieren.

!!! warning "Der Token erscheint nur dieses eine Mal"
    Das Panel speichert nur einen Fingerabdruck und kann ihn dir nicht noch einmal zeigen. Verloren heißt:
    widerrufen und einen neuen erstellen.

## Token nutzen { #use }

Unter **So nutzt du den Token** auf der Seite:

- **Anleitung für KI herunterladen (.md)** lädt eine Markdown-Datei für dein KI-Werkzeug. Sie erklärt alle
  Aufrufe, die Regeln (Token nie ausgeben, nichts auf dem Live-Server) und welche Berechtigungen du wählen
  darfst. Leg sie ins Projekt, etwa neben die Anweisungsdatei deines Werkzeugs. Den Token enthält sie nicht.
- Den Token setzt du als Umgebungsvariable; die Anleitung nennt den Namen, den sie erwartet.
- Ein erster Aufruf von `/api/v1/me` zeigt, welche Berechtigungen gerade wirken.

!!! danger "Den Token wie ein Passwort behandeln"
    Nur als Umgebungsvariable hinterlegen, nie in ein Repository, eine Projektdatei, einen Chat oder ein
    Ticket kopieren. Ist er doch irgendwo gelandet: in der Liste sofort **Widerrufen** und einen neuen
    erstellen.

## Status { #states }

| Status | Bedeutung |
|---|---|
| aktiv | Der Token funktioniert |
| ruhend | Der Token besteht, wirkt aber gerade nicht: dir fehlt das Recht für API-Tokens oder für alle seine Berechtigungen, er hat keine IP-Bindung, oder dein Panel-Zugang ist gerade nicht aktiv. Kommt das Fehlende zurück, gilt er wieder |
| abgelaufen | Die Gültigkeit ist vorbei |
| widerrufen | Endgültig abgeschaltet |

Ändert sich deine IP, antwortet der Token mit `403 IP_NOT_ALLOWED` und nennt die neue Adresse. Trag sie über
**Bearbeiten** ein.

## Token bearbeiten { #edit data-rights="canUseApiTokens" }

An jedem aktiven oder ruhenden Token steht **Bearbeiten**. Dort änderst du jederzeit die **Berechtigungen**
und die **IP-Adressen**. Der Token selbst bleibt derselbe: Dein Werkzeug arbeitet ohne Änderung weiter, ab
der nächsten Anfrage mit den neuen Einstellungen. Name und Ablaufdatum bleiben, wie sie sind; eine längere
Gültigkeit gibt es nur mit einem neuen Token.

- Es gelten dieselben Regeln wie beim Erstellen: mindestens eine Berechtigung, nur solche, für die du das
  Recht hast, und mindestens eine gültige IP-Adresse.
- Hast du für eine Berechtigung des Tokens inzwischen kein Recht mehr, sagt der Dialog das; beim Speichern
  fällt sie heraus.
- Neue Berechtigungen, die das Panel später bekommt, kommen nicht von selbst an bestehende Tokens. Du hakst
  sie hier nach.
- Widerrufene und abgelaufene Tokens lassen sich nicht bearbeiten.
- Bearbeiten kann nur der Besitzer, auch Admins können fremde Tokens nur widerrufen.

## Widerrufen und Protokoll { #revoke-log }

- **Widerrufen** schaltet einen Token sofort und endgültig ab. Das lässt sich nicht rückgängig machen.
- **Protokoll** zeigt die letzten Nutzungen des Tokens mit Zeit, Anfrage, Ergebnis und IP, auch abgewiesene
  Versuche, und darunter die **Änderungen**: wann, von wem, Berechtigungen und IP-Bindung vorher und nachher.
  Nutzungen werden 90 Tage aufbewahrt.

Wirst du im Panel gesperrt oder verlierst du die Team-Rolle, werden alle deine Tokens **endgültig
widerrufen**. Ein Entsperren holt sie nicht zurück.

## Grenzen { #limits }

Jeder Token hat Obergrenzen, etwa 60 Aufrufe je Minute; darüber antwortet die API mit `429` und sagt, wann es
weitergeht. Für Deploy-Anfragen und txAdmin-Befehle gelten eigene, engere Grenzen. Die genauen Werte stehen in
der [API-Beschreibung](../api.md).

## Alle Tokens im Blick (Admins) { #admin-overview data-rights="admin" }

Unter **Administration → API-Tokens** sehen Admins alle Tokens mit Besitzer, Berechtigungen, Status,
IP-Bindung und letzter Nutzung. **Auch abgelaufene und widerrufene** blendet tote Tokens mit ein.
**Protokoll** zeigt die Nutzungen samt Programm (User-Agent) und die Änderungen, **Widerrufen** schaltet einen
Token ab. Ändern können Admins fremde Tokens nicht, damit niemandem Berechtigungen oder Adressen untergeschoben
werden, die er nicht kennt.
