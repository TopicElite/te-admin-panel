# IC-Menü

Das IC-Menü ist die FiveM-Resource `te_staff`: ein Werkzeug, das du direkt im Spiel öffnest. Damit
heilst du Spieler, teleportierst, sprichst Sanktionen aus oder räumst einen Bereich auf, ohne das
Spiel zu verlassen. Was du darin siehst, hängt an deinen IC-Rechten (siehe
[Rechte-Referenz](permissions.md#ic-rights)); Bereiche und Knöpfe ohne Recht werden gar nicht erst
angezeigt.

## Überblick { #overview }

### Menü öffnen { #open }

Es gibt zwei Ansichten:

| Taste | Öffnet |
|---|---|
| `F9` | das **Quick Menu**: die kleine Liste am Bildschirmrand, bedient nur mit den Pfeiltasten |
| keine Standardtaste (selbst belegen) | das **volle Panel** mit allen Bereichen; auch mit dem Befehl `/te_fullpanel` |
| `Tab` (im Quick Menu) | wechselt vom Quick Menu ins volle Panel |

Das Menü öffnet sich nur, wenn du im Spiel mit einem Charakter eingeloggt bist, dein Teamkonto im
Panel aktiv und nicht gesperrt ist und du mindestens ein IC-Recht hast. Sonst kommt die Meldung, dass
du keine Berechtigung hast.

### Tasten und Befehle { #keys }

Alle Tasten lassen sich in FiveM unter **Einstellungen → Tastenbelegung → FiveM** umlegen; dort stehen sie
unter dem Namen in der Spalte „Tastenbelegung“. Jede hat dazu einen Befehl, den du im Chat (`/befehl`) oder in
der FiveM-Konsole (`F8`, ohne `/`) eingeben kannst. Der englische Name geht immer; mit der Sprache `de` zusätzlich
der deutsche in Klammern. Die Tastenbelegung hängt am englischen Namen und bleibt bei einem Sprachwechsel erhalten:

| Befehl | Standardtaste | Tastenbelegung | Wirkung |
|---|---|---|---|
| `/te_quickmenu` (`/te_schnellmenue`) | `F9` | Quick Menu öffnen/schließen | Quick Menu auf/zu |
| `/te_fullpanel` (`/te_adminmenue`) | keine | Admin Panel (voll) öffnen/schließen | volles Panel auf/zu |
| `/te_duty_toggle` (`/te_dienst`) | keine | Admin Duty ein-/ausschalten | Dienst an/aus; wirkt erst, nachdem du das Menü einmal geöffnet hast |
| `/te_noclip_toggle` (`/te_noclip`) | keine | NoClip ein-/ausschalten | NoClip an/aus |
| `/te_noclip_exit` | `Backspace` | NoClip verlassen | beendet den NoClip, sonst ohne Wirkung |
| `/te_toggle_playerids` (`/te_spielerids`) | keine | Spieler-IDs ein-/ausschalten | Namensschilder mit Server-ID an/aus |
| `/te_stopSpectate` | `Backspace` | Spectate beenden | beendet das Zuschauen |

Die Standardtasten sind so gewählt, dass sie nicht mit FiveM selbst (`F8` öffnet die Konsole) oder verbreiteten
Skripten (`F7` esx_billing, `F1`–`F6` Job- und Radialmenüs, `F11` pma-voice) kollidieren. Das volle Panel hat bewusst keine Standardtaste:
`F10` und die Nachbartasten belegen viele Admin-Menüs (darunter esx_adminmenu); leg dir dafür bei Bedarf in den
Tasteneinstellungen eine freie Taste. Belegt ein Skript
deines Servers dieselbe Taste, öffnen beide; leg dann eine der beiden in den Tasteneinstellungen um. Eine
geänderte Standardtaste gilt nur für Spieler, die die Taste noch nie belegt hatten.


### Aufbau des Panels { #layout }

Oben links steht der Schriftzug mit deinem Rang (Name und Farbe deiner IC-Gruppe), rechts der
Duty-Schalter und **Schließen**. Darunter liegt die Arbeitsfläche, ganz unten die Leiste mit den
Bereichen. Sichtbar sind nur die Bereiche, für die du ein Recht hast:

| Bereich | Sichtbar mit |
|---|---|
| **Fahrzeuge** | `canGivevehicle` |
| **Spieler** | immer |
| **Items** | `canGiveitem` |
| **Staff Center** | immer |
| **Team Chat** | einem der drei Chat-Rechte |
| **Dev Tools** | `canShowcoords`, `canDevlaser`, `canCopyvector` oder `canCopyheading` |
| **Jobs** | `canEditjobs` |
| **Welt** | `canEditworld` |
| **Einstellungen** | immer |

Das Panel öffnet sich dort, wo du es zuletzt verlassen hast; beim ersten Mal im Staff Center. Farben,
Ecken und Hell/Dunkel übernimmt das Menü aus deinem Panel-Profil (**Design und Sprache**).

### Meldungen und Anzeigen im Spiel { #notifications }

Rückmeldungen zu einer Aktion erscheinen unten im Menü, solange Panel oder Quick Menu offen ist. Was
ohne offenes Menü kommt, zeigt das HUD des Servers als Meldung: Fehler bei
Tastenkürzeln (etwa „Du musst im Dienst sein“), Privatnachrichten, neue Team-Chat-Nachrichten,
erhaltene Items und Bundles sowie Ankündigungen.

Godmode, Supersprung und die Koordinaten stehen als kleine Anzeigen im HUD, solange sie an sind; im
HUD-Menü kannst du sie verschieben. Läuft das HUD nicht, fehlen Meldungen und Anzeigen, das Menü
selbst funktioniert weiter.

Eigene Einblendungen von `te_staff` sind die **Verwarnung** mit Begründung und Countdown, die
Tastenübersicht beim NoClip und das Datenblatt des Dev Lasers.

### Mit der Tastatur bedienen { #keyboard }

Das Panel lässt sich vollständig ohne Maus bedienen:

- `Tab` springt zum nächsten Bedienelement, `Shift` + `Tab` zurück. Das aktuelle Element hat einen
  sichtbaren Rahmen.
- `Enter` oder `Leertaste` löst aus.
- In der unteren Bereichsleiste wechseln die **Pfeiltasten** den Bereich, `Pos1` und `Ende` springen
  zum ersten bzw. letzten. Dasselbe gilt für die Reiter im Team Chat.
- `Esc` schließt zuerst einen offenen Dialog, erst danach das Panel.

### Wenn etwas nicht lädt { #loading }

Kontostände, Fahrzeuglisten, Nachrichtenverlauf, Item-Katalog und Staff Center werden erst beim
Öffnen geladen. Klappt das nicht, steht an der Stelle die Ursache und ein Knopf **Erneut versuchen**.

!!! note "Leer ist nicht dasselbe wie kaputt"
    „Keine Fahrzeuge gefunden“ oder ein leeres Inventar sind gesicherte Aussagen über den Spieler.
    Steht dort eine Fehlermeldung, weiß das Panel nichts: verlass dich dann nicht auf das, was du
    siehst, sondern lade neu.

### Deine Aktionen werden protokolliert { #recorded }

Jede Aktion im Menü, jeder Admin-Befehl, die Dev-Tools und jede Änderung im Job- und Welt-Editor werden mit Zeit,
Charakter und Ziel im Panel gespeichert und können zusätzlich in einen Discord-Kanal eures Teams gehen. Wie lange
die Einträge bleiben, legen die Administratoren fest.

## Duty (Dienst) { #duty data-rights="ic:canDuty" }

Der Duty-Status zeigt, ob du gerade im Teamdienst bist. Ob deine IC-Rechte nur im Dienst wirken,
legt deine IC-Gruppe fest (Duty-Pflicht).

### Duty ein- und ausschalten { #duty-toggle }

1. Öffne das volle Panel (`Tab` im Quick Menu, `/te_fullpanel` oder deine eigene Taste).
2. Klicke oben rechts auf den Schalter. Er zeigt **Duty an** (gefüllter Punkt, farbig abgesetzt)
   oder **Duty aus** (offener Punkt). Alternativ: Eintrag **Duty** im Quick Menu oder das eigene
   Tastenkürzel.
3. Du bekommst eine Rückmeldung. Ist die Dienstkleidung eingerichtet, wechselt dein Outfit
   automatisch; beim Ausschalten bekommst du dein vorheriges zurück. Auf den meisten Servern beendet
   das Ablegen der Dienstkleidung (anderes Outfit, Kleidungsladen) den Dienst von selbst; das legt der
   Server-Owner fest.

Was beim Einschalten zusätzlich angeht (NoClip, Godmode, Supersprung, Unsichtbar, Spieler-IDs),
legst du unter [Einstellungen](#settings) fest.

### Duty-Pflicht { #duty-required }

- In einer IC-Gruppe **mit Duty-Pflicht** wirken alle IC-Rechte nur im Dienst. Ohne Dienst gehen
  nur Team Chat, Privatnachrichten und der Duty-Schalter selbst.
- Wer die **Duty-Ausnahme** hat (`dutyExempt`), kann alle Rechte auch außer Dienst nutzen.
- Mitglieder der **FiveM-Gruppe mit allen IC-Rechten** (falls der Server-Owner eine eingestellt hat, z. B.
  `superadmin`) können jede IC-Aktion nutzen, auch außer Dienst.
- Wenn du nur spielst oder zuschaust, bleib außer Dienst.

### Was im Dienst sonst passiert { #duty-effects }

- **Unsichtbar im GPS:** Nutzt der Server das GPS-Skript mit Kanälen, sehen dich andere im Dienst und im NoClip in
  keinem GPS-Kanal, auch nicht deine Fraktion. Nach Duty aus tauchst du nach wenigen Sekunden wieder
  auf.
- **Hunger und Durst** sinken im Dienst nicht, wenn der Server das so eingestellt hat (Standard).
- **Duty-Zeit:** Deine Zeit im Dienst wird automatisch als **Duty-Modus** erfasst und erscheint in
  der Support-Aktivität. Duty an startet die Zeit, Duty aus oder Verbindungsende stoppt sie. Der
  Einreise-Dienst wird davon getrennt erfasst.

## Die Spielerliste { #player-list }

Der Bereich **Spieler** zeigt alle verbundenen Spieler: links die Liste, rechts das Datenblatt des
angeklickten Spielers. Über der Liste steht, wie viele Einträge sichtbar und wie viele online sind.

### Suchen und filtern { #search }

Das Suchfeld durchsucht Charaktername, FiveM-Name, Server-ID, Discord und License gleichzeitig. Das
Kreuz leert die Suche.

Klickst du im [Staff Center](#staff-center) einen Job an, springt das Panel in die Spielerliste und
zeigt nur dessen Spieler. Der Filter steht als Plakette über der Liste und verschwindet per Klick.

### Liste oder Kacheln { #view-mode }

Die Spielerliste gibt es als schmale **Liste** (viele Spieler auf einmal) oder als **Kacheln** (mehr
Platz je Spieler). Umgeschaltet wird in den Einstellungen unter **Anzeigemodus**.

### Was in einer Zeile steht { #row }

Welche Angaben erscheinen, stellst du in den Einstellungen ein:

| Angabe | Bedeutung |
|---|---|
| Server-ID und Name | immer; der Charaktername, auf Wunsch der FiveM-Name als zweite Zeile |
| Job / Crime Fraktion | Job und, falls vorhanden, die kriminelle Fraktion |
| Leben | Lebenspunkte in Prozent, dazu der Zustand am Boden („Am Boden“, „Bewusstlos“, „Herzstillstand“, „Tot“), sofern das Rettungsdienst-Skript des Servers ihn liefert |
| Rüstung | Schutzweste in Prozent |
| Fahrzeugstatus | Fahrzeugsymbol, hervorgehoben, solange der Spieler in einem Fahrzeug sitzt |
| Entfernung | Abstand zwischen dir und dem Spieler, siehe unten |
| Ping | immer; ein dauerhaft hoher Wert erklärt manches Ruckeln, das nach Cheat aussieht |
| Lebensbalken | schmaler Balken an der Unterkante, färbt sich bei wenig Leben um |

Leben, Rüstung, Zustand und Entfernung werden alle vier Sekunden neu geholt, solange das Panel offen
und mindestens eine dieser Angaben eingeschaltet ist.

### Entfernung zu Spielern { #distance }

In der Liste steht die Entfernung rechts in der Statuszeile, bei Kacheln oben rechts. Bis 999 Meter
in Metern, darüber in Kilometern mit einer Nachkommastelle.

- **Ohne Höhenunterschied gerechnet.** Wer ein Stockwerk über dir steht, ist zwei Meter weg, nicht
  zwanzig. Innenräume liegen im Spiel weit unter der Karte; mit Höhe stünde jemand im selben Gebäude
  sonst kilometerweit entfernt.
- **Der Wert ist ein paar Sekunden alt** (Vier-Sekunden-Takt). Für „ist der in meiner Nähe?“ reicht
  das, für eine Verfolgung nicht.
- **Bei dir selbst steht 0 m**, so findest du deine eigene Zeile.
- **Steht nichts, gibt es keinen Wert.** Das Panel erfindet dann keine Zahl.

## Spieler-Aktionen { #player-actions data-rights="ic:canRevive ic:canHeal ic:canFreeze ic:canGoto ic:canBring ic:canSpectate ic:canSetdimension ic:canTrollvisual ic:canTrollphysical ic:canTrollcontrol ic:canKill ic:canKick ic:canWarn ic:canBan ic:canArmor ic:canGastank ic:canSendpm ic:canMarkplayer ic:canClothing ic:canOpeninventory ic:canClearinventory ic:canGiveitem ic:canDeleteitem ic:canChangejob ic:canGiveped ic:canGivevehicle ic:canGivevehicledb ic:canRepairvehicle" }

Klickst du einen Spieler an, erscheint rechts sein Datenblatt: Charaktername, FiveM-Name und die
Kennungen (Server-ID, License, License2, Discord, Steam, XBL, Live), jede mit einem Knopf zum
Kopieren. Darunter liegen die Reiter **Aktionen**, **Geld**, **Fahrzeuge** und **Troll**, jeweils
nur mit dem passenden Recht.

Im Reiter **Aktionen** stehen die Kacheln nach Gruppen sortiert. Die Farbe zeigt die Wirkung: grün
gibt etwas, blau bewegt, violett verändert, ocker schränkt ein, rostrot bestraft oder nimmt weg.

!!! warning "Grundregel für Spieler-Aktionen"
    Inventar leeren, Geld ändern oder Fahrzeuge vergeben greifen direkt ins Spielgeschehen ein.
    Nutze sie nur mit eindeutigem Grund (Bug, Supportfall, Regelverstoß) und halte ihn im Zweifel im
    Team fest.

### Allgemein { #actions-general data-rights="ic:canGoto ic:canBring ic:canSpectate ic:canSetdimension ic:canMarkplayer ic:canSendpm ic:canClothing ic:canFreeze ic:canGiveped" }

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Zu Spieler** | teleportiert dich zum Spieler | `canGoto` |
| **Herbeirufen** | holt den Spieler zu dir; nur mit gutem Grund | `canBring` |
| **Zurückschicken** | bringt einen herbeigerufenen Spieler dorthin zurück, wo er vorher stand; gehört ans Ende jedes Gesprächs | `canBring` |
| **Spectate** | beobachtet den Spieler unsichtbar; siehe unten | `canSpectate` |
| **Dimension** | verschiebt den Spieler in eine andere Dimension; siehe unten | `canSetdimension` |
| **Markieren** / **Unmarkieren** | setzt einen Marker auf den Spieler, damit du ihn im Auge behältst | `canMarkplayer` |
| **Nachricht** | private Nachricht, die nur der Spieler sieht | `canSendpm` |
| **Kleidungsmenü geben** | öffnet dem Spieler sein Kleidungsmenü | `canClothing` |
| **Einfrieren** / **Lösen** | sperrt die Bewegung des Spielers bzw. gibt sie frei | `canFreeze` |
| **Ped Setzen** | durchsuchbare Übersicht aller Charaktermodelle mit Vorschau; wechselt das Aussehen des Spielers | `canGiveped` |

**Spectate:** Das Panel schließt sich, du beobachtest aus der Kameraperspektive. Läuft auf dem
Server YaCA, hörst du, was der Spieler in seiner Nähe hört, auch ein Telefonat auf Lautsprecher;
Funk und normale Telefonate nicht. Du selbst bist währenddessen stumm. Beenden mit `Rücktaste`;
verlässt der Spieler den Server, endet es von selbst.

**Dimension:** Wer in verschiedenen Dimensionen steht, sieht und hört einander nicht. Du gibst eine
Zahl von 0 bis 65535 ein, **0 ist die normale Spielwelt**. Das Eingabefenster nennt die aktuelle
Dimension, die Kachel zeigt sie, sobald sie nicht 0 ist. Fährt der Spieler ein Fahrzeug, zieht es
mit um; Mitfahrer bleiben zurück. Auch im Quick Menu unter den Spieler-Aktionen.

!!! warning "Dimension zurücksetzen"
    Niemand kommt von selbst zurück. Bis du wieder 0 einträgst (oder der Spieler neu verbindet), ist
    er für alle anderen verschwunden. Spieler in Wohnungen oder in der Charaktererstellung nicht
    verschieben: diese Skripte verwalten ihre Dimensionen selbst.

### Spieler-Status { #actions-status data-rights="ic:canRevive ic:canHeal ic:canArmor ic:canKill" }

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Wiederbeleben** | belebt einen bewusstlosen oder toten Spieler wieder, etwa nach einem Bug-Tod | `canRevive` |
| **Heilen** | stellt die Gesundheit wieder her | `canHeal` |
| **Rüstung** | gibt eine volle Schutzweste | `canArmor` |
| **Töten** | tötet den Spieler sofort; nur in Ausnahmesituationen und mit Absprache | `canKill` |

### Troll { #troll data-rights="ic:canTrollvisual ic:canTrollphysical ic:canTrollcontrol" }

Der Reiter **Troll** im Datenblatt und die Seite **Troll** im Quick Menu. Jede Gruppe hat ein eigenes
Recht:

| Gruppe | Effekte | Recht |
|---|---|---|
| **Visuell** | Bildeffekte, die nur der Spieler sieht: betrunkene Sicht, Drogentrip, Erdbeben, Blackout, Radar aus, eigene Figur weg, NPCs, die um ihn herumwuseln | `canTrollvisual` |
| **Physisch** | Ohrfeige, Stolpern, Drehen, Hochschleudern in drei Stärken (die Landung verletzt nicht); am Fahrzeug Kick, Hüpfer, Motor aus, Türen auf, Rauswerfen | `canTrollphysical` |
| **Steuerung** | Bewegung sperren oder umkehren, Lenkung umkehren, kein Sprint und Sprung, nicht schießen, Aussteigen sperren, betrunken fahren, Glatteis | `canTrollcontrol` |

- **Alles endet von selbst.** Jeder Effekt hat eine Höchstdauer. Im Reiter stoppst du einen Effekt
  einzeln mit **Stopp** oder alle mit **Alle Effekte beenden**.
- **Höchstens drei Effekte gleichzeitig** je Spieler.
- **Teammitglieder im Dienst sind geschützt.** Dich selbst kannst du zum Ausprobieren trollen.
- **Jede Aktion steht im Log**, mit Start, Stopp und Ablauf.
- Im Hauptmenü des Quick Menus schaltest du unter **Troll** mit `←` / `→` zwischen Ohrfeige und
  Fahrzeug-Kick um. Beide treffen ohne Auswahl den nächsten Spieler bzw. das Fahrzeug vor dir
  (Recht `canTrollphysical`).

### Sanktionen { #actions-sanctions data-rights="ic:canKick ic:canWarn ic:canBan" }

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Kicken** | trennt den Spieler mit Begründung vom Server; er kann sich wieder verbinden | `canKick` |
| **Verwarnen** | spricht eine Verwarnung aus; im Dialog wählst du **Verbale Verwarnung** und **Spieler informieren** | `canWarn` |
| **Bannen** | sperrt den Spieler mit Pflicht-Grund und trennt ihn sofort vom Server; mit Dauer in Minuten befristet, ohne Dauer dauerhaft | `canBan` |

- **Spieler informieren** bei einer Verwarnung: Der Spieler bekommt sie 20 Sekunden lang groß auf den
  Bildschirm gelegt, mit Begründung und deinem Namen, dazu eine Nachricht im Spiel und auf Discord.
  Ohne den Haken wird die Verwarnung nur eingetragen.
- Verwarnungen und Banns aus dem IC-Menü landen in der Akte des Spielers im Panel (siehe
  [Sanktionen](sanctions.md)).
- Beim Kick nach einem befristeten Bann nennt der Grund das Ende der Sperre (Datum und Uhrzeit in der
  Systemzeitzone) und die Restzeit. Versucht der Gesperrte, sich wieder zu verbinden, zeigt ihm das
  Verbindungsfenster eine Karte mit Grund und Restzeit; Texte von Kick und Karte stellt ein Admin unter
  [Discord-Vorlagen → Texte im Spiel](administration.md#discord-templates) ein.

- **Dauer eines Banns:** Feld leer lassen für einen dauerhaften Bann, oder Minuten eintragen
  (höchstens zehn Jahre) für einen befristeten; er steht dann als TempBan in der Akte des Spielers.

### Job und Fraktionssperre { #actions-job data-rights="ic:canChangejob" }

Die Kacheln stehen in der Gruppe **ESX**.

- **Job ändern** öffnet eine Auswahl: links den Job suchen (Bezeichnung oder interner Name), rechts
  den Rang mit Gehalt wählen, dann **Job setzen**. Die Jobs des Spielers stehen oben, markiert als
  „aktiv“. Der Job wird über das Framework gesetzt (ESX, QBCore oder Qbox).
- **Fraktionssperre setzen** sperrt den Charakter für die Fraktions-Typen (Standard Staatlich und
  Illegal) für 1 bis 365 Tage (Standard 5); Typen und Dauer sind Spielregeln von `te_jobs`. Hat er
  eine Sperre, heißt die Kachel **Fraktionssperre aufheben** und zeigt, bis wann sie läuft (UTC). Ohne
  `te_jobs` oder bei ausgeschalteten Fraktionssperren fehlt die Kachel.

### Inventar { #actions-inventory data-rights="ic:canOpeninventory ic:canClearinventory ic:canGiveitem ic:canDeleteitem" }

| Kachel | Was sie tut | Recht |
|---|---|---|
| **ox_inv Ansicht** | öffnet das echte Spielinventar des Spielers; das Panel schließt sich | `canOpeninventory` |
| **Inv. im Panel** | zeigt den Inhalt mit Bild, Bezeichnung und Anzahl im Panel; ein Klick auf einen Gegenstand entfernt ihn (mit `canDeleteitem`) | `canOpeninventory` |
| **Item geben** | Item-Auswahl mit Suche und Bildern, dann die Menge; nur für Support-Fälle | `canGiveitem` |
| **Item entfernen** | zeigt zuerst, was der Spieler besitzt; die Menge wird auf das Vorhandene begrenzt | `canDeleteitem` |
| **Inv. leeren** | entfernt alle Gegenstände; zur Bestätigung tippst du `ja` | `canClearinventory` |

**ox_inv Ansicht** erscheint nur, wenn der Server ox_inventory nutzt. Items geben, entfernen und leeren
sowie **Inv. im Panel** gehen mit ox_inventory, qb-inventory, qs-inventory und dem Inventar von ESX; Bundles brauchen
ox_inventory.

### Fahrzeuge { #actions-vehicles data-rights="ic:canGivevehicle ic:canGivevehicledb ic:canRepairvehicle ic:canGastank" }

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Temp. spawnen** | spawnt ein Fahrzeug für den Spieler, nur bis zum Neustart, nicht gespeichert | `canGivevehicle` |
| **In DB geben** | trägt dem Spieler ein Fahrzeug dauerhaft ein, es steht danach in seiner Garage | `canGivevehicledb` |
| **Reparieren** | repariert das Fahrzeug, in dem der Spieler sitzt | `canRepairvehicle` |
| **Tank füllen** | füllt den Tank des aktuellen Fahrzeugs | `canGastank` |

**In DB geben** fragt nach dem Spawnnamen, der Fahrzeugart (Auto, Boot, Flugzeug) und der Garage.
Anzeigename und Kennzeichen sind freiwillig; leer vergibt der Server selbst, ein eingegebenes
Kennzeichen, das es schon gibt, wird gemeldet statt ersetzt. Mit Garagen-Skript werden nur
öffentliche Garagen angeboten, die zur Fahrzeugart passen; ohne Auswahl landet es in der
Standardgarage. Ohne Garagen-Skript gibt es ein freies Feld, das die Garagennamen vorschlägt, die
in der Datenbank schon vorkommen; leer bleibt es bei der Standardgarage des Frameworks.

## Geld { #money data-rights="ic:canChangemoney" }

Der Reiter **Geld** zeigt drei Konten: **Cash**, **Bank** und **Black Money**, jeweils mit aktuellem
Stand und einem Feld für den Betrag. Je Konto gibt es **+ Hinzufügen**, **- Entfernen** und
**= Setzen**. „Setzen“ ersetzt den Kontostand durch den Betrag, es rechnet nicht dazu. Steht statt
einer Zahl ein Strich, konnte der Stand nicht gelesen werden. **Black Money** erscheint nur, wenn das
Framework dieses Konto kennt (ESX; QBCore und Qbox nicht).

!!! warning "Geld ist rückverfolgbar"
    Jede Änderung wird protokolliert. Ändere Geld nur nach einem Supportfall und halte den Grund im
    Ticket fest.

## Fahrzeuge des Spielers { #player-vehicles data-rights="ic:canGivevehicle ic:canGivevehicledb ic:canStorevehicle ic:canDeletevehicledb" }

Der Reiter **Fahrzeuge** listet alle Fahrzeuge des Charakters mit Kennzeichen, Modell und Standort;
das Suchfeld filtert nach Kennzeichen oder Modell. Der Standort ist **Eingeparkt**, **Abgeschleppt**
oder der Ort, an dem das Fahrzeug zuletzt war (sonst **Ausgeparkt**).

| Knopf | Was er tut | Recht |
|---|---|---|
| **Einparken** | parkt das Fahrzeug zurück in die Garage; nur bei Fahrzeugen, die nicht eingeparkt sind | `canStorevehicle` |
| **Wegpunkt** | setzt dir einen Wegpunkt auf die letzte bekannte Position; nur bei ausgeparkten Fahrzeugen | — |
| **Teleport** | bringt dich direkt zum ausgeparkten Fahrzeug | `canVehicleteleport` |
| **Löschen** | löscht das Fahrzeug dauerhaft aus der Datenbank und entfernt es aus der Welt; du bestätigst, indem du das Kennzeichen eintippst | `canDeletevehicledb` |

## Items vergeben { #items data-rights="ic:canGiveitem" }

Der Bereich **Items** vergibt mehrere Items auf einmal, auch an viele Spieler.

1. Links Items aus dem Katalog anklicken (Suche über Bezeichnung und Namen). Ein zweiter Klick nimmt
   ein Item wieder heraus. Je Item gibst du eine Menge an, höchstens 20 verschiedene Items.
2. **Empfänger** wählen: **Ich selbst**, **Ausgewählte Spieler**, **Alle Spieler** (nur nach
   getippter Bestätigung `ja`) oder **Im Umkreis** (1 bis 300 m um dich, nur in deiner Dimension, du
   selbst zählst nicht mit).
3. **Modus** wählen: **Einzeln** legt jedes Item ins Inventar, **Als Bundle** gibt jedem Empfänger
   ein einziges Bundle-Item, das er selbst öffnet.
4. Starten. Je Empfänger erscheint eine Zeile mit dem Ergebnis, etwa offline, kein Platz oder zu
   schwer; danach eine Zusammenfassung.

Der Empfänger bekommt eine Meldung. Jeder Vorgang steht im Log. Meldet sich eine laufende Vergabe
nicht mehr, nicht einfach neu starten: ein Teil kann schon vergeben sein.

## Fahrzeuge (Vehicle Spawner) { #vehicle-spawner data-rights="ic:canGivevehicle" }

Im Bereich **Fahrzeuge** spawnst du dir selbst ein Fahrzeug. Links stehen Kategorien und Liste,
rechts die Aktionen für das Fahrzeug, in dem du sitzt.

### Fahrzeug finden und spawnen { #spawn }

- Über der Liste liegen die Kategorien. **Alle** hebt die Einschränkung auf, **Import** zeigt die
  Fahrzeuge, die nicht aus dem Grundspiel stammen.
- Das Suchfeld filtert nach Modellnamen.
- Der Stern an jeder Zeile merkt ein Fahrzeug als Favorit; die Stern-Kategorie zeigt genau diese.
  Favoriten bleiben nach einem Neustart erhalten.
- Ein Klick wählt das Fahrzeug, der breite Knopf unten spawnt es. Steht dort **Fahrzeug auswählen**,
  ist noch keins gewählt.
- Sitzt du beim Spawnen in einem Fahrzeug, wird es ersetzt. Stehst du zu Fuß daneben, bleibt es
  stehen.

### Aktionen am eigenen Fahrzeug { #own-vehicle }

| Karte | Was sie tut |
|---|---|
| **Farbe ändern** | Primär- und Sekundärfarbe über Farbfelder oder Vorgaben, dann **Anwenden** |
| **Full Tunen** | setzt alle Upgrades auf die höchste Stufe |
| **Reparieren** | behebt alle Schäden (braucht zusätzlich `canRepairvehicle`) |
| **Tank füllen** | füllt auf 100 % (braucht zusätzlich `canGastank`) |
| **Fahrzeug löschen** | entfernt das Fahrzeug aus der Welt, auch ein Garagenfahrzeug, ohne dass es dem Besitzer verloren geht (braucht zusätzlich `canDeletevehicle`) |

!!! warning "Gespawnte Fahrzeuge gehören niemandem"
    Sie sind zum Testen da und verschwinden spätestens beim Neustart. Lass sie nicht in der Stadt
    stehen, sondern räum sie mit **Fahrzeug löschen** weg.

## Staff Center { #staff-center }

Die Übersichtsseite. Oben drei Zahlen: **Spieler online**, **Admins online** und **Im Duty**.
**Aktualisieren** holt alles neu.

### Fraktionen & Firmen { #staff-center-jobs }

Alle Jobs aus dem Job-Skript, getrennt nach **Staat**, **Firmen** und **Crime**, je Job die Zahl der
Spieler online; besetzte Jobs stehen oben. Neue oder umbenannte Jobs erscheinen von selbst. Ein Klick
auf einen Job filtert die Spielerliste auf seine Spieler. Hat der Server kein Job-Skript, stehen hier
alle Jobs des Frameworks in einer Gruppe **Jobs**. Läuft das Job-Skript, liefert aber nichts, steht hier
ein Hinweis.

### Server-Aktionen { #server-actions data-rights="ic:canAnnouncement ic:canKickall ic:canCleararea ic:canClearvehicles ic:canReviveall ic:canHealall ic:canArmorall ic:canGastankall" }

Diese Aktionen wirken auf den ganzen Server oder auf alles in einem Umkreis um dich.

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Ankündigung** | blendet allen Spielern eine Nachricht ein; Anzeigedauer 5 bis 30 Sekunden | `canAnnouncement` |
| **Job-Ankündigung** | dieselbe Einblendung, nur für einen Job | `canAnnouncement` |
| **Alle wiederbeleben** / **Im Umkreis wiederbeleben** | belebt alle bewusstlosen Spieler wieder, auf dem Server bzw. im angegebenen Umkreis | `canReviveall` |
| **Alle heilen** / **Im Umkreis heilen** | heilt alle Spieler bzw. im Umkreis | `canHealall` |
| **Rüstung (alle)** / **Rüstung im Umkreis** | volle Schutzweste für alle bzw. im Umkreis | `canArmorall` |
| **Alle Tanks füllen** | füllt den Tank aller Fahrzeuge | `canGastankall` |
| **Bereich leeren** | entfernt herumliegende Objekte um dich, Radius 5 bis 50 m | `canCleararea` |
| **Fahrzeuge weg** | entfernt herrenlose Fahrzeuge um dich, Radius 5 bis 50 m | `canClearvehicles` |
| **Alle kicken** | trennt alle Spieler vom Server | `canKickall` |

!!! tip "Erst Area, dann alle"
    Nach einem Massencrash an einer Kreuzung reicht fast immer die Area-Variante. Wer serverweit
    heilt, greift auch in Situationen ein, von denen er nichts weiß.

!!! danger "Alle kicken"
    Trennt sofort alle Spieler. Das Panel verlangt deshalb, dass du `kickall` von Hand eintippst, und
    fragt danach nach einem Grund. Nur in echten Notfällen oder nach ausdrücklicher Absprache.

### Online-Admins { #online-admins }

Ganz unten stehen alle Admins, die online sind, mit Rang und der Marke **DUTY** oder **OFF**. So
siehst du vor jeder größeren Aktion, wer noch da ist.

## Team Chat { #team-chat data-rights="ic:canHighTeamChat ic:canTeamChat ic:canGuideChat" }

Der interne Textkanal im Spiel. Je nach Recht siehst du einen Reiter je Chat. Standard sind drei:
**High Team Chat** (`canHighTeamChat`), **Team Chat** (`canTeamChat`) und **Guide Chat** (`canGuideChat`);
der Server-Owner kann sie umbenennen, abschalten oder Chats ergänzen, die sich eines dieser Rechte teilen.
Jeder Chat hat auch einen Befehl (Standard `/htc`, `/tmc`, `/gdc` und dahinter der Text); diese Namen legt der Owner fest,
es gibt sie deshalb nur in dieser einen Schreibweise. Wie lange
Nachrichten gespeichert werden, steht über den Nachrichten (Standard 7 Tage). Der Team Chat geht auch
außer Dienst.

- Eine Nachricht fasst bis zu 500 Zeichen.
- `@` und ein Name schlagen passende Spieler vor und fügen sie als Erwähnung ein. Ein Klick auf eine
  Erwähnung im Chat führt zu diesem Spieler in der Spielerliste.
- Der Pfeil an einer Nachricht antwortet darauf; über dem Eingabefeld steht dann, worauf du dich
  beziehst. Das Kreuz verwirft die Antwort.
- Das Eingabefeld wird erst geleert, wenn der Versand bestätigt ist. Geht etwas schief, bleibt dein
  Text stehen und **Erneut senden** bietet den zweiten Versuch an.

Ob dich eine neue Nachricht bei geschlossenem Panel meldet, stellst du in den
[Einstellungen](#settings) ein.

## Dev Tools { #dev-tools data-rights="ic:canShowcoords ic:canDevlaser ic:canCopyvector ic:canCopyheading" }

Werkzeuge zum Vermessen der Karte, zum Aufspüren von Objekten und für technische Untersuchungen.
Schaltbare Kacheln tragen ihren Zustand als **(AN)** oder **(AUS)**.

| Kachel | Was sie tut | Recht |
|---|---|---|
| **Koordinaten** | zeigt deine Position (X, Y, Z, Blickrichtung) dauerhaft im HUD | `canShowcoords` |
| **Dev Laser** | Datenblatt zum angepeilten Objekt: Typ, Modell, IDs, Besitzer, Zustand, Position, Ausrichtung, Geschwindigkeit | `canDevlaser` |
| **Vector3 kopieren** | legt deine Position als `vector3(x, y, z)` in die Zwischenablage | `canCopyvector` |
| **Vector4 kopieren** | dasselbe mit Blickrichtung, `vector4(x, y, z, hdg)` | `canCopyvector` |
| **Heading kopieren** | kopiert nur die Blickrichtung | `canCopyheading` |
| **Prop Editor** | richtet ein Objekt an einem Körperpunkt aus, siehe unten | `canDevlaser` |

Tasten beim Dev Laser: `G` kopiert die Koordinaten des angepeilten Objekts, `H` löscht es, `L`
schickt die Angaben in einen Discord-Kanal, sofern der Betreiber das eingerichtet hat. Die Meldung
„kopiert“ erscheint nur, wenn der Text wirklich in der Zwischenablage liegt, sonst „Kopieren
fehlgeschlagen“.

!!! note "Leistung"
    Dauerhafte Einblendungen und der Laser sind nur für dich sichtbar, kosten aber Aufmerksamkeit und
    Leistung. Schalte sie ab, sobald du sie nicht mehr brauchst.

### Prop Editor { #prop-editor data-rights="ic:canDevlaser" }

Der Prop Editor hängt ein Objekt an einen Körperpunkt (Bone) deines Charakters; du verschiebst und
drehst es, bis es sitzt. Unten im Fenster steht der fertige Ausdruck zum Übernehmen. Die Marke oben
rechts zeigt die Betriebsart:

- **NUDGE**: Du schiebst mit der Tastatur, das Spiel bleibt bedienbar.
- **EINGABE**: Du tippst Werte direkt ein und wählst Modell, Körperpunkt und Schrittweite. `Pos1`
  schaltet um, **Fertig** bringt dich zurück.

| Taste (NUDGE) | Wirkung |
|---|---|
| `W` `A` `S` `D` | verschieben in der Ebene |
| `Q` / `E` | verschieben in der Höhe |
| `Leertaste` | zwischen Verschieben und Drehen wechseln |
| Mausrad | Schrittweite ändern |
| `Shift` / `Alt` | Schritt gröber bzw. feiner |
| `Bild ↑` / `Bild ↓` | Körperpunkt wechseln |
| `Einfg` | Werte kopieren |
| `Entf` | zurücksetzen |
| `Ende` | beenden |

## Quick Menu { #quick-menu }

Die kleine Liste, die du mit `F9` öffnest: für den schnellen Griff zwischendurch, ohne Maus und ohne
Fenster über dem halben Bildschirm.

### Bedienung { #quick-menu-keys }

- `↑` / `↓` wählen den Eintrag.
- `←` / `→` blättern durch die Optionen eines Eintrags (etwa NoClip / Godmode / Supersprung /
  Unsichtbar).
- `Enter` löst aus, `Rücktaste` geht eine Ebene zurück und schließt zuletzt das Menü.
- `Tab` wechselt ins volle Panel.

Über der Liste steht, wo du gerade bist. Hast du unter **Spieler** jemanden ausgewählt, steht sein
Name mit im Kopf, damit du weißt, wen eine Aktion trifft.

### Was im Quick Menu steht { #quick-menu-items }

Jeder Eintrag erscheint nur mit dem passenden Recht.

| Eintrag | Optionen | Recht |
|---|---|---|
| **Spielermodus** | NoClip, Godmode, Supersprung, Unsichtbar; der aktive ist hervorgehoben | `canNoclip`, `canGodmode`, `canSuperjump`, `canInvisible` |
| **Teleport** | Wegpunkt, Koordinaten, Zurück (zur vorherigen Position); Kopieren der Position | `canTeleport`; Kopieren `canCopyvector` |
| **Fahrzeug** | Spawn, Reparieren, Löschen | `canGivevehicle`, `canRepairvehicle`, `canDeletevehicle` |
| **Heilen** | Heilen oder Wiederbeleben, für dich selbst | `canHeal`, `canRevive` |
| **Spieler IDs** | Namensschilder über den Köpfen der Spieler in deiner Nähe; was darin steht, legst du in den Einstellungen fest | `canPlayerids` |
| **Duty** | Dienst an/aus mit AN/AUS-Marke | `canDuty` |
| **Item geben (selbst)** | Item-Auswahl, das Item landet in deinem Inventar | `canGiveitem` |
| **Troll** | Ohrfeige oder Fahrzeug-Kick ohne Auswahl | `canTrollphysical` |
| **Ankündigung senden** | Nachricht an alle Spieler | `canAnnouncement` |
| **Server Tools** | Objekte im Umkreis von 10 oder 50 m entfernen | `canCleararea` |
| **Dev Tools** | Vector3/Vector4/Heading kopieren, Koordinatenanzeige, Dev Laser, Prop Editor | die Dev-Rechte |
| **Spieler** | Liste aller Online-Spieler; nach der Auswahl Wiederbeleben, Heilen, Einfrieren, Lösen, Zu Spieler TP, Spieler holen, Spectate, Dimension, Töten, Kick, Bannen und Troll | je Aktion ihr Recht |

!!! tip "Quick Menu verschieben"
    Steht das Menü im Weg, klickst du in den Einstellungen bei **Quick Menu Position** auf
    **Position anpassen** und ziehst es am Kopf an eine andere Stelle. Die Position bleibt
    gespeichert.

## Jobs (Jobscreator) { #jobs data-rights="ic:canEditjobs" }

Freigeschaltet über das IC-Recht **Jobscreator** (Rechte-Ansicht: Dev Tools → Editoren). Im Reiter
**Jobs** kannst du fast alles, was das Panel unter **FiveM-Konfiguration → Jobs** kann (siehe
[Jobs und Welt](jobs-world.md#jobs)); Jobs löschen, Flotte und Garagen gibt es nur im Panel. Alles
wirkt sofort.

Links wählst du den Job (oder **+ Neuer Job**), rechts wechselst du zwischen **Ränge**,
**Standorte** und **Einstellungen**.

- **Neuer Job:** Der interne Name wird beim Tippen klein geschrieben (nur `a–z`, `0–9` und `_`, später
  nicht änderbar); darunter siehst du Firmenkonto, Lager und Society-Konto. Ein alter Job mit
  Großbuchstaben im Namen ist markiert; reparieren lässt er sich nur im Panel („Namen reparieren“).
- **Ränge:** Oben Überblick (Mitglieder, Ränge, Boss-Ränge, Standorte, Typ) und Stammdaten. In der
  Rangtabelle ziehst du am Griff ⠿ oder nimmst ↑/↓; beim Speichern bekommen alle Spieler live ihre
  neue Rangnummer. Boss-Recht per Häkchen je Rang; Ränge mit Mitgliedern lassen sich nicht entfernen. Zu den
  Mitgliedern zählen auch Spieler, die gerade online im Job sind.
- **Nicht im Dienst:** Verlangt deine IC-Gruppe Dienst, zeigt der Reiter, dass du nicht im Dienst bist. Schalte den
  Dienst ein (Schalter oben rechts), dann lädt der Reiter von selbst. Die Reiter **Welt** und **Items** verhalten sich
  genauso.
- **Einstellungen:** Typ, Reichweite des Bossmenüs, Gangwar, halber Gehaltsscheck, GPS, Blips
  (Symbol und Farbe mit Vorschau, Position mit **Hier**), Logo und Menükarte mit bis zu 10 Seiten
  (**+ Seite**, ↑/↓ zum Umsortieren, ✕ zum Entfernen; Seite 1 erscheint zuerst).

Im Reiter **Standorte**:

1. **Punkte im Spiel:** Bossmenü, Dienst, Klingel und Menükarte mit **Hier setzen** an deine Position
   legen, mit **Hin** dorthin springen.
2. **Standorte:** Lager, Umkleiden und Kassen. **Bearbeiten** lädt einen Standort ins Formular
   (Bezeichnung, Radius, Mindestrang, Slots, Gewicht, privat, Kühlschrank, Kassenanteil).
   **Speichern** behält die Position, **Speichern + hierher** setzt ihn zu dir, **Hierher** verschiebt
   ihn direkt, **Löschen** entfernt ihn (ein Lagerinhalt bleibt erhalten). **Hin** bringt dich zum
   Standort, auch aus dem NoClip oder im Fahrzeug.
3. **Neuer Standort:** Art wählen, Bezeichnung, Radius und Mindestrang eintragen, bei Lagern Slots,
   Gewicht, „privat“ und „Kühlschrank“, dann **Hier anlegen**.

!!! tip "Marker zeigen"
    **Marker zeigen** blendet alle Punkte des Jobs im Spiel ein, auch bei geschlossenem Menü. So
    siehst du beim Setzen, was schon da ist. Nach zehn Minuten ohne offenes Menü gehen sie von selbst aus. Spieler bedienen Lager und Umkleide über das Target-Skript
    des Servers (z. B. `ox_target`), ohne Target-Skript mit `E`. Radius bzw. Reichweite legen fest,
    aus welcher Entfernung die Option erscheint.

## Welt { #world data-rights="ic:canEditworld" }

Freigeschaltet über das IC-Recht **Welt** (Dev Tools → Editoren). Im Reiter **Welt** pflegst du
**Blips**, **NPCs** und **Fahrstühle**, dasselbe wie im Panel unter **FiveM-Konfiguration → Welt** (siehe
[Jobs und Welt](jobs-world.md#world)); löschen geht nur dort. Nach **Speichern** wirkt alles sofort
bei allen Spielern.

1. Oben links den Bereich wählen, dann einen Eintrag anklicken oder **+ Neuer Blip** / **+ Neuer
   NPC** / **+ Neuer Fahrstuhl**.
2. **Hier setzen** übernimmt deine Position, bei NPCs auch deine Blickrichtung. **Hin** teleportiert
   dich zum Eintrag, auch aus dem NoClip oder im Fahrzeug.
3. **Fahrstühle:** Stell dich an jede Stelle, an der man rufen und ankommen soll, und nimm **+ Etage
   hier** bzw. bei einer bestehenden Etage **Hier setzen**. Ein Fahrstuhl braucht mindestens zwei
   Etagen. Unter **Optionen** je Etage stehen Beschreibung, **Nur für Jobs (Job:Rang)** (leer =
   jeder) und **Nur Ankunft**. Der Schalter **Durchgang** macht aus genau zwei Punkten einen Sprung
   ohne Menü. Spieler bedienen Fahrstühle über das Target-Skript des Servers (z. B. `ox_target`), ohne
   Target-Skript mit `E`.
4. **An einer anderen Stelle:** Das Menü hält die Maus, mit offenem Menü läufst du nicht. **Menü
   schließen und hingehen** schließt es und behält das Formular; geh zur nächsten Etage (oder zur
   neuen Stelle eines NPCs oder Blips) und öffne das Menü wieder. Es öffnet sich auf **Welt** mit dem
   Formular, wie du es verlassen hast; dann **+ Etage hier** bzw. **Hier setzen** und **Speichern**.
   Vor dem Speichern ist nichts angelegt. Auch der Reiter **Jobs** kommt nach dem Schließen wieder.

!!! warning "NPCs anderer Systeme"
    Manche NPCs gehören zu anderen Skripten (z. B. Shops, die über `ox_target` am NPC hängen). Wer so
    einen NPC verschiebt, verschiebt nur die Figur; die Interaktion bleibt, wo sie war.

## Einstellungen { #settings }

Die Einstellungsseite ist nach Gruppen sortiert, je Einstellung eine Zeile mit dem Bedienelement
rechts. Alle Einstellungen gelten nur für dich, wirken sofort und bleiben nach einem Neustart des
Spiels erhalten.

| Gruppe | Einstellungen |
|---|---|
| **Spielerliste** | FiveM-Name, Job / Crime Fraktion, Leben, Rüstung, Entfernung, Fahrzeugstatus; dazu der **Anzeigemodus** (Liste oder Kacheln) |
| **Spieler-Tags** | was in den Namensschildern über den Köpfen steht, solange die Spieler-IDs an sind: Char-Name, FiveM-Name, Job / Crime Fraktion, Leben, Rüstung. Zusatzangaben erscheinen nur bei Spielern in der Nähe |
| **NoClip** | **Tasten-Einblendung** (Übersicht der Steuerung), **Tempo-Einblendung** (neues Tempo kurz als HUD-Meldung beim Mausrad), **Starttempo** von 0,25- bis 10-fach; im Flug änderst du das Tempo mit dem Mausrad. Verlassen: `Backspace`, `/te_noclip_toggle` oder Quick Menu → **Spielermodus** (siehe [Tasten und Befehle](#keys)) |
| **Darstellung** | **Skalierung** von IC-Menü und Quick Menu (70 bis 130 %), **Quick Menu Position** |
| **Beim Duty-Start** | was beim Dienstantritt automatisch angeht: NoClip, Godmode, Supersprung, Unsichtbar, Spieler-IDs |
| **Team Chat** | **Benachrichtigung bei neuer Nachricht**, während das Panel zu ist (nur mit einem Chat-Recht) |

NoClip steuerst du mit `W` `A` `S` `D`, `Q` (hoch) und `E` (runter); `Shift` macht schneller, `Alt`
langsamer, das Mausrad ändert das Tempo.

!!! tip "Weniger ist übersichtlicher"
    Alles gleichzeitig einzuschalten macht die Spielerliste voll und schwer lesbar. Lass an, was du
    tatsächlich benutzt.
