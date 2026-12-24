# Jobs und Welt

Zwei Bereiche unter **FiveM-Konfiguration**, die beide **sofort** im Spiel wirken: die Jobs des Servers
(Resource `te_jobs`) und die Welt mit Karten-Blips, NPCs, Fahrstühlen und Bevölkerung (Resource `te_world`). Es gibt
hier keinen Entwurf und keine Deploy-Anfrage. Einbau der beiden Resources: [Jobs und Welt](../jobs-world.md).

!!! warning "Wirkt sofort"
    Jede gespeicherte Änderung geht direkt an den FiveM-Server und ist bei allen Spielern sichtbar.
    Ist der Server nicht erreichbar, wird nichts geändert — das Panel schreibt nie an ihm vorbei in
    die Datenbank.

Läuft die Resource auf dem Hauptserver nicht, zeigt die Seite einen Hinweis statt der Daten, und nichts lässt sich
ändern. Resource starten (`ensure te_jobs` / `ensure te_world` nach `te_bridge`) und die Seite neu laden.

## Jobs { #jobs data-rights="canViewJobs" }

**FiveM-Konfiguration → Jobs** listet alle Jobs des Servers mit Typ, Rängen, Mitgliederzahl, Standorten und Quelle:
**te_jobs** für Jobs, die über das Panel oder das IC-Menü gespeichert wurden, **Framework** für Jobs, die bisher nur
das Framework kennt (beim ersten Speichern übernommen). Ein Klick auf einen Job öffnet seine Seite mit diesen Reitern:

| Reiter | Inhalt |
|---|---|
| **Ränge** | Überblick (Mitglieder, Boss-Ränge, Standorte, Fraktion, Quelle), Anzeigename, Whitelist und die Rangliste |
| **Einstellungen** | der Typ (Legal, Staatlich, Illegal) und die Karten anderer Module |
| **Standorte** | Lager und Umkleiden |

Andere Module können Reiter und Karten ergänzen. Ohne das Recht, Jobs zu verwalten, siehst du alles, die Formulare sind
aber gesperrt. Trägt eine Fraktion den Job, steht oben ein Link zu ihr.

### Spielregeln { #rules data-rights="canViewJobs" }

Die Karte **Spielregeln** unter der Liste hält die Regeln von `te_jobs` für den ganzen Server. Hier ändern sie nur
Owner und Admins, alle anderen sehen sie gesperrt. Im Spiel ändert der Job-Editor (`/jobadmin`) dieselben Werte.
„geändert“ markiert Werte, die von der `config.lua` von te_jobs abweichen. te_jobs übernimmt eine Änderung binnen weniger Sekunden.

- **Fraktionssperren** an oder aus. Aus: nichts wird durchgesetzt, der Block auf der Charakterseite und die Kachel im
  IC-Menü verschwinden, `/factionban` sagt nur, dass es keine gibt. Schon gesetzte Sperren bleiben gespeichert und
  gelten wieder, sobald du sie einschaltest.
- **Job-Typen mit Fraktionssperre**: Standard Staatlich und Illegal. Aus dem Framework übernommene Jobs beginnen als
  Legal (ESX kennt keine Typen): bis Polizei, Rettungsdienst und ähnliche auf ihrer Seite auf Staatlich stehen, hält eine
  Sperre niemanden fern. Die Karte zeigt dann eine Warnung, die Sperre in der Akte ebenso.
- **Höchstdauer** und **Vorschlag** in Tagen (Standard 365 und 5).
- **Standard-Job**: darauf fällt ein Charakter zurück. Er lässt sich nicht löschen.
- **Beim Setzen sofort entlassen**: auch ein Fraktionsjob, den der Charakter schon hat, fällt weg, online sofort,
  sonst beim nächsten Login. Standard aus: die Sperre verhindert dann nur neue Fraktionsjobs.
- **Neue Lager**: Plätze und Gewicht, mit denen ein neues Lager hier und im IC-Menü beginnt (Standard 50 und
  100 000 g). Bestehende Lager behalten ihre Größe.
- **Werte aus config.lua übernehmen** verwirft alle Änderungen von hier.

### Job anlegen { #create-job data-rights="canManageJobs" }

1. In der Liste **+ Job anlegen** klicken.
2. **Job-Name (technisch)** eingeben. Er wird beim Tippen klein geschrieben, erlaubt sind nur
   `a–z`, `0–9` und `_`. Darunter siehst du, wie seine Lager heißen werden.
3. **Anzeigename** eingeben, bei Bedarf **Whitelisted** setzen und **Anlegen (sofort live)** klicken.

Der Job startet mit einem Rang „Mitarbeiter“ (Gehalt 0) und entsteht sofort im Framework (ESX, QBCore oder Qbox). Der
technische Name lässt sich danach nicht mehr ändern, nur der Anzeigename.

### Ränge { #grades data-rights="canManageJobs" }

- Oben steht der niedrigste Rang (Nr. 0). Umsortieren per Griff ⠿ oder ↑/↓, neue Ränge mit
  **+ Rang**.
- Je Rang: technischer Name, Bezeichnung, Gehalt und das Häkchen **Boss** (Chef-Rechte im Framework).
- **Ränge speichern** gibt allen Spielern ihre neue Rangnummer: online sofort, offline in der Datenbank.
  Mindestränge der Standorte ziehen mit.
- Ein Rang, den noch jemand hat, lässt sich nicht entfernen — erst die Mitglieder umsetzen.

!!! note "Andere Skripte ziehen nicht mit"
    Mindestränge in der Konfiguration anderer Skripte (etwa Garagen) werden beim Umsortieren **nicht**
    angepasst. Danach prüfen.

### Einstellungen { #settings data-rights="canManageJobs" }

- **Typ**: Legal, Staatlich oder Illegal. Welche Typen als Fraktion zählen, ist eine [Spielregel](#rules) (Standard
  Staatlich und Illegal): eine [Fraktionssperre](characters.md#faction-ban) hält Charaktere von solchen Jobs fern.
- **Dienste-App**: wie der Job in der App „Dienste“ von te_apps auf Handy und Tablet erscheint.
  **Standard aus der config.lua von te_jobs** lässt gelten, was die `config.lua` des Servers für den Job angibt (nichts,
  wenn er dort fehlt). **Eigene Angaben für diesen Job** gehen vor: in der App anzeigen oder nicht, anrufbar,
  anschreibbar, der Ort unter dem Namen (leer = Titel des ersten Standorts) und bis zu 10 Standorte auf der Karte, je
  Zeile `x, y, Titel` (z. B. `428.0, -981.0, Mission Row`). Eine falsche Zeile speichert nichts und nennt die Zeile.
  Ebenfalls in den eigenen Angaben: der **Name in der App** und ein **Firmenbild** als Link (nur `https://`, bei `http://` sagt das Feld es gleich; leer =
  Wert der `config.lua`, ein Bild, das der Chef in der App setzt, geht vor) sowie vier Auswahlfelder — **oben in der
  Liste**, **von Hand geöffnet und geschlossen** (sonst offen, solange jemand im Dienst ist), **Speisekarte im
  Chef-Menü**, **immer im Dienst** — jeweils **Standard aus der config.lua**, **Ja** oder **Nein**. Die App übernimmt
  Änderungen innerhalb einer Minute. Steht die Speisekarte auf **Nein**, bleiben ihre Seiten gespeichert und sind
  bei **Ja** wieder da. Ein Bild-Link mit `http://` wird beim Speichern mit einem Hinweis abgelehnt.
- Andere Module ergänzen hier ihre Karten.

### Standorte { #points }

Lager und Umkleiden des Jobs, jeweils mit Mindestrang. Ein Spieler sieht sie im Spiel, solange er den Job ab diesem
Rang hat.

- Neue Standorte mit **+ Standort** (Art, Bezeichnung, Koordinaten, Radius, ab Rang). Die Art lässt
  sich danach nicht mehr ändern. Koordinaten kannst du direkt aus dem Spiel einfügen (`vector3(…)`).
- **Lager** (braucht ein Inventar mit Lagern auf dem Server, z. B. ox_inventory; sonst zeigt die Liste es als **nicht verfügbar**): Slots und Gewicht, **Privat** (jeder Charakter hat ein eigenes Fach), **Für alle
  Spieler offen** und **Kühlschrank** (Essen und Trinken verderben darin nicht).
- **Umkleide**: öffnet das Kleidungsmenü des in te_bridge eingerichteten Kleidungsskripts.
- Mit dem Lager-Recht hat jedes Lager einen Link in die [Lager-Ansicht](characters.md#stashes):
  **Lager öffnen ›** bei geteilten Lagern, **Lager ansehen ›** bei privaten (davon gibt es eins je
  Spieler). „Noch nicht angelegt“ heißt, dass das Lager im Spiel noch niemand benutzt hat.
- Am einfachsten setzt du Standorte im Spiel: `/jobadmin` oder der Reiter **Jobs** im
  [IC-Menü](ic-menu.md#jobs), Ort **Wo ich stehe**.

!!! note "Lager löschen"
    Ein gelöschter Lager-Standort verliert seinen Inhalt nicht; er bleibt in der Datenbank.

### Job löschen { #delete-job data-rights="canManageJobs" }

**Job löschen** oben rechts auf der Job-Seite geht nur, wenn

- niemand den Job mehr hat,
- keine Fraktion ihn trägt und
- er weder der Standard-Job der [Spielregeln](#rules) noch geschützt ist (`protectedJobs` in te_jobs, Standard
  `unemployed`).

Zur Bestätigung tippst du den Job-Namen. Der Job verschwindet aus dem Framework, mit Rängen, Einstellungen, allen
Standorten und **allen Lagerinhalten**. Vorher macht das Panel ein Backup.

Eine aufgelöste Fraktion leerst du vorher mit **Alle Mitglieder entlassen** auf der
[Fraktionsseite](factions.md).

### Fraktion { #factions-link }

Fraktionen mit Job zeigen die Ränge im Reiter **Job** ihrer [Fraktionsseite](factions.md) (bearbeitet
werden sie nur hier).

## Welt { #world data-rights="canViewWorld" }

Unter **FiveM-Konfiguration → Welt** stehen in je einem Reiter die festen Karten-Blips, die stehenden NPCs,
die Fahrstühle und die Bevölkerung des Servers. Neue Einträge legst du mit **+ Neu** an, bestehende
mit **Bearbeiten** und **Löschen**. Mit **Aktiv** schaltest du einen Eintrag an oder aus, ohne ihn zu
löschen.

### Blips { #blips }

Titel auf der Karte, Symbol und Farbe per Auswahl mit Vorschau, Größe, **Nur in der Nähe auf der
Minimap** und die Position in X, Y, Z. Ein aus dem Spiel kopiertes `vector3(…)` im X-Feld wird auf
alle drei Felder verteilt.

### NPCs { #npcs }

- **Modell** per **Aus Liste wählen** mit Bildern (dieselbe Liste wie im IC-Menü); eigene Modelle
  kannst du eintippen.
- Position in X, Y, Z plus **Richtung**. Ein `vector4(…)` im X-Feld füllt alles. Gemeint ist die
  Körperhöhe, wie **Hier setzen** im Spiel sie liefert.
- Optional ein **Szenario** wie `WORLD_HUMAN_SMOKING`.

!!! warning "NPCs anderer Systeme"
    Manche NPCs werden von anderen Scripten genutzt (z. B. als Ansprechpartner über ox_target). Wer
    sie verschiebt oder löscht, nimmt dort die Figur weg.

### Fahrstühle { #elevators }

- **Name** und **Etagen** als Zeilen (Bezeichnung, X, Y, Z), sortierbar per Ziehen am Griff ⠿ oder
  mit ↑/↓. Die Reihenfolge ist die im Menü, jede Etage ist Haltestelle und Ziel.
- Unter **Optionen** je Etage: eine Beschreibung (steht im Menü darunter), eine Jobsperre wie
  `ambulance:0, police:2` (Jobname:Mindestrang, leer = jeder) und **Nur Ankunft** (dort kann man
  nicht einsteigen).
- **Durchgang**: genau zwei Punkte, man springt ohne Menü zum anderen. Die Option im Spiel heißt wie
  der Eintrag, z. B. „Hineingehen“.
- Bequemer im Spiel: `/welt` oder [IC-Menü](ic-menu.md#world) → **Welt**, dann **Etage hier**.

!!! note "Löschen nur im Panel"
    Blips, NPCs und Fahrstühle lassen sich im IC-Menü anlegen und ändern, löschen aber nur hier.

### Bevölkerung { #population }

Wie viele Fußgänger, KI-Autos, geparkte Autos und Figuren an festen Plätzen (Bänke, Imbisse,
Baustellen) das Spiel erzeugt.

Die Karte **Steuerung** oben sagt, ob `te_world` die Bevölkerung überhaupt setzt. Aus, lässt es Fußgänger, Verkehr und
KI-Dienste in Ruhe (es entscheiden GTA, das Framework oder ein anderes Skript); die Werte darunter werden trotzdem
gespeichert und wirken, sobald die Steuerung an ist. Umschalten dürfen nur Owner und Admins; es wirkt binnen
weniger Sekunden und steht im Protokoll.

- Jeder Wert ist eine Prozentzahl: **100 % = so voll wie GTA im Story-Modus**, 0 % = niemand. Du
  ziehst den Regler, tippst eine Zahl (z. B. `21`) oder klickst eine Stufe (**Aus**, **Sehr wenig**,
  **Wenig**, **Mittel**, **Story-Modus**).
- Unter jedem Regler steht in Worten, was der Wert ungefähr bedeutet, darunter eine Einschätzung der
  Last für Server und Spieler-PCs. Bis etwa 30 % merkt man davon kaum etwas.
- Darunter schaltest du KI-Boote, Müllwagen, zufällige KI-Polizei und die KI-Einsatzdienste
  (Polizei, Rettungsdienst, Feuerwehr) an oder aus. Normal bleibt alles aus.
- **Alles aus** setzt das Formular auf 0 % und alle Schalter aus; gespeichert wird erst mit
  **Speichern**.
- Jede Änderung steht mit Name und vorher/nachher im **Protokoll** darunter (letzte 20).

Ansehen darf jeder mit Zugriff auf die Welt-Seite, speichern nur, wer das Recht für die Bevölkerung
hat.

!!! warning "Bevölkerung wirkt sofort"
    Die Werte gelten sofort für alle Spieler auf dem Server. Steht oben ein Hinweis zu
    `onesync_population`, erzeugt das Spiel gar keine Bevölkerung. Das muss ein Betreiber in der
    Server-Konfiguration umstellen, danach braucht der Server einen Neustart.

## Rechte { #rights }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Jobs | `canViewJobs` | Jobs ansehen | Jobs mit Rängen, Einstellungen und Standorten ansehen |
| Jobs | `canManageJobs` | Jobs verwalten (wirkt sofort live) | Jobs anlegen und ändern, **sofort** im Spiel |

| Seite (Menüweg) | Pfad | Recht |
|---|---|---|
| **FiveM-Konfiguration → Jobs** | `/fivem/jobs` | `canViewJobs` |

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Welt | `canViewWorld` | Welt ansehen (Blips, NPCs, Fahrstühle) | Welt ansehen, auch den Reiter Bevölkerung |
| Welt | `canManageWorld` | Welt verwalten (wirkt sofort live) | Blips, NPCs und Fahrstühle anlegen, ändern und löschen, **sofort** im Spiel |
| Welt | `canManagePopulation` | Bevölkerung einstellen (Fußgänger, Verkehr, wirkt sofort live) | Fußgänger, Verkehr, geparkte Autos und KI-Dienste einstellen, **sofort** bei allen Spielern |

| Seite (Menüweg) | Pfad | Recht |
|---|---|---|
| **FiveM-Konfiguration → Welt** | `/fivem/world` | `canViewWorld` |
