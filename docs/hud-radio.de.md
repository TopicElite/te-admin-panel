# HUD und Funk

Zwei eigenständige Spiel-Resources aus dem Repository [te-scripts](scripts.de.md). Sie brauchen kein Panel-Modul und sprechen Framework und
Sprach-Skript nur über [te_bridge](bridge.de.md) an, laufen also unter ESX, QBCore und Qbox:

| Resource | Was sie tut | Tabellen |
|---|---|---|
| **te_hud** | HUD: Anzeigen für Status, Fahrzeug, Sprache, Geld und Ort, die jeder Spieler verschieben und einfärben kann, Meldungen, Ankündigungen, Hilfetexte, Fortschrittsbalken, Timer, Dialoge (Eingabe, Bestätigung, Skillcheck, Listenmenü), ein Radialmenü und Geschicklichkeitsspiele; eine React-NUI | keine (Layouts der Spieler im KVP des Clients) |
| **te_radio** | Funkgerät: ein Fenster mit vier gleichzeitig empfangenen Kanälen, gesicherte Frequenzbereiche je Fraktion, Frequenzen, die eine Fraktion bis zum nächsten Neustart für sich sperrt, Kurzwelle im Umkreis, gespeicherte Frequenzen, Funkname, eine Animation beim Funken | `te_radio_profiles` |

Jeder Ordner hat eine `README.md` mit der vollständigen Beschreibung, den Exports und Einstellungen
([te_hud](https://github.com/TopicElite/te-scripts/blob/main/te_hud/README.md),
[te_radio](https://github.com/TopicElite/te-scripts/blob/main/te_radio/README.md)). Beide laufen
für sich; läuft te_radio, hat das Radialmenü von te_hud einen Eintrag, der es öffnet.

## Installation

`te_hud-<version>.zip` und `te_radio-<version>.zip` aus ihren [Releases in te-scripts](scripts.de.md#install) neben `te_bridge` entpacken, genauso wie [te_bridge](bridge.de.md#te_bridge-beschaffen), und die gewünschten
danach starten (te_radio außerdem nach dem Sprach-Skript):

```cfg
ensure oxmysql
ensure te_bridge
ensure te_hud
ensure te_radio
```

Einstellungen: die Zeilen, die du änderst, aus `config.default.lua` (te_hud: `config/config.default.lua`) in eine
`config.lua` daneben kopieren; te_bridge liest sie und führt sie zusammen (Tabellen Schlüssel für Schlüssel, eine
Liste ersetzt die Standardliste ganz). `config.default.lua` selbst nie ändern, jedes Update ersetzt sie; deine
`config.lua` gehört nicht zum Release. Texte gibt es auf Englisch und Deutsch (te_hud `Locale`, te_radio `locale`:
`en` oder `de`).

## te_hud

te_hud ist ein eingebauter Anbieter von te_bridge für die Bereiche `hud`, `notify`, `announce`, `textui`,
`progress`, `input`, `skillcheck`, `menu` und `minigame` (Vorrang vor ox_lib). Sobald es läuft, zeichnet jedes
Skript, das diese Bereiche von te_bridge nutzt, in te_hud, ohne Einstellung. Soll ein anderes Skript einen Bereich
behalten, in den te_bridge-Einstellungen benennen ([te_bridge → Einstellungen](bridge.de.md#einstellungen)).

Aus te_bridge liest es: Charakter und Job, Geld (der Server fragt alle 2 Sekunden), Hunger und Durst sowie den
Sprachzustand (Bereich `voice`). Anzeigen, für die der Server keine Daten hat, gehören in `Disabled`; sie werden dann
weder gezeichnet noch im Einstellungsfenster angeboten. Optional:

- **Postleitzahlen**: `Postals` zeigt auf eine JSON-Liste `[{ "code", "x", "y" }]` in einer anderen Resource (z. B.
  einer Nearest-Postal-Resource). Ohne sie bleibt die Anzeige leer.
- **Logo**: `Logo` und `FadeLogo` nehmen eine Datei der Resource (nach `html/` legen und in `fxmanifest.lua`
  eintragen) oder eine Adresse; leer = kein Logo.
- **Datum und Uhrzeit**: `Date = { format, time }` stellt Datumsanzeige, Uhr und Chat-Zeiten für alle Spieler ein.
  `auto` (Standard) richtet sich nach `Locale`: `de` 22.12.2026, `en` 2026-12-22, `en-US` 12/22/2026 mit
  12-Stunden-Uhr. Oder fest: `iso`, `eu`, `us`, `24h`, `12h` oder ein eigenes Muster wie `DD/MM/YYYY` oder `HH.mm`
  (alle Platzhalter in `config/config.default.lua`). Gespeicherte Layouts bleiben, wie sie sind.
- **Status aus anderen Skripten**: `StatusBags` ordnet State Bags des Spielers (z. B. `alcohol`) einer Anzeige zu.
- **Streamer-Modus**: `StreamerEvents` sind lokale Ereignisse beim Umschalten, für Musik- oder TV-Skripte.
- **Ein anderes HUD daneben**: läuft eine Resource aus `ForeignHuds` (Standard `qb-hud`, `qbx_hud`, `esx_hud`,
  `ps-hud`), lässt te_hud die Minimap in Ruhe (an/aus, Form, Position, GTA-Balken) und warnt einmal in der
  Server-Konsole; zwei HUDs, die das Radar schalten, lassen es flackern. Was dieses
  HUD zeichnet, bleibt über oder unter te_hud stehen: Das große `+ 500` in GTA-Schrift bei einer Geldänderung ist
  `qb-hud`, nicht das Spiel. Darum nur ein HUD betreiben. Ein weiteres HUD in die Liste eintragen.
- **GTA-eigene Geldanzeige**, die manche Skripte einschalten: ausgeblendet, solange te_hud Geld anzeigt. Nicht neben
  einem HUD aus `ForeignHuds` und nicht, wenn `cash` und `bank` beide in `Disabled` stehen.
- **Standardplätze**: Jedes eingebaute Layout lässt oben links frei, dort haben der cfx-`chat` und die meisten anderen
  Chats ihr Fenster; Uhr, Datum und Meldungen stehen oben rechts. Ein gespeichertes Layout eines Spielers bleibt, wie
  es ist: im Einstellungsfenster ein Ausgangslayout neu wählen oder zurücksetzen bringt die neuen Plätze.
- **Chat**: te_hud bringt einen Chat in der HUD-Optik mit, der die cfx-Resource `chat` ersetzt (`Chat` in der
  Config). Er nimmt dieselben Ereignisse an (`chat:addMessage`, `chat:addSuggestion(s)`, `chat:removeSuggestion`,
  `chat:addTemplate`, `chat:clear`, `chatMessage`) und löst das Server-Ereignis `chatMessage` aus; Skripte brauchen
  keine Änderung. Befehlsvorschläge, die andere Skripte früher geschickt haben, sind nach einem Neustart von te_hud wieder da. Mit `enabled = 'auto'` läuft er nur, solange kein Chat aus `Chat.foreign` (Standard `chat`,
  okokChat und weitere) gestartet ist: `ensure chat` aus der `server.cfg` nehmen. Spieler verschieben das
  Fenster im Einstellungsfenster, ändern seine Größe (Breite und Höhe per Ziehen an der Ecke, Skalierung) und wählen, ob die Zeilen verblassen. Optional: Uhrzeit, Umkreis für
  Nachrichten, Namens-Tags per ACE, `/me` `/do` `/ooc`, Zeilen bei Beitritt/Verlassen (`joins`, ab Werk aus), Spam-Schutz. Eine Resource mit
  `dependency 'chat'` im Manifest: diese Zeile entfernen, oder in te_hud's `fxmanifest.lua` `provide 'chat'`
  einkommentieren, wenn der Chat von te_hud immer läuft (Einzelheiten in `te_hud/README.md`, Abschnitt Chat).

**Vorlagen und Standard-Aussehen**: eine Liste von Vorlagen. te_hud liefert `classic`, `strip`, `edge`, `round` und
`minimal` (Standard `strip`); `Presets` in `config/config.lua` enthält nur die Abweichung des Servers: ein Eintrag
mit einer mitgelieferten id ändert sie (Name und/oder Layout), `{ id, hidden = true }` blendet sie aus, eine neue id
legt eine Vorlage an. Fällt der Eintrag weg, ist die mitgelieferte Vorlage zurück; Updates von te_hud erreichen so
jede Vorlage, die ein Server nie geändert hat. `Default` ist `{ use = '<id>' }` (oder ein Layout); nennt er eine
ausgeblendete oder fehlende Vorlage, gilt `strip`, sonst die erste. Admins mit dem ACE `PresetAce` (bei jedem Öffnen des Einstellungsfensters neu geprüft; Standard
`te_hud.presets`) ändern dieselbe Liste im Spiel: Änderungen speichern, umbenennen, als neue speichern, als Standard
setzen, zurücksetzen und löschen (beides mit Rückfrage; beim Löschen des Standards wird der neue abgefragt; die
letzte Vorlage bleibt). Die Änderung geht in den [Config-Kanal](bridge-api.de.md#config-channel) von te_bridge (Block
`te_hud/layouts`), wenn der Server ihn nutzt (`PresetStore`: `auto`, `channel`, `file`); sonst gilt sie bis zum
Neustart, und Editor und Server-Konsole zeigen die Zeilen zum Einfügen in `config.lua`. Der Kanal liegt genauso über
der Datei, sein Standard gewinnt. Alles läuft auch ohne Admin-Panel; mit dem Panel steht der Block unter
**FiveM-Konfiguration → Live-Konfiguration** als Block „ohne Modul“: als JSON bearbeiten, eine getestete Revision live
bringen, zurückrollen und jede im Spiel gespeicherte Revision mit dem Admin sehen, der sie gespeichert hat.
Vorhandene `config.lua`-Dateien und Kanal-Revisionen laden unverändert.
Das gespeicherte Layout eines Spielers ist seine eigene Kopie: es bleibt, wenn seine Vorlage später geändert,
ausgeblendet oder gelöscht wird; Spieler ohne gespeichertes Layout folgen dem Standard. Frühere ids (`bisher`,
`leiste`, `kante`, `rund`) und ids wie `kante_server` laden weiter. Einstellungsfenster und Texte folgen `Locale`
(`en` oder `de`).

Der Editor ist auch ein Admin-Werkzeug von te_bridge (Bereich `admin`, [Admin-Werkzeuge](bridge-api.de.md#admin-tools)):
*HUD-Vorlagen* im Hub `/teadmin` und, solange te_staff läuft, als Punkt seiner unteren Leiste; es öffnet das
Einstellungsfenster (das Menü schließt dafür, der Editor braucht den Blick aufs HUD). `PresetAce` gilt immer; `PresetStaffRight` (Standard `false`) lässt zusätzlich ein Recht von
te_staff zählen, solange te_staff läuft (ein IC-Recht oder `'*'` für die Panel-Gruppe mit allen IC-Rechten). te_hud
braucht te_staff nicht.

Befehle (`Commands`): `/hud`, `/cinema`, `/hudmenu` (Einstellungsfenster), `/streamermode`; mit `Locale = 'de'`
zusätzlich die deutschen Namen `/kino`, `/hudmenue`, `/streamermodus` (der englische Name gilt immer). Das Radialmenü öffnet
standardmäßig mit `Z`; Spieler ändern die Taste in den FiveM-Tastenbelegungen.

Die Web-Oberfläche liegt fertig gebaut in `html/`. Nur zum Ändern: `web/` enthält die React- + Vite-Quellen
(`npm ci`, `npm run build`).

## te_radio

| Braucht | Wofür |
|---|---|
| ein Sprach-Skript mit Funkgerät im te_bridge-Bereich `voice` (eingebaut: `yaca-voice`, `saltychat`, `pma-voice`, `mumble-voip`) | Kanäle, gesicherte Frequenzen, Funken; was welches Voice-Skript kann: [Voice-Skripte](bridge-api.md#voice) |
| ein Inventar mit dem Funkgerät-Item (`itemName`, Standard `radio`) | ohne Item kein Kanal (`requireItem = false` schaltet das ab) |
| oxmysql | Tabelle `te_radio_profiles` (Funkname, gespeicherte Frequenzen, Animation je Charakter), beim ersten Start angelegt |

Fraktionen sind eine **Liste** `groups`: jeder Eintrag nennt die Jobs, die dazugehören, die Teile von
`securedRange`, die er nutzen darf, und ob er Kurzwelle hat. Frequenzen sind Text (`"911.0"`) mit bis zu
drei Nachkommastellen; `123.40` und `123.4` sind dieselbe. Eine gesicherte oder gesperrte Frequenz gehört ihrer Fraktion:
andere können nicht beitreten, und wer beim Sperren darauf ist, verlässt sie. mumble-voip schützt selbst nichts, dort lehnt
nur te_radio ab.

Das Funkgerät öffnet sich mit `/radiomenu` oder durch Benutzen des Items (`itemName`, Standard `radio`):
te_radio macht es unter ESX, QBCore und Qbox selbst benutzbar, mit und ohne ox_inventory. Andere Funk-Skripte mit
demselben Item stoppen. Befehle (`commands`): `/radio [kanal] [frequenz]`, `/radiomenu`,
`/radioui` (Fenster anordnen), `/radiofocus`, `/shortwave`, `/radioblock`, `/radiounblock`, `/radiolist`; mit `locale = "de"` zusätzlich `/funk`,
`/funkmenue`, `/funkui`, `/funkfokus`, `/kurzwelle`, `/funksperre`, `/funkfreigabe`, `/funkliste`. Die
Kurzwellen-Taste hat keinen Standard; Spieler legen sie in den FiveM-Tastenbelegungen fest.

Andere Skripte dürfen die State Bags `radioName` (Name, den Zuhörer sehen) und `radioDeadZone` (kein Empfang, z. B.
im Tunnel) des Spielers setzen. Server-Export `forceLeave(playerId)`, Client-Export `leaveAllChannels()`.

Das Funkgerät behält seine Geräte-Optik (das Gehäusebild); Akzent, Schrift, Ecken, Leuchten, Bewegung und Flächen darin
folgen dem UI-Theme von te_bridge (Panel-Reiter „Spiel-Oberfläche“, sonst `Config.ui` von te_bridge) wie die übrigen
TE-Skripte. Die Kanalfarben bleiben in `colours` der te_radio-Config.

## Fremdbestandteile

te_hud bringt Schriften unter der SIL Open Font License 1.1 und React (MIT) in der gebauten Oberfläche mit; die
Lizenztexte liegen bei den Dateien, die vollständige Liste steht in
[`THIRD_PARTY_NOTICES.md`](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md) im Wurzelordner von
te-scripts. Das Bild des Funkgeräts in te_radio ist eigenes Material des Projekts.
