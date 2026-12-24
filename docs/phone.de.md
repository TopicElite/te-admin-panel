# Handy

Drei Spiel-Resources aus dem Repository [te-scripts](scripts.de.md): ein Smartphone, ein Tablet und die Apps, die auf
beiden laufen.
Sie brauchen kein Panel-Modul und sprechen Framework, Sprach-Skript und alle anderen Skripte nur über
[te_bridge](bridge.de.md) an, laufen also unter ESX, QBCore und Qbox:

| Resource | Was sie tut | Tabellen |
|---|---|---|
| **te_phone** | das Handy: Anrufe (Konferenzen, Firmennummern, Telefonzellen), Nachrichten mit Gruppen und Geld senden, Kamera und Galerie, Uhr, Rechner, Karte, Wetter, Sprachmemos, Musik, ein App-Store und ein Startbildschirm mit Ordnern; Apps anderer Resources laufen darin | `te_phone_*` |
| **te_apps** | Apps für te_phone und te_tablet: Life Invader (Beiträge, Seiten, Anzeigen), Instapic, YellowPages, Marketplace, Spark, DarkChat, Trendy (Kurzvideos), Mail, Notizen, Fotos, Garage, „Dienste“ (Firmenverzeichnis mit Nachrichten und Anrufen) und Fleeca (Bankkonto) | `te_apps_*` |
| **te_tablet** | das Tablet: Startbildschirm mit Dock, Ordnern und Widgets, App-Store, Einstellungen, Online-Banking, Kontakte aus te_phone, Spiele mit Bestenliste, die Aufträge von te_mechanic; auch die Apps von te_apps laufen darin | `te_tablet_*` |

Die vollständige Beschreibung, Exports und Events stehen im README jedes Ordners (englisch):
[te_phone](https://github.com/TopicElite/te-scripts/blob/main/te_phone/README.md),
[te_apps](https://github.com/TopicElite/te-scripts/blob/main/te_apps/README.md),
[te_tablet](https://github.com/TopicElite/te-scripts/blob/main/te_tablet/README.md).

## Installieren

Die Archive aus ihren [Releases in te-scripts](scripts.de.md#install) neben `te_bridge` entpacken und danach starten,
te_apps nach te_phone und te_tablet:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_phone
ensure te_tablet
ensure te_apps
```

Alle drei brauchen te_bridge 1.2.0 oder neuer. Die Tabellen entstehen bei jedem Start (nur was fehlt). Einstellungen: die Zeilen, die du änderst, aus
`config.default.lua` in eine `config.lua` daneben kopieren; für te_apps mindestens die Mail-Domain `Mail.domain`.
Texte: te_phone `locale`, te_apps und te_tablet `Locale` (`en` oder `de`).

1. **Das Handy-Item**: ein Inventar-Item mit dem Namen aus `item` der te_phone-Config (Standard `phone`). Es darf
   nicht stapeln. Die Nummer gehört dem Charakter, nicht dem Item: wer ein Handy öffnet, sieht seine eigene Nummer,
   auch auf einem weitergegebenen; die Metadaten tragen nur die Nummer dessen, der es zuerst geöffnet hat, als Etikett.
   Fertige Einträge liegen in `te_phone/install/items/`
   (ox_inventory, eigenes Inventar von ESX, QBCore); mit dem Panel legst du es unter **FiveM-Konfiguration → Items**
   an ([Items aus der Datenbank](items.de.md)). Das Tablet-Item ist `Item` der te_tablet-Config (Standard `tablet`),
   Einträge in `te_tablet/install/items/`.
2. **Fotos, Videos und Sprachmemos** gehen zu Fivemanage: `set te_phone_media_key "<API-Schlüssel>"` in der
   Server-Config (`set`, nie `setr`). te_bridge liest den Schlüssel und schickt die Anfrage; te_phone stellt selbst
   keine HTTP-Anfrage.
3. **Karten-App**: Ein Bild der GTA-Karte liegt te_phone nicht bei (die Grafik gehört Rockstar Games). Ohne Bild
   zeigt die App ein neutrales Raster mit der Position des Spielers, gespeicherten Orten und Firmen. Ein Bild, das du
   verwenden darfst, kommt nach `web/img/`, als eigene Zeile in `files` der `fxmanifest.lua` und in die Einstellung
   `map = { image = 'map.jpg', bounds = { minX, maxX, minY, maxY } }` (GTA-Koordinaten der Bildränder).
4. **Moderatoren** einer App in te_apps brauchen das ACE `te_apps.moderate.<app>` (`lifeinvader`, `instapic`,
   `pages`, `market`).

## Was sie von te_bridge nehmen

| Bereich | te_phone | te_apps |
|---|---|---|
| Framework (Charakter, Job, Geld) | ✓ Geld senden vom Bankkonto | ✓ |
| Inventar | ✓ das Handy-Item (Etikett mit der Nummer) | ✓ Items für Apps |
| `voice` | ✓ Anrufe (eingebaut: `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip`); Lautsprecher und Stumm im Anruf nur mit yaca-voice | |
| Screenshots | ✓ Kamera (braucht `screenshot-basic`) | |
| `weather` | ✓ Wetter-App (z. B. qb-weathersync) | |
| `target` | ✓ Telefonzellen | |
| `duty`, Multijob | ✓ Firmennummern erreichen, wer im Dienst ist | ✓ Firmenverzeichnis |
| `banking`, `billing` | | ✓ Fleeca |
| Fahrzeuge, `garage` | | ✓ Garagen-App |

Ohne Skript für einen optionalen Bereich fehlt dieser Teil: keine Anrufe ohne ein Sprach-Skript, das te_bridge kennt,
keine Fotos ohne `screenshot-basic`, keine Wetter-App ohne Wetter-Skript. Bereiche und ihre Anbieter:
[te_bridge](bridge.de.md) und die [Bridge-Schnittstelle](bridge-api.de.md).

Optionale Resources:

- `te_hud`: Streamer-Modus, und te_apps zeigt Anzeigen als HUD-Ankündigung ([HUD und Funk](hud-radio.de.md))
- `te_garage` und `te_mechanic`: Garagennamen, Fahrzeuge in einer Werkstatt und Kilometerstand in der Garagen-App ([Fahrzeug-Skripte](vehicle-scripts.de.md))
- eine Job-Resource für das Firmenverzeichnis: Einstellung `Services.resource` von te_apps, Standard `te_jobs`
  ([Jobs und Welt](jobs-world.de.md))

## Tablet

te_tablet nimmt von te_bridge dasselbe wie te_apps (Charakter, Job, Item, Multijob, `banking` und `billing` für seine
Bank-App) und braucht keine weitere Resource. Optional: te_apps (die meisten Apps), te_phone (Kontakte), te_mechanic
(Werkstatt-App).

- **Apps**: eingebaute Apps stehen in `Apps` der te_tablet-Config, andere Resources bringen ihre über den Export
  `RegisterApp` mit. Web-Apps und Änderungen an eingebauten Apps (Name, Jobs, Reihenfolge, an/aus) gehören in die
  Tabelle `te_tablet_apps`, gelesen beim Start.
- **Werkstatt-App**: Namen, Orte und Mitarbeiter-Ränge der Werkstätten kommen aus te_mechanic, illegale erscheinen als
  „Privatwerkstatt“ ohne Name, Route und Mechaniker. `Workshops` (Jobname → `{ label, coords, duty, private }`)
  überschreibt nur einzelne Werte.
  Kunden sehen ihre Aufträge, die Belegschaft das Auftragsbrett, der Chef-Rang des Jobs kann die Aufträge von bis zu
  90 Tagen als JSON oder CSV ausgeben. Kundennamen im Export sind nur für Charaktere bekannt, die gerade online sind.

## Aussehen

Das Handy behält sein eigenes Geräte-Aussehen: Hüllenfarbe, Hintergrundbild, iOS- oder Android-Stil, hell oder dunkel,
Größe und Ruhemodus stellt jeder Spieler selbst ein. Akzent, Schrift, Signalfarben, Fokusrahmen, Bewegung, die
Skalierung des Betreibers und die Währung kommen aus dem gemeinsamen UI-Theme von te_bridge (Admin-Panel,
Einstellungen → Spiel-Oberfläche, oder `Config.ui` von te_bridge, siehe [UI-Theme](bridge.de.md#ui-theme)), ebenso
die Telefonzelle und die Kamera-Hinweise. Ecken, Leuchten und durchscheinende Flächen gelten nur für die Telefonzelle
und die Kamera-Hinweise; das Gerät behält seine runde Form.

Die Apps von te_apps übernehmen die Ecken des Geräts, in dem sie laufen: im Handy rund, auch wenn die übrigen Fenster
des Servers eckig sind; im Tablet dieselben Ecken wie die eigenen Apps des Tablets, die dem UI-Theme folgen. Das Gerät
gibt sie jeder Seite mit, die es in einem Rahmen zeigt: `radii=panel:16px,ctrl:11px,…` in der Adresse und dieselbe Liste
als `radii` neben `theme` in der Nachricht `te:theme` nach einem Theme-Wechsel. Eine eigene App kann sie als
`--te-r-panel`, `--te-r-ctrl` usw. setzen oder ignorieren.

## Bilder, Streams und IP-Adressen

Wer ein Bild sieht, lädt es von dessen Host, und der Host erfährt dabei die IP-Adresse des Betrachters. Spieler können
deshalb nur Bilder und Sprachmemos von bekannten Hosts verschicken und veröffentlichen, oder Fotos, die schon in ihrer
eigenen Galerie liegen:

| Einstellung | Wo | Wofür |
|---|---|---|
| `media.hosts` | te_phone | Bilder und Memos in Chats, geteilte Karten, Bild der eigenen Kontaktkarte |
| `PhotoHosts` | te_apps, te_tablet | Beiträge, Profile, Mails, Firmenbilder, Kontakte im Tablet |
| `services.imageHosts` | te_jobs | Seiten einer Speisekarte |

Alle drei stehen auf `fivemanage.com`, Subdomains eingeschlossen. Trag nur Hosts ein, die du selbst betreibst oder denen
du vertraust, nie einen, bei dem Spieler den Server hinter einem Link bestimmen. Aus lb-phone übernommene Fotos behalten
ihre alte Adresse und laden vom Host, den lb-phone benutzt hat. Lieder (Musik-App) laden von YouTube, nur beim Spieler,
der sie hinzugefügt hat.

**Live-Streams** der Kamera gehen von Spieler zu Spieler. Ohne Relay könnten beide Seiten die IP-Adresse der anderen
sehen, deshalb gibt es keine Live-Streams, bis du ein Relay einrichtest (ein TURN-Server, zum Beispiel coturn):

```cfg
set te_phone_turn_urls "turn:turn.example.com:3478"
set te_phone_turn_user "<Name>"
set te_phone_turn_password "<Passwort>"
```

`set`, nie `setr`. Wer streamt oder zuschaut, bekommt Name und Passwort für die Verbindung; begrenze deshalb Bandbreite und
Sitzungen des Relays und nutze das Konto für nichts anderes. Mit Relay reicht der Server nur Adressen des Relays weiter.
`live = { direct = true }` in der te_phone-Config erlaubt Streams ohne Relay; Spieler können dann die IP-Adresse der
anderen erfahren. `live = { enabled = false }` schaltet sie ganz ab.

## Fleeca (Bank)

Die Bank-App nutzt nur te_bridge (Bereiche `banking` und `billing`): Der Kontostand ist das Bankgeld des Frameworks,
Überweisungen gehen an eine Kontonummer (Renewed-Banking, qb-banking: die Citizen-ID) oder an eine Server-ID in der
Form `#12`; der Empfänger muss online sein. Die Rückfrage nennt den Namen nur, wenn der Empfänger in der Nähe steht. Was das gewählte Bank-Skript nicht kann (PIN, Verlauf, Rechnungen), wird
ausgeblendet. Eine Rechnung im Namen der Firma braucht den Job und den Dienst (Bereich `duty`).

## Befehle

| Resource | Befehl (deutscher Name) | Wer |
|---|---|---|
| te_phone | `/te_phone_open` (`/handy`): öffnet das Handy, Taste `key` der Config | alle mit dem Item |
| te_phone | Tasten `te_phone_answer`, `te_phone_hangup` (nie übersetzt, Spieler ändern sie in den Spieleinstellungen) | alle |
| te_phone | Konsole `te_phone_import` (`handyimport`), `te_phone_apps` (`handyapps`, listet die Apps anderer Resources) | Server-Konsole |
| te_phone | Konsole `te_phone_number <id> [nummer]` (`handynummer`), `te_phone_pin <id>` (`handycode`), `te_phone_reset <id>` (`handyzuruecksetzen`): neue Nummer, Sperrcode entfernen, Einstellungen zurücksetzen; `<id>` = Server-ID oder Charakter-Kennung | Server-Konsole |
| te_apps | Konsole `apps_birdy` (`birdyimport`) | Server-Konsole |
| te_tablet | `/te_tablet_open` (`/tablet`): öffnet das Tablet, Taste `Key` der Config | alle mit dem Item |

Eigene Namen gehören in `commands` (te_phone) bzw. `Commands` (te_apps, te_tablet): [Befehlsnamen](bridge.de.md#befehlsnamen).

## Apps und Handys ohne Panel

Was das Panel für Handys bietet, geht auch ohne es:

- **Apps an/aus, nur für Jobs:** `appAccess` in der `config.lua` von te_phone, je App-ID, z. B.
  `appAccess = { weather = { enabled = false }, fleeca = { jobs = { police = 0 } } }` (`jobs` = Job und niedrigster
  Rang). System-Apps bleiben immer. Anfragen einer App, die ein Spieler nicht hat, lehnt der Server ab. Eine Zeile, die das Panel in `te_phone_apps` schreibt, schlägt die Datei.
- **Nummer, Sperrcode, Einstellungen:** die Konsolenbefehle `te_phone_number`, `te_phone_pin` und `te_phone_reset`
  oben. Wer seinen Code vergessen hat, bekommt ihn mit `te_phone_pin <Server-ID>` entfernt.

Einzelheiten, auch für andere Werkzeuge, die die Tabellen `te_phone_apps` und `te_phone_actions` nutzen wollen, im
README von te_phone.

## Umstieg von lb-phone

lb-phone wird nur gelesen, nie geändert; vorher stoppen.

- `te_phone_import check` zählt, `te_phone_import run` übernimmt, was fehlt (Handys, Kontakte, Sperren, Anrufe der
  letzten 90 Tage, Chats mit Nachrichten und Reaktionen, Orte, Wecker, Sprachmemos, Fotos) und lässt sich wiederholen,
  `te_phone_import undo yes` entfernt, was der Import gebracht hat.
- `apps_birdy check | import | undo` übernimmt die Birdy-Konten in Life Invader.
- Trendy übernimmt die lb-phone-Tabellen `phone_tiktok_*` einmal von selbst, bei einem Start, an dem es sie gibt und
  Trendy noch keine Konten hat; `Trendy = { import = false }` in der `config.lua` von te_apps schaltet das ab.

## Mail von außerhalb des Spiels

Ein anderes Programm (ein Gerichtssystem, eine Website) kann über zwei Routen von te_bridge Adressen nachschlagen und
Mails senden: `/v1/apps/mail/address` und `/v1/apps/mail/send`. Es signiert jede Anfrage wie das Panel mit dem
te_bridge-Schlüssel des Servers, seine Adresse muss in `te_bridge_allowed_ips` stehen. Eingeschaltet wird das mit
`Mail.api.enabled = true`, die erlaubten Absendernamen stehen in `Mail.api.senders` der `config.lua` von te_apps.
Einzelheiten im README von te_apps und unter [Routen der Bridge](bridge-api.md#routen-der-bridge).
