# Spielinhalte: Items, Shops, Ankauf, Crafting

Unter **FiveM-Konfiguration** pflegst du Inhalte, die für den **ganzen Server** gelten: Items, Shops, Ankauf-Shops
und Crafting. Aus deinen Eingaben erzeugt das Panel die
Konfigurationsdateien der Resources; Lua von Hand schreiben musst du nicht.

| Seite | Menü | Wirkt |
|---|---|---|
| Items, Shops, Ankauf, Crafting | **FiveM-Konfiguration → Items** / **Shops** / **Ankauf** / **Crafting** | erst nach dem [Status-Ablauf](#workflow) (Entwurf → Testserver → Deploy-Anfrage) |

!!! warning "Betrifft alle Spieler"
    Eine Änderung hier gilt für jeden auf dem Server. Teste sie immer auf dem Arbeitsserver, bevor du
    sie veröffentlichst.

## Status-Ablauf: vom Entwurf bis live { #workflow data-rights="canManageItems canManageShops canManageCrafting" }

Jeder Eintrag (Item, Shop, Rezept, Garage …) trägt ein farbiges Status-Abzeichen. Oben rechts auf jeder
dieser Seiten steht dieselbe Aktionsleiste. Der **Arbeitsserver** ist der Testserver, den ein Admin dafür
eingerichtet hat; sein Name steht in den Knöpfen.

| Status | Bedeutung |
|---|---|
| **Entwurf** | Im Panel gespeichert, auf keinem Server aktiv. |
| **Testing** | Auf den Arbeitsserver geschrieben und dort testbar. |
| **Review** | Veröffentlicht: eine Deploy-Anfrage ist angelegt und wartet auf die Übertragung. |
| **Published** | Auf den Ziel-Server der Deploy-Anfrage übertragen, also live. |

1. **Speichern** → Status **Entwurf**. Am Server ändert sich nichts.
2. **Auf ‹Arbeitsserver› generieren** → schreibt alle Entwürfe der Seite auf den Arbeitsserver, Status
   **Testing**. Danach neu starten (siehe [unten](#restart)) und im Spiel testen. Die Meldung nennt die
   geschriebenen Dateien; ließ sich nichts schreiben (zum Beispiel kein Pfad für Ankauf oder Crafting auf diesem
   Server, oder das Skript ist nicht installiert), sagt sie das je Datei, und nichts wird Testing.
3. **Veröffentlichen** → nimmt nur, was auf **Testing** steht, setzt es auf **Review** und legt eine
   Deploy-Anfrage an. Steht nichts auf Testing, lehnt der Dialog ab: erst generieren. Bekommt der Zielserver
   seine Items aus der Spiel-Datenbank, braucht es für sie keine Deploy-Anfrage: Das Panel öffnet
   [Items in der Spiel-Datenbank](#items-database), wo du die getestete Liste auf den Live-Server schreibst.
   Auf der Items-Seite ist die Deploy-Anfrage von der Art **Neu**, wenn nur Items rausgehen, die noch nie live
   waren, **Entfernt** bei nur Löschungen, sonst **Geändert**; die übrigen Seiten nehmen immer **Geändert**.
4. Wer Deploy-Anfragen übertragen darf, überträgt sie auf den Ziel-Server → Status **Published**. Mehr dazu
   unter [Deploy-Anfragen](deploy.md).

!!! tip "Erst sammeln, dann testen"
    Nur **Auf ‹Arbeitsserver› generieren** schreibt auf einen Server, Speichern nicht. Du kannst also mehrere
    Änderungen als Entwurf vorbereiten und sie dann gesammelt testen und veröffentlichen.

**Löschen** läuft denselben Weg: Ein gelöschter Eintrag verschwindet aus dem Entwurf, beim nächsten
Generieren vom Arbeitsserver und mit der nächsten Veröffentlichung auch live. Im Veröffentlichen-Dialog
steht er rot als „Gelöscht“. Ein gelöschtes Item verschwindet auch aus allen Shops, Ankäufen und Rezepten.

Pflichtfelder (Item-Name, Shop-Key, Ergebnis-Item, Kategorie …) und Zahlenfelder prüft das Panel beim
Speichern und noch einmal beim Generieren. Fehlt etwas oder steht keine Zahl, wird mit einer Meldung
abgelehnt und nichts geschrieben, damit keine kaputte Server-Datei entsteht.

### Neu starten { #restart data-rights="canRestartTestServer admin" }

Neben dem Generieren-Knopf steht der passende Neustart, immer auf dem Arbeitsserver:

| Seite | Knopf | Was passiert |
|---|---|---|
| Items, Shops | **‹Arbeitsserver› neu starten** | Der ganze Server startet neu (etwa eine Minute), alle Spieler fliegen raus. Nötig, weil ox_inventory Items und Shops nur beim Start liest. Der Dialog zeigt, wer gerade online ist: frag diese Spieler vorher. |
| Ankauf, Crafting, Garagen | **Script neu starten** | Nur das Ankauf-, Crafting- bzw. Garagen-Skript startet neu (die Resource, in der der Dateipfad dieser Seite liegt). Dauert Sekunden, niemand verliert die Verbindung. |

Nach dem Deploy auch den Live-Server neu starten: Er liest neue Items und Shops nur beim Start.

Wohin die Dateien auf jedem Server gehen (Ankauf und Crafting haben keinen Standardpfad), stellt ein Admin unter
**Einstellungen → Server → (Server) → Inventar öffnen → Generierte Dateien** ein. Die Standards folgen dem Ordner,
in dem te_bridge ox_inventory auf diesem Server meldet. Die Shops-Datei **ersetzt** `data/shops.lua` von
ox_inventory: Von Hand gepflegte Shops in dieser Datei gehen verloren, also erst im Panel anlegen.

### Changelog beim Veröffentlichen { #changelog }

Der Dialog **Veröffentlichen** zeigt, was mitgeht, und fragt nach dem Changelog:

- **Ein Punkt je Zeile**, höchstens 10 Punkte mit je 200 Zeichen.
- Schalter **🔒 Nur intern**: an = die Punkte stehen nur im Team-Log; aus (Standard) = sie erscheinen im
  Changelog für Spieler.
- **Notiz für Deploy-Team** ist optional, z. B. welches Script nach der Übertragung neu starten muss.

Changelog-Text und Sichtbarkeit lassen sich später in der Deploy-Liste noch ändern.

## Items { #items data-rights="canManageItems" }

Unter **FiveM-Konfiguration → Items** pflegst du alle Gegenstände des Inventars (ox_inventory). Links die Liste mit
Suche (Name oder Label), Sortierung und Filtern (Konsum, Alkohol, Rauchen, Entwurf, Testing, Review, Published), rechts
der Editor.

### Item anlegen und bearbeiten { #items-edit }

1. **+ Neu** öffnet den Dialog: **Name (Schlüssel)**, nur Kleinbuchstaben, Ziffern, `_` und `-` (z. B.
   `brot`), und **Label** (Anzeigename). **Anlegen** erzeugt einen Entwurf.
2. Im Block **Basis**: **Label**, **Gewicht**, **Verfall (Minuten, optional)**, **Beschreibung (optional)**,
   **Stapelbar** und **Inventar schließen bei Nutzung**.
3. Je nach Item die Abschnitte für Konsum, Alkohol oder Rauchen ausfüllen (siehe unten).
4. **Speichern**. **Löschen** fragt vorher nach.

!!! tip "Ungespeicherte Änderungen"
    Das Panel merkt sich nicht gespeicherte Eingaben je Item in diesem Browser-Tab. Öffnest du das Item
    wieder, steht „Ungespeicherte Änderungen wiederhergestellt“, und ein gelber Punkt markiert es in der
    Liste. **Verwerfen** setzt das Formular auf den gespeicherten Stand zurück. Neu laden mit `F5` verwirft
    die Entwürfe aller Items dieses Tabs.

### Konsum, Alkohol und Rauchen { #items-consume }

Welche Abschnitte du siehst, hängt davon ab, welche Item-Erweiterungen auf dem Arbeits- und dem Ziel-Server
eingeschaltet sind, z. B. **Konsum (ox_inventory)** oder **Konsum (esx_basicneeds)**, **Alkohol
(devcore_needs)**, **Rauchen (devcore_smoke)**. Abschnitte abgeschalteter Erweiterungen sind ausgeblendet,
ihre gespeicherten Werte bleiben. Ein- und ausschalten können Admins; siehe [Items aus der
Datenbank](../items.md).

- **Konsum:** **Konsumierbar (Essen/Trinken)** anhaken, **Typ** wählen. Leere Felder (Status, Prop,
  Animation) füllt das Panel mit Standardwerten vor, vorhandene bleiben.
- **Hunger und Durst** gibst du in **Prozent** ein (Schritt 0,1): 100 % ist eine volle Anzeige, 30 % füllt
  knapp ein Drittel auf. Unter dem Feld steht der Wert, der auf dem Server landet (z. B. „entspricht
  300000“). Beim Konsum gilt er einmal je Benutzung, beim Alkohol je Schluck bzw. Bissen. Speicherst du,
  ohne das Feld anzufassen, bleibt der Wert genau wie vorher.
- **Rauchen:** erst die **Kategorie** wählen (Rauchware, Zigarettenschachtel, Feuerzeug, Blättchen), bei
  Rauchware zusätzlich die **Art**. Danach siehst du nur die passenden Felder; leere werden mit den Werten
  eines bestehenden Items vorbelegt, was leer bleibt, nimmt beim Generieren den grau angezeigten Standard.
  Ausnahmen: Wirkung (Stress, High, Rüstung) leer heißt „keine Wirkung“, Husten leer heißt „nie“.
- Verweise auf andere Items (Inhalt der Schachtel, Befüllbar mit, Knospe → Joint) müssen auf ein bestehendes
  Item zeigen, sonst lehnt das Speichern ab.
- Die Felder für Animation und Positionen (Anim-Override, Prop & Anim, Positionen/Partikel/Animationen)
  brauchst du nur, wenn ein Prop anders in der Hand liegen soll. Sie nehmen nur Daten an: Zahlen, Texte,
  Tabellen und `vec3(…)`, keinen Code.

### Item-Bild { #items-image }

Über dem Editor lädst du ein Bild hoch: nur **PNG**, es wird als `<name>.png` gespeichert. Die Vorschau
zeigt das aktuelle Bild. Wohin hochgeladen wird, stellt ein Admin ein; ist dort kein Hochladen möglich,
steht statt des Felds ein Hinweis. Neue Bilder im Ordner von ox_inventory sieht das Spiel erst nach dessen
Neustart.

### Items in der Spiel-Datenbank { #items-database }

Je Server kann ein Admin statt des Datei-Wegs den **Datenbank-Weg** einstellen: Das Panel schreibt die Items
dann in die Spiel-Datenbank, und `te_bridge` gibt sie an das Inventar weiter. Der Knopf **Items in der Spiel-Datenbank**
oben auf der Items-Seite öffnet die Übersicht je Server:

- **Weg der Items auf diesem Server:** Datei oder Datenbank (te_bridge). Ändern können nur Admins.
- **te_bridge auf diesem Server:** welches Inventar erkannt wurde und welche Revision veröffentlicht,
  übernommen und (bei ox_inventory) geladen ist. **Erneut übergeben** und **Bestand abfragen** schicken
  einen Auftrag an te_bridge; die Aufträge stehen unten mit Ergebnis.
- **Veröffentlichen → In die Spiel-Datenbank schreiben:** Auf einem Testserver gehen **alle** Items des Panels raus,
  Entwürfe eingeschlossen (sie werden „Testing“). Auf einem Live-Server geht genau die Liste, die zuletzt
  auf den gewählten Testserver ging (**Quelle (Testserver)**), die Items werden „Published“. Dafür brauchst
  du zusätzlich das Recht, Deploy-Anfragen auf diese Server-Art zu übertragen.
- **Items auf diesem Server:** Zustand je Item, z. B. *aktiv*, *wartet auf Neustart*, *Konflikt* (auch von
  Hand bzw. in der Datei gepflegt) oder *von Hand gepflegt*. Handeinträge ohne Funktionen kannst du mit
  **Ausgewählte übernehmen** einmalig als Entwurf ins Panel holen; danach müssen sie aus der Datei des
  Inventars raus, sonst bleibt der Konflikt.
- **Verlauf:** jede Veröffentlichung als Revision. **Zurückrollen** schreibt einen alten Stand als neue
  Revision.

!!! note "Erst nach einem Neustart"
    Bei ox_inventory wirken Items aus der Spiel-Datenbank erst nach einem Neustart des Servers (te_bridge vor
    ox_inventory). Nutzt der Arbeitsserver den Datenbank-Weg, schreibt **Auf ‹Arbeitsserver› generieren**
    keine Item-Datei, sondern veröffentlicht die Items in seine Spiel-Datenbank.

Einrichtung, Stub und Erweiterungen je Server beschreibt die Betreiber-Seite [Items aus der
Datenbank](../items.md).

## Shops { #shops data-rights="canManageShops" }

Unter **FiveM-Konfiguration → Shops** pflegst du die Kauf-Shops von ox_inventory.

1. Shop links wählen oder mit **+ Neu** anlegen (Pflichtfeld **Shop-Key**, dazu **Name (Anzeige)**).
2. **Inventar:** je Zeile **Item · Preis · Grade · Metadata**. Grade ist der Mindest-Jobrang (leer = für alle
   sichtbar), Metadata sind freie Zusatzfelder als `schlüssel=wert`, mehrere mit `;` getrennt, z. B.
   `registered=true; serial=PD`.
3. Nach Bedarf **Standorte (Ped)**, **Target-Zonen**, **Job-Gruppen** (Job · Grade), Blip und
   **Automat-Modelle** ergänzen, dann **Speichern**.

Shops liest ox_inventory nur beim Start: nach dem Generieren den ganzen Arbeitsserver neu starten.

## Ankauf { #buyback data-rights="canManageShops" }

Unter **FiveM-Konfiguration → Ankauf** pflegst du die Ankauf-Stellen: welche Items der Server zu
welchem Preis *ankauft*.

1. Ankauf-Shop wählen oder anlegen (Pflichtfeld **Shop-Key (id)**, dazu **Label**).
2. **Ped-Modell**, **Scenario**, **Heading**, Koordinate und **Blip zeigen** einstellen.
3. Unter **Ankauf — Item + Preis** die Items mit Ankaufpreis eintragen, dann **Speichern**.

!!! note "Währung"
    Wähle **Bargeld** oder **Schwarzgeld**. Bei Schwarzgeld landet der Erlös als Item `black_money` im
    Inventar. Andere Währungen (z. B. Bank) kennt der Ankauf nicht.

!!! warning "Preise aus dem Wirtschafts-Katalog"
    Steht auf der Seite „Preise kommen aus dem Wirtschafts-Katalog“, legt Speichern für geänderte Preise eine
    Katalog-Revision an (Skript-Modul Wirtschaft). Ins Spiel kommen sie erst über **Anwenden** im Katalog. Ohne
    das Recht, Katalog-Preise zu ändern, bleiben Preise, die der Katalog kennt, beim Speichern unverändert.

## Crafting { #crafting data-rights="canManageCrafting" }

Unter **FiveM-Konfiguration → Crafting** pflegst du das Herstellungssystem in zwei Reitern:
**Kategorien & Rezepte** und **Werkbänke**. Einträge klappst du zum Bearbeiten auf.

1. **+ Kategorie:** Key und Label. Sie gruppiert Rezepte und wird von Werkbänken genutzt.
2. **+ Rezept** (in einer Kategorie): **Item (Ergebnis)** und **Kategorie** sind Pflicht, dazu **Menge**
   (oder min/max), **Zeit (s)**, **Erfolg (%)** und die **Zutaten** als Zeilen Item + Menge.
3. **+ Werkbank:** **Bezeichnung**, Koordinaten X/Y/Z, die **Kategorien**, die dort verfügbar sind, und
   **Erlaubte Jobs** (leer = alle).

Rezepte, deren Kategorie es nicht mehr gibt, stehen gesondert mit Hinweis: Kategorie anlegen oder die
Kategorie des Rezepts korrigieren.

## Live-Konfiguration { #live-config }

Manche Skripte nehmen ganze Einstellungsblöcke (HUD-Vorlagen, Händler, Bank …) direkt aus der Spiel-Datenbank statt aus einer
Datei: **FiveM-Konfiguration → Live-Konfiguration** (`/fivem/config`). Die Seite erscheint, sobald ein Skript-Modul sie nutzt und du
einen seiner Blöcke bearbeiten darfst; Owner und Admins sehen alle Blöcke.

- **Weg je Server.** Jeder Block hat je Server einen Weg: *Datei* (wie bisher: generieren, Deploy-Anfrage, Neustart)
  oder *Game-DB (live)*. Umschalten dürfen nur Admins. Veröffentlichen geht nur auf dem Datenbank-Weg.
- **Testserver:** *Veröffentlichen* schreibt den Arbeitsstand des Panels als neue Revision. te_bridge sagt dem Skript
  sofort Bescheid; es prüft jeden Wert und übernimmt die Revision ohne Neustart.
- **Live-Server:** *Veröffentlichen* übernimmt genau die Revision, die zuletzt auf den gewählten Testserver ging — live
  geht, was getestet wurde, nicht was seitdem jemand geändert hat.
- **Rechte:** das Recht des Blocks (z. B. Garagen verwalten) plus das Recht, Deploy-Anfragen auf diese Server-Art
  (Test oder Live) zu übertragen. Owner und Admins dürfen immer.
- **Notfall:** Owner und Admins dürfen den Arbeitsstand direkt auf einen Live-Server bringen. Das hat einen eigenen
  Abschnitt *Notfall (nur Admins)* unter *Veröffentlichen*, braucht einen Grund und steht als *Notfall* im Verlauf und
  im Protokoll.
- **Stand:** *Gilt* ist die Revision, die gelten soll, *Von der Resource übernommen* die, die das Skript wirklich
  geladen hat. Hat es eine Revision abgelehnt (ungültiger Wert), zeigt die Seite den Grund; das Skript behält die
  vorige. Manche Skripte (te_hud, te_crafting) übernehmen eine Revision stattdessen ohne ihre ungültigen Einträge: Die
  Seite zählt dann auf, was fehlt.
- **Verlauf und Zurückrollen:** jede Veröffentlichung bleibt mit Zeit, Autor und Kommentar. *Zurückrollen*
  veröffentlicht eine ältere Revision erneut als neue (nicht die, die schon gilt); *Zurück zur Datei* gibt die
  Steuerung an die eigene Config-Datei des Skripts zurück.
- **Kanal nicht eingerichtet:** Fehlen in der Game-DB des gewählten Servers die Tabellen von te_bridge, nennt die Seite
  sie, statt eine leere Liste zu zeigen. te_bridge ab 1.2.0 auf dem Server einmal starten; es legt sie an.
- **Skripte ohne Modul** (z. B. die Vorlagen von te_hud): ihre Blöcke erscheinen als *Ohne Modul*, sobald das Skript
  einen in die Spiel-Datenbank des gewählten Servers geschrieben hat. Den Inhalt bearbeitest du als JSON — das Skript
  prüft jeden Wert und behält seine vorige Revision, wenn es eine ablehnt. Im Spiel gespeicherte Revisionen stehen als
  *Im Spiel gespeichert* mit dem Admin, der sie gespeichert hat, und du kannst auf sie zurückrollen. Das Recht ist das
  Recht, Deploy-Anfragen zu übertragen (Test oder Live).
- **JSON-Feld:** Es färbt den Inhalt, nummeriert die Zeilen und nennt schon beim Tippen Zeile und Spalte des ersten
  Fehlers; ein Klick auf die Meldung springt dorthin. *Formatieren* rückt den ganzen Text ein, ohne einen Wert zu ändern,
  und lässt sich rückgängig machen. **Tab** rückt ein, **Umschalt**+**Tab** aus; mit
  **Esc** und dann **Tab** verlässt du das Feld per Tastatur. Fehlerhafter Inhalt wird nicht abgeschickt.
- **Inzwischen geändert:** Hat jemand veröffentlicht oder im Spiel gespeichert, nachdem du die Seite geladen hast,
  schreibt das Panel nichts und bittet dich, neu zu laden; deine Änderung landet nie unbemerkt über einer neueren.

## Raw-Lua { #raw-lua data-rights="canEditItemRawLua admin" }

Items, Shops, Ankauf-Shops und Garagen haben ein Feld **Raw-Lua (nur für Sonderfälle, meist leer)**. Es geht
unverändert in die erzeugte Datei und ist für seltene Fälle gedacht, die die Felder nicht abdecken.

- Ohne das Recht siehst du das Feld nicht, und ein vorhandener Wert bleibt beim Speichern unverändert.
- Bei Items lehnt das Speichern einen Syntaxfehler mit Zeilennummer ab.
- Bei Items gehen reine Daten überall mit. Felder mit Funktionen nur auf Servern, auf denen ein Admin „Raw-Lua
  mit Code“ erlaubt hat; der Editor sagt, wo das gilt (siehe [Items aus der Datenbank](../items.md)).
