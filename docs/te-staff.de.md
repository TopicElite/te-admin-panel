# te_staff

`te_staff` ist das Staff-Menü im Spiel: Dienst, Zuschauen, Banns und Verwarnungen aus dem Spiel, `/report`,
Warteschlange und Verbindungsfenster sowie das Verteilen der Gruppen und ACEs aus dem Panel an Spieler. Es liegt jedem
Release bei und spricht mit dem Panel und dem Framework nur über [te_bridge](bridge.de.md), läuft also auf ESX, QBCore
und Qbox. Was das Team damit macht, steht im Handbuch unter [IC-Menü](handbook/ic-menu.de.md).

te_staff ist optional. Die Bridge, das Panel und alle seine Seiten arbeiten ohne es. Ohne es gibt es im Spiel kein
Staff-Menü, keine Warteschlange und kein Verbindungsfenster, und niemand bekommt die Gruppen und ACEs aus dem Panel.
Speichern auf den Seiten Jobs und Welt, Lager, Kicks, Relogs und Nachrichten aus dem Panel gehen ohne es (te_bridge ab
1.2.0); die Routen für Funktionen von te_staff selbst antworten `503`, und **Verbindung testen**
meldet `te_staff: nicht installiert`. Schalte dann auch die Module *IC-Menü & FiveM-Rechte*, *Warteschlange* und
*Reports aus dem Spiel* aus ([Module](modules.de.md)): Sie stellen te_staff ein und wirken ohne es nicht.

## Installation

| Panel-Version | Woher te_staff kommt |
|---|---|
| ein Release | das Asset **`te_staff-<version>.zip`** auf der [Release-Seite](https://github.com/TopicElite/te-admin-panel/releases), mit seiner `.sha256`. Nimm das der Version, die dein Panel und te_bridge haben: Sie gehören zusammen |
| vor dem ersten Release oder ein Build aus einem Checkout | der Ordner **`te_staff/`** des Repositorys, aus demselben Checkout wie das Panel |

Entpacke das Archiv neben `te_bridge` (es enthält den Ordner `te_staff/` selbst) und lass den Ordnernamen.
te_staff braucht `ox_lib` und startet **nach** te_bridge; `screenshot-basic` ist optional und liefert die Bildschirmfotos
zu `/report`.

te_staff verteilt die FiveM-Gruppen und ACEs aus dem Panel mit `add_principal`/`add_ace` und nimmt sie mit
`remove_…` wieder weg. Eine Resource darf diese Befehle nur mit Erlaubnis ausführen, die `server.cfg` bekommt deshalb:

```cfg
ensure oxmysql
ensure ox_lib
ensure screenshot-basic   # optional
ensure te_bridge

add_ace resource.te_staff command.add_ace allow
add_ace resource.te_staff command.remove_ace allow
add_ace resource.te_staff command.add_principal allow
add_ace resource.te_staff command.remove_principal allow
ensure te_staff
```

Ohne diese Zeilen zeigt die Konsole `Access denied for command add_principal`, und niemand bekommt seine Rechte. Ein
Gruppen-ACE spart hier nichts: Die Resource bräuchte eine eigene Gruppe und die Gruppe dieselben vier Rechte.
`command allow` für die ganze Resource ist kürzer, erlaubt ihr aber jeden Konsolenbefehl.

Nach einem Neustart meldet **Verbindung testen** auf der Server-Seite ([Server](servers.de.md)) `te_staff: läuft`.
`restart te_staff` (oder `restart te_bridge`, das te_staff wieder startet) geht auch mit Spielern im Spiel: Nach etwa
zehn Sekunden hat jeder Admin mit geladenem Charakter seine Menü-Rechte wieder. Der Dienst ist nach dem Neustart aus
und lässt sich wieder einschalten.

Zum Aktualisieren den Ordner ersetzen und die eigene `config/config.lua` behalten ([Einstellungen](#settings)); sie ist
nicht im Archiv.

### Bundle-Item

Erstattungen als Bundle (ein Item, das die erstatteten Items enthält) brauchen das Item `te_bundle` in ox_inventory.
Der Eintrag steht in `te_staff/install/items/ox_inventory.lua`; füge ihn in `ox_inventory/data/items.lua` ein oder
lege ihn auf der Items-Seite des Panels an. Bundles gehen nur mit ox_inventory.

## Wer das Menü öffnen darf

Das Spiel findet ein Teammitglied über die Discord-Kennung, die FiveM für den Spieler meldet; Discord muss beim
Verbinden also auf dem Rechner des Spielers laufen. Das Menü öffnet sich, wenn dieses Discord-Konto zu einem aktiven,
nicht gesperrten Teammitglied des Panels mit mindestens einem IC-Recht gehört und der Spieler mit einem Charakter
eingeloggt ist. Die IC-Rechte vergibst du im Panel: IC-Gruppen und eigene IC-Rechte eines Mitglieds, auch je Charakter
([Rechte-Referenz](handbook/permissions.de.md#ic-rights)). Mitglieder der FiveM-Gruppe aus der Einstellung
`ic-menu.all-rights-group` ([Konfiguration](configuration.de.md)) bestehen jede Prüfung, auch außer Dienst.

| Taste | Öffnet |
|---|---|
| `F9` | das **Quick Menu**, bedient mit den Pfeiltasten |
| `Tab` im Quick Menu, `/te_fullpanel` | das **volle Panel** mit allen Bereichen (keine Standardtaste: `F10` belegen viele Admin-Menüs wie esx_adminmenu; jeder Spieler kann eine eigene Taste belegen) |

Jeder Spieler kann die Tasten in FiveM unter **Einstellungen → Tastenbelegung → FiveM** ändern. Alle Tasten und
Befehle: [IC-Menü → Tasten und Befehle](handbook/ic-menu.de.md#keys).

Jeder Befehl hört auf seinen englischen Namen und mit `language = "de"` zusätzlich auf einen deutschen: `/report`
(`/melden`), `/te_quickmenu` (`/te_schnellmenue`), `/te_fullpanel` (`/te_adminmenue`), `/te_duty_toggle`
(`/te_dienst`), `/te_noclip_toggle` (`/te_noclip`), `/te_toggle_playerids` (`/te_spielerids`), `te_pe_debug`
(`te_pe_diagnose`) und in der Server-Konsole `resetqueue` (`warteschlange_leeren`) und `te_waveshield_watermark`
(`te_waveshield_wasserzeichen`). Ein ACE nennt immer den englischen Befehl (`command.resetqueue`) und gilt für beide
Schreibweisen; Tastenbelegungen hängen am englischen Namen. Die Befehle der Team-Chats (`teamChats`, Standard `/htc`,
`/tmc`, `/gdc`) benennst du selbst, sie haben nur diese eine Schreibweise. Die Namen folgen der Sprache beim Start von
te_staff: nach einer Änderung von `language` te_staff neu starten. Eigene Namen gehören in die Einstellung `commands`,
Schlüssel ist der englische Name (`commands = { report = "ticket" }`, je Sprache `{ report = { de = "meldung" } }`,
`false` = aus); siehe [Befehlsnamen](bridge.de.md#befehlsnamen).

## Aussehen { #look }

Menü, Schnellmenü und Bundle-Fenster nutzen die gemeinsame Spiel-Oberfläche von te_bridge und folgen deren
[UI-Theme](bridge.md#ui-theme): Akzent, Schrift, Ecken, Animationen, Glow, Flächen, Logo und Skalierung, eingestellt im
Panel unter **Einstellungen → Spiel-Oberfläche** oder in `ui` der `config/config.lua` von te_bridge. Darüber behält jedes
Teammitglied das Design, das es im Panel unter **Profil → Design** gewählt hat: Farbschema (Pure Black, Dunkel, Hell),
Ecken und einen eigenen Akzent (der Standard *Panel-Standard* behält euren Akzent). Der Größenregler in den Einstellungen des Menüs
multipliziert sich mit der Skalierung des Themes. Eigene Optik-Einstellungen hat te_staff nicht.

## Zuschauen und Sprache

Beim Zuschauen (Spectate) lässt te_staff den Admin vom beobachteten Spieler aus hören und schaltet den eigenen Ped
stumm, der unsichtbar unter dem Ziel steht. Beides geht über den te_bridge-Bereich `voice`. yaca-voice kann beides. Mit
pma-voice wird der Admin stummgeschaltet, kann aber nicht vom Spieler aus hören (pma-voices eigener Zuhör-Modus, den
es beim Zuschauen selbst einschaltet, lässt den Admin alle hören); mit SaltyChat und mumble-voip geht beides nicht. Eine
Meldung zu Beginn des Zuschauens sagt dem Admin, was fehlt. Was welches Voice-Skript kann:
[Voice-Skripte](bridge-api.md#voice).

## Admin-Werkzeuge anderer Resources { #admin-tools }

Resources mit eigener Admin-Oberfläche (Preiskatalog von te_economy, Vorlagen von te_hud) melden sie bei te_bridge an,
nie bei te_staff. Solange te_staff läuft, ist jedes Werkzeug, das das Teammitglied nutzen darf, ein Punkt der unteren
Leiste, mit Icon und Namen der Resource, neben Fahrzeuge, Spieler und Items; was nicht passt, steht hinter *Mehr* am
Ende der Leiste. Ein Werkzeug kann stattdessen einen Platz im Menü nennen ([Plätze](bridge-api.de.md#admin-tools):
Admin-Tuning von te_mechanic steht im Reiter Fahrzeuge neben *Full Tunen*); das Staff Center listet keine Werkzeuge
der Resources. Ein Werkzeug mit eigener Seite (Preiskatalog von te_economy) erscheint im Menü; jedes andere schließt
das Menü und öffnet die Oberfläche der Resource, nachdem te_bridge das Recht erneut geprüft hat. Punkte kommen und gehen
bei offenem Menü, wenn eine Resource startet oder stoppt. Der Befehl `/teadmin` von te_bridge öffnet für Teammitglieder
das Menü auf dem ersten Werkzeug mit Seite (sonst dem Staff Center), für alle anderen den Hub von te_bridge. Die ACE
eines Werkzeugs gilt immer; ein Werkzeug kann zusätzlich ein Recht von te_staff nennen (ein IC-Recht oder `"*"` für die Panel-Gruppe mit allen IC-Rechten), das ohne te_staff nirgends zählt.
Keine Resource braucht te_staff: ohne stehen dieselben Werkzeuge im Hub. **Welt** (Editor von te_world) und **Jobs**
(te_jobs) sind solche Punkte; die IC-Rechte `canEditworld` und `canEditjobs` öffnen sie weiterhin
([Editor im Spiel](jobs-world.de.md#world-editor)). Einzelheiten:
[Admin-Werkzeuge](bridge-api.de.md#admin-tools).

## Einstellungen { #settings }

Die Einstellungen mit ihren Standardwerten stehen in `te_staff/config/config.default.lua`. Ändere diese Datei nicht:
Was du änderst, kommt in eine `config/config.lua` daneben, gleicher Aufbau, nur die abweichenden Zeilen (te_bridge liest
beide, wie seine eigenen [Einstellungen](bridge.de.md#einstellungen)). Listen wie `teamChats` oder `dutyOutfits`
ersetzen die ganze Liste.

| Einstellung | Standard | Bedeutung |
|---|---|---|
| `language` | `"en"` | Sprache des Menüs und aller Meldungen von te_staff: `de` oder `en`. Die frühere ConVar `te_staff_language` wird ignoriert; setzt die server.cfg sie noch, warnt die Konsole beim Start — Zeile entfernen |
| `discordInvite`, `unbanUrl`, `cardLogo` | leer | Knöpfe und Logo der Karten im Verbindungsfenster; die Texte kommen aus dem Panel (Einstellungen → Discord → Vorlagen) |
| `queue.enabled`, `queue.maxConnecting` | `true`, `20` | Warteschlange beim Verbinden; aus = Spieler verbinden direkt |
| `fallbackMinAccountAgeDays` | `14` | Mindestalter des Discord-Kontos, solange das Panel kein Urteil liefert (0 = keine Prüfung) |
| `dutyOutfit`, `dutyOutfits`, `dutyEndsWhenOutfitLost`, `dutyFreezeNeeds` | aus, leer, an, an | Dienst-Outfit und was der Dienst ändert |
| `commands` | leer | eigene Befehlsnamen, Schlüssel ist der englische Name ([Befehlsnamen](bridge.de.md#befehlsnamen)) |
| `teamChats`, `teamchatRetentionDays` | drei Chats, `7` | Team-Chats des Menüs und wie lange ihre Nachrichten bleiben |
| `defaultGarage` | leer | Garage eines Fahrzeugs, das aus dem Menü in die Datenbank kommt |
| `customPeds` | leer | eigene Ped-Modelle für den Ped-Spawner |
| `updateNoticeAce` | `"command"` | Spieler mit diesem ACE bekommen beim Betreten einen Hinweis, wenn es neuere Releases von te_-Resources gibt ([Updates](bridge.de.md#updates)); `command` ist das ACE der üblichen Admin-Gruppe (`add_ace group.admin command allow`), `false` = kein Hinweis |

`config.default.lua` erklärt jede Einstellung in einem Kommentar. Nur Geheimnisse wie Webhook-Adressen bleiben ConVars.
