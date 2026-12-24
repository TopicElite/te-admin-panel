# Jobs und Welt

Mit dem Panel kommen zwei Spiel-Resources: **te_jobs** (Jobscreator) und **te_world** (Karten-Blips, NPCs, Fahrstühle,
Bevölkerung). Sie gehören zu den Panel-Modulen **Jobs** und **Welt** und sprechen das Framework nur über
[te_bridge](bridge.md) an, laufen also auf ESX, QBCore und Qbox. Ohne sie zeigen die beiden Module einen Hinweis statt
Daten; Job-Listen an anderen Stellen des Panels kommen weiter aus der Game-Datenbank
([Game-Datenbank-Zuordnung](game-database.md)).

## Einbau

`te_jobs-<version>.zip` und `te_world-<version>.zip` aus dem Release (vor dem ersten Release: die Ordner
`te_jobs/` und `te_world/` des Repositorys) neben `te_bridge` entpacken, genauso wie
[te_bridge](bridge.de.md#te_bridge-beschaffen), und nach ihm starten:

```cfg
ensure oxmysql
ensure ox_lib
ensure ox_target      # optional: jedes Target-Skript, das te_bridge kennt (ox_target, qb-target), sonst Hinweis + E
ensure ox_inventory   # optional: Lager brauchen ein Inventar mit Lagern (ox_inventory, qb-inventory, qs-inventory)
ensure te_bridge
ensure te_jobs        # bevor Spieler joinen können
ensure te_world
```

Beide legen ihre Tabellen beim ersten Start an. Einstellungen: Zeilen aus `config.default.lua` in eine `config.lua`
daneben kopieren (nur Abweichungen, gelesen über te_bridge wie bei te_staff). Danach die Module unter
**Einstellungen → Module** einschalten und die Rechte vergeben (`canViewJobs`, `canManageJobs`, `canViewWorld`,
`canManageWorld`, `canManagePopulation`).

| Einstellung | Resource | Standard | Bedeutung |
|---|---|---|---|
| `locale` | beide | `"en"` | Sprache der Texte im Spiel (`en`, `de`) |
| `defaultJob` | te_jobs | `"unemployed"` | Job, auf den ein Charakter zurückfällt (Fraktionssperre, Job entzogen); lässt sich nie löschen. *Panel* |
| `protectedJobs` | te_jobs | `{ "unemployed" }` | weitere Jobs, die sich nicht löschen lassen |
| `factionBanTypes` | te_jobs | `{ "state", "crime" }` | Job-Typen, von denen eine Fraktionssperre fernhält. *Panel* |
| `admin.staffRight` | te_jobs | `false` | Recht von te_staff, das den ganzen Editor öffnet, solange te_staff läuft, zusätzlich zur ACE, über die Leiste von te_staff oder `/teadmin` (der Befehl `/jobadmin` braucht die ACE, siehe unten) |
| `admin.staffEditRight` | te_jobs | `"editjobs"` | Recht von te_staff, das ihn nur zum Bearbeiten von Jobs öffnet |
| `factionBan.enabled` | te_jobs | `true` | `false` = gar keine Fraktionssperren (siehe unten). *Panel* |
| `factionBan.maxDays` | te_jobs | `365` | längste Sperre in Tagen (1–3650). *Panel* |
| `factionBan.defaultDays` | te_jobs | `5` | vorgeschlagene Dauer beim Setzen einer Sperre. *Panel* |
| `factionBan.dismissOnSet` | te_jobs | `false` | `true` = eine neue Sperre nimmt auch einen Fraktionsjob, den der Charakter gerade hat. *Panel* |
| `stash.slots`, `stash.maxWeight` | te_jobs | `50` / `100000` | Größe eines neuen Lagers (Plätze 1–500, Gramm 1000–1000000000); bestehende Lager behalten ihre. *Panel* |
| `markerDistance` | beide | `15.0` / `12.0` | Abstand der Marker (Lager, Umkleiden, Fahrstuhl-Halte) |
| `markerColour` | beide | `{ 0, 182, 0, 160 }` / `{ 0, 182, 0, 140 }` | Farbe dieser Marker: Rot, Grün, Blau, Deckkraft |
| `npcSpawnDistance` | te_world | `120.0` | NPCs entstehen nur innerhalb dieses Abstands |
| `commands` | beide | `{}` | eigene Namen der Chat-Befehle |
| `staffRight` | te_world | `false` | ein weiteres te_staff-Recht, das den Editor im Spiel öffnet (siehe unten) |
| `elevatorRide.baseMs`, `.perFloorMs`, `.passageMs` | te_world | `300` / `500` / `150` | wie lange der Bildschirm bei einer Fahrt schwarz bleibt: Grundzeit + je Etage, Durchgang eigen |
| `population.enabled` | te_world | `false` | `true` = te_world regelt die Bevölkerung (siehe unten); `false` = Fußgänger, Verkehr und KI-Dienste bleiben unberührt. *Panel* (Welt), im Spiel `/worldpopulation` |

Mit *Panel* markierte Einstellungen sind **Spielregeln**: Owner und Admins ändern sie, ohne die Datei anzufassen —
te_jobs unter **FiveM-Konfiguration → Jobs** (Karte „Spielregeln“) oder im Spiel mit `/jobadmin`, te_world unter **FiveM-Konfiguration → Welt → Bevölkerung**
(Karte „Steuerung“). Die Resources halten sie in den Tabellen `te_jobs_settings` / `te_world_settings` (Wert der Datei
und Wert des Panels); ein im Panel gesetzter Wert gewinnt und kommt binnen weniger Sekunden auf dem laufenden Server an.
„Werte aus config.lua übernehmen“ nimmt die Panel-Werte von te_jobs wieder zurück.

## te_jobs

### Job-Editor im Spiel { #jobadmin }

`/jobadmin` (mit `locale = "de"` auch `/jobverwaltung`) kann im Spiel, was die Seite **Jobs** im Panel kann; te_jobs
läuft damit ohne Panel und ohne te_staff. Die ACE `command.jobadmin` öffnet ihn:

```cfg
add_ace group.admin command.jobadmin allow
```

`/teadmin` von te_bridge listet ihn ebenfalls, und solange te_staff läuft, zeigt der Punkt **Jobs** seiner unteren
Leiste denselben Editor im Fenster von te_staff (ein Punkt, egal welche der beiden Stufen unten du hast). Standorte setzt du dort, wo du stehst, oder per Koordinaten; die Eingaben bleiben, wenn du das
Fenster schließt, du kannst also zwischendurch hingehen. Der Reiter **Fraktionssperren** setzt und hebt Sperren auf, auch
für Charaktere, die offline sind.

Solange te_staff läuft, lassen zwei Einstellungen eins seiner Rechte zusätzlich zur ACE zählen. `admin.staffEditRight`
(Standard `"editjobs"`, das IC-Recht **Jobscreator**) erlaubt Jobs, Ränge, Standorte und die Einstellungen eines Jobs.
`admin.staffRight` (Standard `false`) erlaubt alles, also auch Jobs löschen, Spielregeln und Fraktionssperren. Die
Dienst-Regeln von te_staff gelten. `false` = keins, `"*"` = die Gruppe mit allen IC-Rechten.

| Nur im Panel | Warum |
|---|---|
| lehnt das Löschen ab, wenn eine Fraktion den Job nutzt | Fraktionen stehen nur in der Datenbank des Panels |
| SQL-Backup vor dem Löschen eines Jobs | das Panel schreibt es; im Spiel tippst du stattdessen den Namen des Jobs ein, und das Löschen ist endgültig |
| Flotte, Fraktionsgaragen und andere Karten weiterer Module | sie gehören zu diesen Modulen |

### Jobs, Standorte, Fraktionssperren

**Jobs und Ränge.** Ein im Panel oder im Spiel gespeicherter Job wird von te_jobs *verwaltet*: te_jobs hält ihn in
`te_jobs`/`te_jobs_grades` und schreibt ihn über te_bridge ins Framework — ESX-Tabellen `jobs`/`job_grades` (danach
`ESX.RefreshJobs()`), auf QBCore `AddJob`/`UpdateJob`, auf Qbox `CreateJobs`. QBCore und Qbox vergessen zur Laufzeit
angelegte Jobs, wenn der Core neu startet; te_jobs schreibt deshalb jeden verwalteten Job bei seinem eigenen Start
erneut. Also vor dem ersten Spieler starten. Jobs, die nur das Framework kennt (SQL auf ESX, `shared/jobs.lua` auf
QBCore/Qbox), spiegelt te_jobs bei jedem Start in die Tabellen, damit das Panel sie listet; einmal gespeichert, sind
sie verwaltet.

- Namen: `a-z`, `0-9` und `_`. Rangnamen ebenso, außer Namen, die es schon gibt.
- Umsortierte Ränge nummerieren die Mitglieder im selben Schritt um, online und in der Datenbank (ESX `users`, QBCore
  `players.job`, Qbox auch `player_groups`); die Mindestränge der Standorte ziehen mit. Ein Rang mit Mitgliedern lässt
  sich nicht entfernen, ein Job, den jemand hat, nicht löschen.
- **Mitglieder** zählen jeden Charakter mit dem Job als aktivem Job. Spieler online zählen mit ihrem Live-Job (ESX und
  QBCore speichern ihn verzögert), die Datenbank nur für die übrigen, so zählt niemand doppelt. Ohne Spielserver zählt
  das Panel nur die Datenbank und sagt das über der Liste.
- **Typ**: legal, staatlich oder illegal. QBCore/Qbox bekommen „staatlich“ als Job-Typ `leo`. **Boss-Ränge** werden
  dort `isboss`.

**Standorte.** *Lager* (braucht über te_bridge ein Inventar mit Lagern: ox_inventory, qb-inventory oder qs-inventory; ohne bleibt der
Standort und das Panel zeigt ihn als nicht verfügbar): beginnt mit der Größe aus `stash.slots`/`stash.maxWeight`; geteilt oder persönlich, für den Job ab einem Mindestrang oder für alle;
„Kühlschrank“ hält den Verfall von Items mit `degrade` an, solange sie darin liegen. Der Lagername steht ab dem Anlegen
fest. *Umkleide*: öffnet das reine Kleidungsmenü des in te_bridge eingerichteten Kleidungsskripts (`integrations.clothing`,
Export `openOutfitMenu`): bei esx_skin nur die Kleidungsteile (kein Geschlecht, Gesicht, Haare, Hautton), bei qb-clothing die gespeicherten Outfits.
Ein Spieler sieht die Standorte seines aktuellen Jobs ab dem Mindestrang und, egal mit welchem Job, jedes Lager für alle, über das Target-Skript, das te_bridge nutzt
(Bereich `target`; ohne eines ein Hinweistext mit E). Ein Lager öffnet nur an seinem Standort: der Server prüft Ort, Job
und Rang (bei einem Lager für alle nur den Ort) und dass der Spieler weder am Boden noch gefesselt ist. Ein anderes Skript
oder ein Inventar-Menü öffnet es nicht vom Client aus über seinen Namen; qb-inventory 1.x, lj-inventory, ps-inventory und
qs-inventory halten das nicht ganz ein ([`serverOnly`](bridge-api.de.md#inventar)).

**Fraktionssperre.** Auf der Charakter-Seite, in `/jobadmin` oder in te_staff, 1 bis `factionBan.maxDays` Tage (Vorschlag
`factionBan.defaultDays`), gespeichert in UTC. Bekommt ein gesperrter Charakter einen Job eines Typs aus
`factionBanTypes`, setzt te_jobs ihn auf `defaultJob` zurück. Mit `factionBan.dismissOnSet` verliert er auch einen
Fraktionsjob, den er schon hat (online sofort, sonst beim nächsten Login). Mit `factionBan.enabled = false` gibt es
keine Fraktionssperren: nichts wird durchgesetzt, `/factionban` sagt nur das, Panel und te_staff blenden die Sperre aus;
gespeicherte Sperren bleiben und gelten wieder, sobald sie an sind. `/factionban` (mit `locale = "de"` auch
`/fraktionssperre`; der englische Name geht immer) zeigt einem Spieler die eigene Sperre.

**Exports** (Server): `GetJobList`, `GetJob`, `GetJobType`, `IsBoss`, `SaveJob`, `SaveJobSettings`, `DeleteJob`,
`GetPoints`, `UpsertPoint`, `DeletePoint`, `GetFactionBan`, `SetFactionBan`, `RemoveFactionBan`, `GetSettings`
(Spielregeln: `defaultJob`, `stash = { slots, maxWeight }`, `factionBan = { enabled, types, maxDays, defaultDays, dismissOnSet, hint }`), `GetJobTypes`
(`{ name, label, groupLabel }` in der Sprache von te_jobs), `GetDefaultJob`. Eine Ablehnung kommt als
`{ error = grund }` (ein Export liefert über Resource-Grenzen nur den ersten Wert); `SetFactionBan` lehnt mit
`bad_days` oder `faction_ban_off` ab. Ereignisse: `te_jobs:ready`, `te_jobs:jobChanged(name)`,
`te_jobs:factionBanChanged(characterId, ban)`, `te_jobs:settingsChanged(settings)`.

**App „Dienste“ (te_apps).** te_jobs beantwortet das Firmenverzeichnis und die Verwaltung der Handy-/Tablet-App
„Dienste“ (te_apps-Einstellung `Services.resource = "te_jobs"`, Standard). Welche Jobs erscheinen, steht in
`services.directory` in der `config.lua` (Jobname → `{ label, place, call, message, top, shop, menu, autoDuty, logo,
blips }`) und aus der Karte „Dienste-App“ eines Jobs im Panel (Job-Seite → Einstellungen): deren eigener Eintrag
liegt beim Job (`te_jobs.data.services`, geschrieben über `SaveJobSettings`) und setzt immer anzeigen, anrufbar,
anschreibbar, Ort und Blips; Name, Bild-Link (nur https), oben, `shop`, `menu` und `autoDuty` behalten je Feld den
Wert der `config.lua`, solange die Karte sie nicht setzt („Standard aus der config.lua“). Ein Job ohne eigenen
Eintrag nimmt den Config-Eintrag. Bild, Öffnen/Schließen eines `shop`-Jobs und die Menükarte pflegt der Chef in der App. Mitglieder sehen ihre
Jobs (mit Multijob-Skript alle), gehen in und aus dem Dienst (te_bridge `setDuty`), wechseln den aktiven Job und
verlassen einen Job (`services.leaveBanDays` Tage Fraktionssperre bei Fraktions-Typen). Chefs (Chef-Ränge des Jobs, ohne
solche der höchste Rang) verwalten das Personal — Liste auch offline (te_bridge `getJobEmployees`), Rang (nie über dem
eigenen), suspendieren (kein Dienst), entlassen, jemanden daneben einstellen, der zustimmt (te_bridge `confirmDialog`),
Personalakte, Einstellungsdatum, Bonus sowie Ein- und Auszahlen mit dem Firmenkonto (te_bridge `society`). Offline
jemanden ändern geht nur mit einem Multijob-Skript. Ein Chef verwaltet nur Personen mit gleichem oder niedrigerem Rang;
höhere Ränge, der eigene Eintrag und Personen ohne den Job werden abgelehnt. Ein suspendierter Chef hat keine
Verwaltung. Bonus, Ein- und Auszahlung bucht jede Firma nacheinander und nur, wenn das Geld da ist (`services.bonusMax`,
`services.moneyMax` je Buchung). Eine Person hat immer nur ein offenes Jobangebot, dieselbe Firma darf nach 20 Sekunden
wieder fragen. Seiten der Speisekarte laden nur von `services.imageHosts` (Standard `fivemanage.com`): Wer eine Seite
ansieht, ruft diesen Host auf. Wer online ist, bekommt eine Meldung, wenn ein Chef ihn befördert, zurückstuft, suspendiert,
wieder zulässt oder entlässt. Tabellen: `te_jobs_services`, `te_jobs_staff` (Einstellungsdatum in
UTC, Suspendierung, Dienstminuten), `te_jobs_staff_notes`. Exports: `ServiceList`, `GetManualOpenSocieties`,
`GetOpenSocieties`, `GetPlayersWithJob`, `JobState`, `JobAction`, `JobLeave`, `JobMembers`, `JobLogo`, `JobAdmin`.

## te_world

te_world braucht weder das Panel noch te_staff: alles Folgende lässt sich im Spiel bearbeiten.

| Teil | Was er tut |
|---|---|
| Blips | Titel, Symbol, Farbe, Größe, nur in der Nähe, an/aus |
| NPCs | Modell, Position und Blickrichtung (Körperhöhe, der Ped steht 1 m tiefer), optional Szenario; nur Deko |
| Fahrstühle | 2–20 Etagen über das Target-Skript von te_bridge, Menü über den Bereich `menu` (ohne Menü-Skript fährt die Option zur nächsten erlaubten Etage); je Etage Beschreibung, Jobsperre (`police:2, ambulance:0`) und „nur Ankunft“; ein Durchgang hat genau zwei Punkte und kein Menü |
| Bevölkerung | Fußgänger, Verkehr, geparkte Autos und Szenario-Peds in Prozent des Story-Modus (0–150), Boote, Müllwagen, KI-Polizei, Dispatch-Dienste |

### Editor im Spiel { #world-editor }

*Seit 1.2.0.*

| Befehl (mit `locale = "de"` auch) | ACE | Was er öffnet |
|---|---|---|
| `/world` (`/welt`) | `command.world` | Blips, NPCs und Fahrstühle: anlegen, ändern, löschen, hinteleportieren |
| `/worldpopulation` (`/weltbevoelkerung`) | `command.worldpopulation` | Bevölkerungswerte, KI-Dienste und der Schalter der Steuerung |

```cfg
add_ace group.admin command.world allow
add_ace group.admin command.worldpopulation allow
```

`add_ace group.admin command allow` deckt beide ab. Die Bevölkerung hat ein eigenes Recht wie im Panel
(`canManagePopulation`). Beide sind [Admin-Werkzeuge](bridge-api.de.md#admin-tools) von te_bridge, darum listet
`/teadmin` sie für alle auf, die sie nutzen dürfen, und te_staff zeigt jedes als Punkt seiner unteren Leiste mit dem
Editor im eigenen Fenster. *Hingehen* blendet das Fenster von te_staff aus, bis du die Stelle übernimmst.

- **Hier setzen** übernimmt Position und Blickrichtung, die du gerade hast. **Hingehen** schließt den Editor, bis du die
  Stelle mit ENTER bestätigst (RÜCKTASTE = zurück ohne Änderung), das Formular bleibt, wie es war. Koordinaten lassen
  sich auch eintippen, ein eingefügtes `vector3(…)` oder `vector4(…)` füllt alle Felder.
- Mit te_staff öffnet auch dessen IC-Recht **Welt** (`canEditworld`) den Editor, mit den Dienst-Regeln von te_staff. Die
  Einstellung `staffRight` lässt ein weiteres IC-Recht zählen (`"*"` = die Gruppe mit allen IC-Rechten). Löschen braucht
  die ACE `command.world` selbst, die Bevölkerung ihre eigene ACE; kein Recht von te_staff ersetzt sie.
- Die Seite der Bevölkerung sagt, wenn `onesync_population` auf `false` steht und wenn die Steuerung aus ist, weil die
  Werte dann nicht wirken.
- Jede Änderung ist eine Team-Aktion der Kategorie `world` ([Log](bridge.de.md#discord-log-und-team-aktionen)). Das
  Protokoll der Panel-Seite **Bevölkerung** listet nur Änderungen aus dem Panel.

### Bevölkerung { #world-population }

**Steuerung der Bevölkerung** ist ein Schalter (`population.enabled`). Aus, setzt te_world gar nichts: keine Dichte je
Frame, keine Boote, Müllwagen oder KI-Polizei, die Dispatch-Dienste bleiben, wie GTA oder das Framework sie lassen. An,
setzt es die Werte des Reiters „Bevölkerung“ bei jedem Spieler. Eine Neuinstallation beginnt mit Steuerung aus und den
Werten auf 100 % (Story-Modus), Einschalten ändert also zunächst nichts. Eine Installation, die te_world schon vor dem
Schalter nutzte, behält die Steuerung: beim ersten Start mit dem Schalter speichert te_world einmal „an“ als
Panel-Wert. Im laufenden Betrieb ausgeschaltet, fallen die Dichten sofort auf GTA zurück; Boote, Müllwagen, Polizei und
Dispatch behalten den letzten Wert, bis der Spieler neu verbindet.

Die Bevölkerung braucht `set onesync_population true` in der Server-Konfiguration; mit `false` erzeugt OneSync
nichts. Die Convar zählt nur beim Serverstart.

**Exports** (Server): `GetAll`, `GetPopulation` (Werte plus `enabled`), `SetPopulation`, `GetSettings`
(`population = { enabled }`), `UpsertBlip`, `UpsertNpc`, `UpsertElevator`, `DeleteBlip`, `DeleteNpc`,
`DeleteElevator`; Ablehnungen als `{ error = grund }`. Ereignis (Server): `te_world:settingsChanged(settings)`.

## Schreiben nur über die Resources

Beide halten ihre Daten im Speicher und schicken jede Änderung sofort an die Spieler. Das Panel liest deshalb die
Tabellen, schreibt aber nur über die Resources (Panel → te_bridge → Export; te_staff wird nicht gebraucht); ein Datenbank-Write daran vorbei
bliebe bis zum nächsten Start unsichtbar. Ist der Spielserver nicht erreichbar, ändert das Panel nichts.
Der Editor von te_world im Spiel braucht weder das Panel noch te_staff.
