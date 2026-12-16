# Items aus der Datenbank

Das Panel hält die Items in seiner eigenen Datenbank (**FiveM-Konfiguration → Items**) und bringt sie auf einem
von zwei Wegen auf einen Spielserver, je Server wählbar:

- **Weg über die Datenbank:** Das Panel schreibt die Items in die Tabelle `te_items` der Spiel-Datenbank
  des Servers und legt einen Auftrag ins Postfach von [te_bridge](bridge.de.md). Die Bridge übergibt sie
  dem Inventar und meldet zurück, was das Inventar kennt. Nötig ist nur die Spiel-Datenbank, kein
  Dateizugriff.
- **Weg über Dateien** (Standard): Das Panel schreibt mit **Auf &lt;Arbeitsserver&gt; generieren** eine Datei über den
  Dateizugriff des Servers (lokal oder SSH) in dessen Resources und bringt sie mit einer Deploy-Anfrage
  weiter.

Den Weg legt ein Admin auf der Seite **Items in der Spiel-Datenbank** fest (einen je Server).

## Wie die Items ins Inventar kommen

| Inventar | Weg über die Datenbank | Wirksam |
|---|---|---|
| ox_inventory (ESX, Qbox) | die Bridge schreibt `te_bridge/generated/ox_items.lua`; der Stub in `data/items.lua` lädt sie | nach dem nächsten Neustart des Servers (te_bridge vor ox_inventory) |
| qb-inventory (QBCore) | `QBCore.Functions.AddItem`/`UpdateItem` | sofort; entfernte Items nach dem nächsten Start |
| ESX ohne ox_inventory | Zeilen in der Tabelle `items` | nach dem nächsten Start von es_extended |

ox_inventory liest seine Items einmal beim Start, auf dem Server und auf jedem Client
(`modules/items/shared.lua`); im laufenden Betrieb lässt sich kein Item hinzufügen, und seine Exports
geben nur Kopien heraus. Deshalb schreibt die Bridge eine Datei, statt Items zu registrieren. FXServer
lässt eine Resource nur in ihren eigenen Ordner schreiben, also liegt die Datei unter
`te_bridge/generated/ox_items.lua`, und der Stub in `ox_inventory/data/items.lua` lädt sie von dort. Die
Datei gehört der Bridge, bearbeite sie nie von Hand.

Die Spieler bekommen die Datei mit te_bridge (`files { 'generated/*.lua' }` im Manifest). Der Server packt
diese Dateien beim Start von te_bridge; eine später geschriebene Datei erreicht die Spieler erst, wenn
te_bridge wieder startet. Daraus folgt:

- Starte te_bridge in der `server.cfg` **vor** ox_inventory. Der Server selbst liest die Datei in jeder
  Reihenfolge (`LoadResourceFile` liest auch eine noch nicht gestartete Resource), eine falsche
  Reihenfolge zeigt in der Server-Konsole also keine Warnung; die Reihenfolge gilt den Spielern, die die
  Datei aus dem Paket von te_bridge laden.
- Neue Items wirken nach einem **Neustart des Servers**. te_bridge und danach ox_inventory neu zu starten
  geht auch, ein ganzer Neustart ist aber sicherer.
- Eine Veröffentlichung, während der Server aus ist, schreibt te_bridge erst bei seinem Start, nachdem es
  seine Dateien gepackt hat; sie braucht deshalb einen zweiten Neustart. Die Seite *Items in der Spiel-Datenbank*
  zeigt die Revision, die ox_inventory geladen hat, und die, die die Spieler bekommen haben, und warnt,
  wenn sie abweichen.
- te_bridge liefert keine `generated/ox_items.lua` mit: Ein Update von te_bridge überschreibt die erzeugte
  Datei nie.
- **Der erste Start, nachdem du den Stub eingesetzt hast,** ist ein Sonderfall. te_bridge schreibt die
  Datei erst, nachdem es `te_items` gelesen hat, und bis dahin hat ox_inventory ohne sie geladen. Unter
  ESX hängt ox_inventory die Items der ESX-Tabelle `items`, die es nicht kennt, an `data/items.lua` an;
  Items, die du schon ins Panel übernommen hast, stehen dann wieder im Stub, zählen als von Hand
  gepflegt und erscheinen als Konflikt. Entferne nach diesem ersten Start die angehängten Einträge am
  Ende des Stubs (oder kopiere den Stub neu) und starte den Server neu; ab dann
  gibt es die Datei, und es wird nichts mehr angehängt. Die Spieler bekommen die Datei ohnehin erst mit
  diesem zweiten Neustart.

### Der Stub für ox_inventory

ox_inventory kann von sich aus keine zweite Item-Datei laden, deshalb ersetzt ein kleiner Lader aus te_bridge,
der **Stub**, die `data/items.lua`. Mit ox_inventory brauchen ihn beide Wege: der Weg über die Datenbank für
`te_bridge/generated/ox_items.lua`, der Weg über Dateien für `data/te_panel_items.lua` (das Panel schreibt die
Item-Datei nicht nach `ox_inventory/data/`, solange `data/items.lua` sie nicht nennt). Ohne Stub kommen die
Items des Panels nie bei ox_inventory an.

Einmalig, Schritt für Schritt:

1. **Umbenennen:** `ox_inventory/data/items.lua` in `ox_inventory/data/te_own_items.lua`. Darin ändert sich
   nichts: Der Stub lädt sie, wie sie ist, alle deine Items wirken weiter (auch mit Client-Funktionen) und
   zählen als von Hand gepflegt.
2. **Kopieren:** `te_bridge/stubs/ox_inventory/data/items.lua` nach `ox_inventory/data/items.lua`.
3. **Reihenfolge in der `server.cfg`:** `ensure te_bridge` vor `ensure ox_inventory` (siehe oben).
4. **Server neu starten** und in die Konsole schauen: `[te_bridge] te_bridge is not started before
   ox_inventory` heißt, die Reihenfolge stimmt nicht; ein doppelt definiertes Item meldet eine Warnung, der
   Eintrag von Hand gewinnt.
5. **Im Panel prüfen:** *Items in der Spiel-Datenbank* zeigt je Server, ob der Stub da ist (*vorhanden*),
   *veraltet* (ein älterer Stub, der `data/te_bridge_items.lua` lud: neu kopieren) oder *fehlt*
   (`data/items.lua` lädt die Item-Datei von te_bridge nicht). te_bridge meldet das mit jeder Rückmeldung —
   nach jedem Start und auf **Bestand abfragen** —, auch solange `te_items` noch leer ist; bis zur ersten
   Rückmeldung steht dort *noch nicht gemeldet*.

Auf einem Linux-Spielserver sind Schritt 1 und 2 (Pfade wie in deinem `resources/`-Ordner):

```bash
cd /pfad/zu/resources/[ox]/ox_inventory
mv data/items.lua data/te_own_items.lua
cp /pfad/zu/resources/[te]/te_bridge/stubs/ox_inventory/data/items.lua data/items.lua
```

Danach ziehst du Items nach und nach ins Panel: [importieren](#import-aus-einer-vorhandenen-itemslua), in die
Spiel-Datenbank schreiben und aus `data/te_own_items.lua` löschen. Solange ein Item dort steht, gewinnt der
Eintrag von Hand, und das Panel zeigt es als Konflikt. Items, die du später von Hand ergänzt, kommen in
`data/te_own_items.lua` oder in die Tabelle von `return merge { … }` am Ende des Stubs (Form
`['name'] = { label = '…', … },`); steht ein Name in beiden, gilt der aus dem Stub. **Diese Tabelle bleibt das
Letzte** im Stub: Unter ESX hängt ox_inventory Items der ESX-Tabelle `items` an, indem es die letzte `}`
ersetzt, und alles nach der Tabelle würde das zerstören.

Der Stub lädt `data/te_own_items.lua` (deine bisherigen Items), `te_bridge/generated/ox_items.lua` (Weg über die
Datenbank, per `LoadResourceFile`) und `data/te_panel_items.lua` (Weg über Dateien), wenn es sie gibt; fehlt die erzeugte Datei und läuft te_bridge
nicht, warnt er in der Konsole. Ist ein Name von Hand und in einer generierten Datei definiert, gewinnt der von
Hand, und die Konsole warnt; das Panel zeigt das Item als Konflikt.

Aktualisierst du ox_inventory, indem du den Ordner ersetzt, kopiere den Stub und `data/te_own_items.lua`
wieder hinein. Unter ESX hängt ox_inventory Items aus der ESX-Tabelle `items`, die es
nicht kennt, an `data/items.lua` an; der Stub funktioniert damit weiter.

## Veröffentlichen

Der Weg eines Items über Dateien, vom Panel bis auf den Live-Server:

1. **Pfade einmal je Server prüfen:** Einstellungen → Server → (Server) → **Inventar öffnen** → *Generierte
   Dateien*. Die Standards folgen dem Ordner, in dem te_bridge ox_inventory auf diesem Server meldet
   (`[standalone]/ox_inventory/…` beim ESX-Rezept, sonst etwa `[ox]/ox_inventory/…`); ohne Meldung nehmen sie
   `[ox]/ox_inventory` an. Auf Arbeits- und Live-Server dieselben Pfade verwenden (siehe
   [Dateipfade](#dateipfade)).
2. **Auf die Shops-Datei achten:** Der Pfad *Shops* **ersetzt** beim Generieren `data/shops.lua` von
   ox_inventory. Von Hand gepflegte Shops in dieser Datei gehen verloren — erst im Panel anlegen oder `-` als
   Pfad eintragen, dann lässt das Panel die Datei in Ruhe.
3. Item **speichern** (Entwurf), **Auf &lt;Arbeitsserver&gt; generieren** (Status *Testing*), den Arbeitsserver neu
   starten und testen.
4. **Veröffentlichen** legt die Deploy-Anfrage für den Live-Server an (Status *Review*), vom Typ *Neu*, wenn jedes
   Item darin zum ersten Mal live geht, sonst *Geändert*; ihre Ausführung kopiert die Dateien (Status *Published*). Danach den Live-Server neu starten: ox_inventory liest Items nur beim Start.

Die Seite **Items in der Spiel-Datenbank** zeigt je Server, was die Bridge gemeldet hat: das Inventar, ob der
Stub eingerichtet ist, die veröffentlichte, von der Bridge übernommene und von ox_inventory geladene
Revision, und je Item einen Zustand:

| Zustand | Bedeutung |
|---|---|
| aktiv | in `te_items`, und das laufende Inventar hat es mit demselben Label und Gewicht (ox_inventory: und hat diese Revision geladen) |
| wartet auf Neustart | in `te_items`, aber noch nicht im laufenden Inventar |
| Konflikt | in `te_items` und zusätzlich von Hand oder in der Datei des Wegs über Dateien |
| nicht veröffentlicht | im Panel, nicht in `te_items` |
| von Hand gepflegt | nur in der von Hand gepflegten Datei (oder in der eigenen Liste des Frameworks) |

**In die Spiel-Datenbank schreiben** funktioniert wie die Test- und Live-Schritte beim Weg über Dateien:

- Auf einem **Testserver** schreibt es jedes Item des Panels, Entwürfe eingeschlossen; Entwürfe werden zu
  *Testing*.
- Auf einem **Live-Server** schreibt es genau die Liste, die zuletzt auf einen Testserver geschrieben
  wurde (standardmäßig den Arbeitsserver oder den, den du auswählst) — live geht, was getestet wurde,
  nicht, was seitdem bearbeitet wurde. *Testing* und *Review* dieser Items werden zu *Published*.

Jede Veröffentlichung ist im Panel eine Revision mit der vollständigen Liste; **Zurückrollen** schreibt
eine ältere Liste erneut als neue Revision. Raw-Lua, das reine Daten sind (Zahlen, Strings, Tabellen,
Vektoren), kommt in die Spalte `data`. Felder mit Code (Funktionen, Aufrufe) gehen nur dorthin, wo der
Server es erlaubt (siehe [Raw-Lua mit Code](#raw-lua-mit-code)); sonst geht das Item mit seinem Datenteil,
und der Verlauf nennt die Felder, die von Hand gepflegt bleiben.

Nutzt der Arbeitsserver den Weg über die Datenbank, veröffentlicht **Auf &lt;Arbeitsserver&gt; generieren** die Items in
dessen Spiel-Datenbank, statt die Item-Datei zu schreiben. „Geschrieben“ meldet es nur, wenn wirklich etwas auf
dem Server angekommen ist (eine Datei oder die Items in seiner Spiel-Datenbank); sonst nennt es je Datei, was
übersprungen wurde und warum.

**Veröffentlichen** auf der Items-Seite legt nur für Dateien eine Deploy-Anfrage an. Bekommt das Standard-Ziel
seine Items aus der Spiel-Datenbank, fehlt die Item-Datei darin — die Items gehen über **Items in der Spiel-Datenbank**
auf dem Live-Server live, mit Revisionen und Zurückrollen. Bleibt keine andere Datei übrig (keine Erweiterung mit
eigener Datei ist am Ziel an), entsteht keine Deploy-Anfrage: Das Panel öffnet *Items in der Spiel-Datenbank* und sagt
das, und die Items bleiben auf *Testing*, bis du sie dort auf den Live-Server schreibst.

Rechte: *Items verwalten* für die Seite; Schreiben und Zurückrollen brauchen zusätzlich das Recht, auf
dieser Art Server (Test oder Live) Deploy-Anfragen auszuführen. Den Weg ändern nur Admins.

## Erweiterungen

Neben dem Inventar kann ein Item Werte für weitere Skripte tragen: wie es konsumiert wird, Alkohol, Rauchen.
Jedes solche Skript ist eine **Erweiterung**, je Server an- oder abschaltbar unter **Einstellungen → Server →
(Server) → Inventar**:

| Erweiterung | Resource | Teil im Editor | Wohin die Werte gehen |
|---|---|---|---|
| Konsum über ox_inventory | `ox_inventory` | Konsum | ins Item selbst: `client.status`, `client.anim`, `client.prop`, `client.usetime` (und `consume = 0`, wenn das Item bleibt); ox_inventory gibt den Status ans Framework weiter |
| esx_basicneeds | `esx_basicneeds` | Konsum mit Animations-Override | eigene Datei, Standard `[esx_addons]/esx_basicneeds/config_items.lua` |
| devcore_needs | `devcore_needs` | Alkohol | eigene Datei, Standard `[standalone]/devcore_needs/configs/zzz_panel_consumeitems.lua` |
| devcore_smoke | `devcore_smoke` | Rauchen | eigene Datei, Standard `[standalone]/devcore_smoke/configs/zzz_panel_smokeitems.lua` |

- **Erkennung.** te_bridge meldet den Zustand dieser Resources (`GetResourceState`) bei ihrem Start, sobald
  eine davon startet oder stoppt, und auf **Neu erkennen**. Bis zum Speichern hakt die Seite an, was läuft,
  als Vorschlag; ein Skript schlägt dabei den Konsum über ox_inventory, weil beide dasselbe Item bedienen
  würden. Ohne Meldung zeigt sie die Standardwerte.
- **Standard bei einer neuen Installation:** nur der Konsum über ox_inventory. Alles andere gilt erst, wenn
  ein Admin die Seite speichert.
- **Warnung, kein Fehler:** Ist eine Erweiterung an, ihre Resource läuft aber nicht, markiert die Seite das.
  Generieren schreibt die Werte trotzdem; sie wirken, sobald die Resource läuft.
- **Konflikt:** Konsum über ox_inventory und esx_basicneeds können nicht beide an sein.
- **esx_basicneeds: eine Zeile in seiner `fxmanifest.lua`.** Die Resource lädt nur `config.lua`; trag die Datei
  des Panels direkt dahinter in dieselbe Liste ein (in jede Liste, wenn `config.lua` in mehreren steht):

    ```lua
    shared_scripts {
        -- … die Einträge, die schon dastehen …
        'config.lua',
        'config_items.lua', -- Items aus dem Panel
    }
    ```

    Ohne die Zeile bricht das Generieren ab, bevor
    etwas geschrieben ist, und nennt die Datei. Die Datei **ergänzt** `Config.Items` aus `config.lua`
    (`Config.Items['cola'] = { … }`): Deine eigenen Einträge wie `bread` und `water` bleiben, ein gleichnamiges
    Item aus dem Panel gewinnt. Danach die Resource oder den Server neu starten.
- **devcore_needs** lädt alle Dateien in `configs/` alphabetisch, `zzz_panel_consumeitems.lua` zuletzt; die
  Manifest-Datei bleibt, wie sie ist. Die Datei ergänzt `Config.ConsumeItems` genauso, eigene Einträge bleiben.
- **Achtung bei der devcore_smoke-Datei:** Sie schreibt alle vier Tabellen (`RollingPapers`, `Lighters`,
  `CigarettePack`, `SmokingItems`) und **ersetzt**, was `configs/items.lua` setzt: Die Verweise zwischen ihnen
  (Schachtel → Zigarette, Knospe → Joint) stimmen nur, wenn das Panel jedes Item kennt. Rauch-Items, die du
  von Hand in `items.lua` pflegst, gehen verloren — leg sie vorher im Panel an.
- **Pfade.** Erweiterungen mit eigener Datei nehmen einen Pfad relativ zum Resources-Ordner (eine
  `.lua`-Datei, kein `..`). Vor dem Schreiben prüft das Panel, ob die Resource die Datei lädt (siehe
  [Weg über Dateien](#weg-uber-dateien-das-panel-pruft-ob-die-datei-geladen-wird)).
- **Editor.** Der Item-Editor zeigt nur die Teile der Erweiterungen, die am Arbeitsserver oder am Ziel der
  Veröffentlichung an sind. Werte der Teile, die er nicht zeigt, bleiben beim Speichern erhalten; schaltest
  du die Erweiterung wieder an, sind sie wieder da.
- **Generieren** überspringt abgeschaltete Erweiterungen und sagt das im Ergebnis und im Verlauf, mit der
  Zahl der Items, die Werte dafür tragen.

Jede Änderung auf der Seite steht im Protokoll (**Einstellungen → Protokoll**). Öffnen können sie nur Owner
und Admins.

## Raw-Lua mit Code

Raw-Lua ist ein Block Felder, der an die Item-Definition angehängt wird (Recht *Raw-Lua bearbeiten*). Reine
Daten gehen immer mit. Felder mit Code — `buttons = { { action = function(slot) … end } }`,
`client = { add = function() … end }`, Aufrufe wie `GetHashKey('x')` — gehen nur dorthin, wo der Server es
erlaubt:

- **Einstellung:** *Raw-Lua mit Code erlauben* auf derselben Seite, Standard **aus**. Nur Owner und Admins
  schalten sie an, nachdem sie die Warnung bestätigt haben: Der Code läuft auf dem Spielserver und, im
  `client`-Teil, auf den Rechnern aller Spieler. Wer *Raw-Lua bearbeiten* hat, kann dann dort Code
  ausführen. Die Änderung steht im Protokoll.
- **Syntaxprüfung beim Speichern:** Das Panel liest Raw-Lua (Lua 5.4 mit den Ergänzungen von CfxLua:
  Backtick-Hashes, `+=` & Co., `?.`), ohne es auszuführen, und lehnt kaputtes Lua mit der Zeile ab. Dafür
  braucht das Panel keine Lua-Laufzeit, und die Antwort kommt schon beim Bearbeiten; te_bridge übersetzt den
  Code vor dem Schreiben noch einmal mit dem echten `load` (Weg über die Datenbank), und das bleibt maßgeblich.
- **Geschützte Blöcke:** Jedes Item mit Code kommt in einen eigenen Block in `te_bridge/generated/ox_items.lua` (Weg über
  die Datenbank) bzw. `te_panel_items.lua` (Weg über Dateien). Der Block übersetzt und startet nur den Code
  dieses Items; schlägt das fehl, fehlt das Item und wird in der Konsole des Servers bzw. Clients genannt.
  Auf dem Server meldet die Bridge es zusätzlich (`code_error` in `te_item_report`, sichtbar auf der
  Item-Seite). Die übrigen Items laden.
- **Einstellung aus:** Beim Speichern eines Items mit Code warnt das Panel, dass seine Funktionen von Hand in
  `data/items.lua` bleiben; der Datenteil geht wie gewohnt, und der Verlauf nennt die zurückgehaltenen Felder.
- **Live** bekommt die Liste, die zuletzt auf den Testserver ging, mit Code nur, wenn auch der Live-Server
  Code erlaubt.
- Item-Code führt nur ox_inventory aus. Bei qb-inventory oder ESX ohne ox_inventory übergibt die Bridge den
  Datenteil und lässt den Code weg (steht im Ergebnis).

## Import aus einer vorhandenen items.lua

1. Starte den Server mit te_bridge. Sobald ox_inventory gestartet ist, meldet die Bridge jedes Item, das
   sie kennt; dazu liest sie `data/items.lua` und `data/te_own_items.lua` in einer leeren Umgebung (kein Code der Datei kommt an
   irgendetwas heran).
2. Auf der Seite kannst du Items, die es nur von Hand gibt und die keine Funktionen enthalten, anhaken und
   als Entwürfe übernehmen. Spalten werden zu Feldern, alles andere zu Raw-Lua (dafür braucht es das Recht
   *Raw-Lua bearbeiten*, sobald welches anfällt). Items mit Funktionen werden markiert und bleiben von Hand
   gepflegt.
3. Schreibe sie in die Spiel-Datenbank, entferne sie aus `data/te_own_items.lua` bzw. `data/items.lua` (sonst
   erscheinen sie als Konflikt) und starte neu. Die nächste Meldung zeigt sie als aktiv.

## Weg über Dateien: Das Panel prüft, ob die Datei geladen wird

Vor dem Schreiben prüft das Panel jede generierte Datei: Die Resource muss existieren (eine
`fxmanifest.lua` auf dem Pfad) und die Datei laden — ein Eintrag ihres Manifests passt auf sie
(`'config/*.lua'`, `'configs/**'`, der genaue Pfad). In `ox_inventory/data/` muss eine Datei, die nicht zu
ox selbst gehört, in `data/items.lua` (dem Stub) genannt sein. Fehlt die Resource, wird die Datei
übersprungen (das Skript ist nicht installiert); eine Resource, die die Datei nicht lädt, stoppt den
ganzen Lauf, bevor irgendetwas geschrieben wird. `data/items.lua` überschreibt das Panel nie. Die Dateien
der [Erweiterungen](#erweiterungen) schreibt es nur für Erweiterungen, die an sind, und an den je Server
eingestellten Pfad.

### Dateipfade

Wohin die generierten Dateien gehen, steht je Server unter **Einstellungen → Server → (Server) → Inventar öffnen →
Generierte Dateien**, relativ zum Resources-Ordner:

| Datei | Standard |
|---|---|
| Items (Weg über Dateien) | `<Ordner von ox_inventory>/data/te_panel_items.lua` |
| Shops | `<Ordner von ox_inventory>/data/shops.lua` — **ersetzt** die eigene `data/shops.lua` von ox_inventory |
| Ankauf-Shops | keiner |
| Crafting | keiner |

Der Ordner von ox_inventory ist der, den te_bridge für diesen Server meldet (aus `GetResourcePath`, relativ zum
Resources-Ordner, zum Beispiel `[standalone]/ox_inventory`); die Seite nennt ihn über der Tabelle. Solange
te_bridge ihn nicht gemeldet hat (keine Spiel-Datenbank, te_bridge läuft noch nicht), nehmen die Standards
`[ox]/ox_inventory` an, und die Seite sagt das — **Neu erkennen** bittet te_bridge um eine Meldung.

Ankauf und Crafting haben kein Standard-Skript und deshalb keinen Standard: Trage den Pfad der Config deines
Skripts ein (zum Beispiel `[scripts]/my_buyback/config_shops.lua`), sonst wird die Datei nicht geschrieben, und
**Veröffentlichen** lehnt mit einem Hinweis ab. Ein leeres Feld nimmt den Standard, `-` schreibt die Datei auf
diesem Server nirgends hin (das Generieren sagt das dann einmal, ohne sie als übersprungen zu nennen). Eine Deploy-Anfrage kopiert denselben relativen Pfad von der Quelle zum Ziel, also auf
beiden Servern denselben Pfad verwenden; in die Anfrage geht der Pfad der Quelle (des Arbeitsservers).
**Script neu starten** auf den Seiten Ankauf und Crafting startet die Resource, in der der Pfad liegt (der erste
Ordner, der keine `[Kategorie]` ist).

Die Standards selbst kommen aus `config.items.ox-items-relative-path`, `config.items.shops-relative-path`,
`config.items.sellitems-relative-path` und `config.items.crafting-relative-path` (Umgebung `CONFIG_ITEMS_*`);
in einem Standard mit dem Ordner `ox_inventory` wird alles bis dahin durch den gemeldeten Ordner ersetzt.
Reihenfolge: ein für den Server gespeicherter Pfad, dann der Standard im gemeldeten Ordner, dann der
eingestellte Standard.

## Item-Bilder

Item-Bilder heißen `<Item-Name>.png`, in der Schreibweise des Item-Namens (`bread.png`, `WEAPON_PISTOL.png`).
Wo sie liegen, ist eine Einstellung: **Einstellungen → Item-Bilder**. Von dort zeigt das Panel sie an
(Items-Seite, Inventar von Charakter, Fahrzeug und Lager, Bundles), dorthin lädt es hoch, und te_staff
bekommt die passende Adresse fürs Spiel. **Verbindung testen** lädt ein bekanntes Bild
(`item-images.test-image`, Standard `water`) so, wie das Panel es laden würde.

| Quelle (`item-images.source`) | Wo die Bilder liegen | Panel zeigt | Hochladen | Im Spiel |
|---|---|---|---|---|
| **Panel** (`panel`, Standard) | `<data-dir>/items` | `/item-images/<Datei>`, ohne Anmeldung | ja | `setr inventory:imagepath "https://<Panel>/item-images"` in der `server.cfg`; braucht `panel.base-url` |
| **Eigener Webserver** (`web`) | unter `item-images.web.base-url` (nur https), z. B. `https://items.example.com/<Datei>` | direkt vom Webserver | nur mit Schreibweg, sonst nur Anzeige | dieselbe Adresse; `inventory:imagepath` darauf setzen |
| **Inventar auf dem Spielserver** (`ox-inventory`) | der Bildordner des Inventars auf einem Spielserver: `ox_inventory/web/images` oder `qb-inventory/html/images` | `/item-images/<Datei>`, für angemeldete Nutzer vom Server gelesen und zehn Minuten zwischengespeichert | ja, über den Dateizugriff dieses Servers | `nui://<Resource>/<Ordner>/`, z. B. `nui://ox_inventory/web/images/`; te_staff nimmt den Dateinamen je Item aus dem Inventar (qb-inventory benennt manche Bilder anders als das Item) |

- **Inventar auf dem Spielserver:** `item-images.ox.server` nennt den Server (leer = der Hauptserver, auf
  dem gespielt wird); `item-images.ox.folder` ist relativ zu dessen Ordner `resources/`, Standard
  `[ox]/ox_inventory/web/images`, für QBCore `[qb]/qb-inventory/html/images`. Liegt der Ordner dort nicht, sucht der Test `ox_inventory/web/images` in
  den Kategorie-Ordnern und prüft, ob das Manifest von ox_inventory ihn ausliefert. Neue Dateien sehen die
  Spieler erst nach einem Neustart von ox_inventory (oder des Servers): FiveM schickt die Dateien einer
  Resource beim Start der Resource.
- **Schreibweg eines Webservers:** `item-images.web.upload-server` (ein Server mit Dateizugriff) und
  `item-images.web.upload-folder` (relativ zum Datenordner dieses Servers, dort, wo die `server.cfg` liegt).
  Dein Webserver muss genau diesen Ordner unter der Basis-Adresse ausliefern. Fehlt eins von beiden, sagt die
  Items-Seite, dass auf dem Webserver hochgeladen wird, und blendet das Upload-Feld aus.
- **Prüfungen:** Dateinamen sind schlicht (`[A-Za-z0-9_.-]`, kein Punkt am Anfang, Bild-Endung), Uploads
  müssen echte PNGs sein; das Panel schreibt nie außerhalb des Bildordners und legt auf einem Server keinen
  fehlenden Ordner an. Die Adresse des Webservers darf keinen Benutzer, kein `?` und kein `#` enthalten.
  Bilder auf den Seiten dürfen schon von jedem https-Host kommen (die Content Security Policy erlaubt
  `img-src *`), ein weiterer Header ist nicht nötig.
- **te_staff** holt die Adresse über te_bridge (`fetchItemImageBase`, `GET /api/fivem/server/item-images`)
  beim Start und alle fünf Minuten und nimmt nur `https://`- und `nui://`-Adressen an. Ohne Antwort, oder
  bei der Quelle „Panel“ ohne `panel.base-url`, nimmt es die Bilder, die das Inventar selbst nennt (te_bridge
  `getItems`), sonst `nui://ox_inventory/web/images/`.

## Tabellen

`te_bridge` legt seine Tabellen bei jedem Start aus `te_bridge/sql/items.sql` an; der Datenbank-Benutzer
von oxmysql braucht dafür das Recht `CREATE`. Postfach und Zustandstabelle beschreibt
[bridge.de.md](bridge.de.md#tabellen-postfach-und-items).

| Tabelle | Zweck |
|---|---|
| `te_items` | Name, Label, Gewicht, stapelbar, schließen bei Benutzung, Beschreibung, Verfall, Bild; weitere Felder des Inventars als JSON in `data` (Vektoren als `{"__vec":[x,y,z]}`); `revision` = Veröffentlichung, die die Zeile zuletzt geändert hat; `code` = die Felder mit Code, nur wo der Server [Raw-Lua mit Code](#raw-lua-mit-code) erlaubt |
| `te_item_report` | schreibt die Bridge nach dem Start des Inventars und nach jedem Neuladen: ob das Inventar das Item gerade kennt und ob es von Hand, in der Datei des Panels oder in `te_items` definiert ist; `code_error` = warum der Code des Items nicht geladen hat |

In der Panel-Datenbank hält `item_route` den Weg je Server und `item_publication` jede Veröffentlichung,
`item_extension_setting` die Erweiterungen je Server (keine Zeile = Standard), `item_code_setting` die
Code-Einstellung je Server und `item_file_setting` die Pfade der generierten Dateien je Server (keine Zeile =
Standard, leerer Pfad = wird nicht geschrieben). te_bridge legt die gemeldeten Resource-Zustände in `te_bridge_state` ab
(`resources.state`, `resources.paths` = die Ordner relativ zum Resources-Ordner, `resources.scanned_at` in
Epoch-Sekunden, `resources.watch`).

## Noch nicht

Shops, Ankauf, Rezepte und Garagen gehen bisher nur den Weg über Dateien.
