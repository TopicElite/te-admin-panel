# Zuordnung der Spiel-Datenbank

Keine zwei FiveM-Server haben dieselbe Datenbank. Welche Tabellen und Spalten es gibt, hängt vom
Framework ab (ESX, QBCore, Qbox), von den Skripten (ox_inventory, lb-phone, das Garagen-Skript …) und von
deinen eigenen Änderungen. Das Panel verwendet für Spieldaten deshalb nie feste Tabellennamen. Es liest
über eine **Zuordnung** von logischen Feldern („Vorname des Charakters") auf echte Tabellen und Spalten,
die je Server unter **Einstellungen → Server → (Server) → Datenbank öffnen**
(`/settings/servers/<key>/database`, nur für Admins) eingestellt wird.

Die Spiel-Datenbank selbst muss MySQL 5.7/8.x oder MariaDB 10.6+/11 sein — das, was oxmysql spricht. Das
Panel erkennt, mit welcher der beiden es spricht, und baut seine Abfragen im passenden Dialekt (jOOQ).

## Drei Ebenen

| Ebene | Wer sie pflegt | Beispiel |
|---|---|---|
| Framework-Profil | wird mit dem Panel ausgeliefert | Charakter = `users.identifier` (ESX) oder `players.citizenid` (QBCore) |
| Skript-Profile | werden mitgeliefert, eins je Skript | Telefonnummer = `phone_phones.phone_number` (lb-phone) |
| Eigene Anpassungen | du, auf der Datenbank-Seite | `users.firstname` heißt hier `users.vorname` |

Für jedes Feld gewinnt die oberste Ebene, die es nennt.

## Welche Profile gelten

Ein Profil nennt die FiveM-**Resources** seines Frameworks oder Skripts (`resources:`, auch Varianten). te_bridge
meldet, welche Resources laufen ([laufende Resources](bridge-api.de.md#laufende-resources)): bei **Verbindung
testen** und immer, wenn eine Resource startet oder stoppt. Gleichnamige Tabellen allein beweisen nicht, dass ein
Skript läuft; eine laufende Resource schon.

- **Framework:** das, das du auswählst; ohne Auswahl das Framework, das te_bridge meldet; ohne das das Profil,
  dessen Resource läuft; ohne Meldung von te_bridge eine Vermutung aus den Tabellen (alle `detect`-Einträge
  vorhanden).
- **Skripte:** die, die du anhakst; ohne Auswahl jedes Profil, dessen Resource te_bridge als gestartet meldet.
  Ein Profil ohne `resources` und jedes Profil, solange te_bridge nichts gemeldet hat, ist eine Vermutung aus den
  Tabellen, und die Seite sagt das (*Vermutung aus der DB*: die Tabellen des Profils sind da, ob das Skript läuft,
  weiß das Panel nicht). Ein vermutetes Profil, das du nicht willst, **entferne den Haken** und speichere: es
  bleibt draußen, die Auswahl bleibt automatisch, später erkannte Profile kommen weiter von selbst dazu.
- **Profile, die sich ausschließen** (zwei Multichar-Skripte, deren Charakter-Slots nur eines halten kann):
  Werden beide erkannt, wird keines genommen und die Seite nennt sie; hake das richtige an („Nur die
  angehakten“) oder lass te_bridge die gestarteten Resources melden.
- **`detect` prüft die Tabellen.** Läuft eine Resource, aber Tabellen oder Spalten ihres Profils fehlen, warnt die
  Datenbank-Seite und nennt sie. Gibt es die Tabellen, meldet te_bridge die Resource aber nicht, sagt die Seite
  auch das; das Profil gilt dann nur, wenn du es anhakst.

Mitgelieferte Profile (`src/main/resources/game-schema/`):

| Profil | Art | Resource | Tabellen (`detect`) |
|---|---|---|---|
| `esx` | Framework | `es_extended` | `users.identifier`, `users.accounts`, `job_grades.job_name` |
| `qbcore` | Framework | `qb-core` | `players.citizenid`, `players.charinfo`, `player_vehicles.citizenid` |
| `qbox` | Framework | `qbx_core` | wie QBCore, dazu `users.userId` |
| `ox_inventory` | Skript | `ox_inventory` | `ox_inventory.data` |
| `qb_inventory` | Skript | `qb-inventory` | `inventories.identifier`, `inventories.items` |
| `lb-phone` | Skript | `lb-phone` | `phone_phones.phone_number`, `phone_phones.owner_id` |
| `esx_multicharacter` | Skript | `esx_multicharacter` | `multicharacter_slots.identifier`, `multicharacter_slots.slots` |
| `esx_vehicleshop` | Skript | `esx_vehicleshop` | `vehicles.model`, `vehicles.price` |
| `zsx_multicharacter` | Skript | `ZSX_Multicharacter` | `zsx_multicharacter_slots.identifier`, `zsx_multicharacter_slots.amount` |
| `lbpicchat`, `plt_drugselling` | Skript | — (nur Tabellen) | ihre eigenen Tabellen |
| `immigration_table` | Skript, Beispiel | — (nur Tabellen) | `immigration.identifier`, `immigration.status` (siehe [Einreise](#einreise)) |
| `multijob_table` | Skript, Beispiel | — (nur Tabellen) | `multijob_employments.identifier`, `.job`, `.grade` (siehe [Multijob](#multijob)) |

Ein Skript-Modul kann ein eigenes Profil für seine Resource mitbringen (das Garagen-Modul das seines Garagen-Skripts).
Dieses Profil gibt es nur, wenn das Modul in deinem Build enthalten ist, egal ob es eingeschaltet ist.

**Was die Framework-Profile über das Offensichtliche hinaus lesen:**
- QBCore und Qbox halten Jobs in Lua (`shared/jobs.lua`), nicht in der Datenbank. Job- und Rang-Bezeichnung in der
  Charakter-Akte kommen aus der Kopie in `players.job` (`$.label`, `$.grade.name`), wie das Framework sie zuletzt
  gespeichert hat.
- QBCore und Qbox haben keine Handy-Tabelle: die Nummer ist `players.charinfo` → `$.phone`. Ein Handy-Skript mit
  eigener Tabelle (lb-phone) liegt darüber und gewinnt.
- ESX hält Item-Bezeichnungen in der Tabelle `items`; QBCore, Qbox und ox_inventory definieren Items in Lua, dort
  zeigt die Akte die Item-Namen.
- **Fahrzeugmodell.** ESX speichert das Modell eines Fahrzeugs nur im Eigenschaften-JSON (`owned_vehicles.vehicle` →
  `$.model`), fast immer als Hash (`-1216765807`); das Profil `esx` ordnet es dort zu. Einen Hash benennt das Panel
  über die Entität `vehicleModel`, eine Liste von Spawn-Namen in der Datenbank: das Profil `esx_vehicleshop` ordnet
  deren Tabelle `vehicles` zu. Das Panel hasht jeden Namen wie das Spiel (`GetHashKey`, mit und ohne Vorzeichen
  passt beides), kennt also nur die Modelle dieser Liste; jedes andere erscheint als **Hash …**. Ein Garagen-Skript
  mit Namensspalte (`model_name`) ordnet `vehicle.model` darüber zu und benennt jedes Fahrzeug; ist die Spalte leer,
  wird `modelFallback` gelesen. QBCore und Qbox speichern den Spawn-Namen in `player_vehicles.vehicle`. Zeigt eine
  Fahrzeugliste oder -akte keinen Namen, sagt ein Hinweis darüber, warum, und verlinkt Administratoren hierher.
- qb-inventory hält Lager, Kofferräume und Handschuhfächer als Zeilen von `inventories` (`trunk-<Kennzeichen>`,
  `glovebox-<Kennzeichen>`) ohne Besitzer: sie stehen auf der Lager-Seite als gemeinsame Lager. Das Profil nennt die
  Zeilen von Kofferraum und Handschuhfach (`vehicleStashes`, siehe [Dateiformat](#dateiformat)), deshalb zeigen
  Fahrzeug- und Charakter-Akte sie, Entfernen eines Items schreibt die Zeile (nur, solange sie noch den gelesenen
  Stand hat), und Kennzeichenwechsel oder Fahrzeug löschen nehmen beide Zeilen mit (samt Backup; gibt es schon eine
  Zeile zum neuen Kennzeichen, bricht der Wechsel ab).

## Entitäten und Felder

| Entität | Felder |
|---|---|
| `character` | `id` (Schlüssel), `license`, `firstName`, `lastName`, `dateOfBirth`, `job`, `jobGrade`, `jobLabel`, `jobGradeLabel` (Kopien der Bezeichnungen, genutzt, wenn die Job-Tabellen keine liefern), `cash`, `bank`, `blackMoney` (nicht zugeordnet = die Seiten lassen es weg; QBCore/Qbox führen Schwarzgeld als Item), `inventory`, `metadata` (Status-Dokument: Gesundheit und Rüstung; QBCore/Qbox `isdead`/`inlaststand` liefern die Todesstufe, wo es keine Tabelle `ems_deaths` gibt), `lastSeen`, `slot` (QBCore `cid`; ESX hat ihn in der Kennung) |
| `characterSlots` | `license` (Schlüssel), `amount` |
| `job` | `name` (Schlüssel), `label` |
| `item` | `name` (Schlüssel), `label` (ESX `items`; sonst nicht zugeordnet) |
| `jobGrade` | `job`, `grade`, `label` |
| `vehicle` | `plate` (Schlüssel), `owner`, `model`, `modelFallback`, `props`, `type`, `stored` (0 ausgeparkt, 1 eingeparkt, 2 beschlagnahmt), `garage`, `trunk`, `glovebox` |
| `vehicleModel` | `model` (Schlüssel, Spawn-Name; benennt die Modell-Hashes, siehe oben) |
| `impound` | `plate` (Schlüssel), `reason`, `releaseAt`, `permanent`, `fee` |
| `phone` | `number` (Schlüssel), `owner` |
| `stash` | `name` (Schlüssel), `owner`, `data`, `lastUpdated` |
| `immigration` | `character` (Schlüssel, die Charakter-Kennung), `status` (`waiting`, `admitted`, `denied`), `officer`, `decidedAt`, `note` |
| `employment` | `character`, `job`, `grade`, `suspended` (`suspended`, `employed`), `dutySeconds`, `dutyCount`, `hiredAt`, `lastSeen`, `kind` (`job`, `gang`: nur Zeilen der Art `job` zählen) |

Alle Felder einer Entität liegen in einer Tabelle. Ein Feld wird einer Spalte zugeordnet, einem Pfad in
einer JSON-Spalte (`players.charinfo` → `$.firstname`) oder als nicht vorhanden markiert. Ein
Datumsfeld nennt außerdem sein Textformat: ESX speichert das Geburtsdatum als `dd/MM/yyyy`, QBCore und
Qbox als `yyyy-MM-dd`; das Panel liest und schreibt das Datum in diesem Format (ohne Angabe liest es die
üblichen Formate und schreibt `yyyy-MM-dd`). Felder, die auf der Seite mit `*` markiert sind, braucht
die Entität, um zu funktionieren; ein fehlendes optionales Feld schaltet nur ab, was es braucht (die
Seite nennt das neben jedem Feld). Fehlt einer Funktion ein Feld, ohne das sie nicht auskommt
(Charakterliste ohne Vornamen, Fahrzeugliste ohne Besitzer, Änderung des Geburtsdatums ohne
Geburtsdatum), sagt ihre Seite, welches Feld fehlt, und verlinkt Admins auf diese Seite, statt eine
leere Liste zu zeigen.

**Charakter-Schlüssel.** ESX mit Multicharacter schreibt `char<slot>:<license hash>`
(`users.identifier`, `owned_vehicles.owner`), QBCore und Qbox die `citizenid`. Das Panel behandelt ihn
als Werttyp `CharacterId`. Die Charakter-Seiten verwenden ihn in der Adresse:
`/fivem/character/char1:<hash>/view` unter ESX, `/fivem/character/ABC12345/view` unter QBCore. Ein
Schlüssel mit anderen Zeichen wird als `~` plus Base64url geschrieben. Alte ESX-Adressen
(`/fivem/character/<hash>/<slot>/view`) funktionieren weiter und leiten auf die neue Form um.

**Standard-Slots.** Ein Spieler ohne eigene Zeile in der Slot-Tabelle bekommt den Standard der Multichar-Resource
(`Config.Slots` bei esx_multicharacter). Das Profil `esx_multicharacter` bringt dessen Standard 4 mit
(`defaultSlots` im Profil), `zsx_multicharacter` keinen. Weicht die Config deines Servers ab, trage den Standard
auf der Datenbank-Seite ein (Karte *Charakter-Kennung* → *Standard-Slots*) oder als `defaultSlots` in einem Import.
Ohne bekannten Standard zeigt die Spieler-Akte nur die Zahl der Charaktere; mehr Charaktere als Slots erscheinen
als Warnung.

## Die Datenbank-Seite

- **Profile**: Framework und Skripte, automatisch oder ausgewählt. **Neu einlesen** liest die Datenbank
  erneut (nachdem du ein Skript installiert hast).
- **Prüfung**: vergleicht die Zuordnung mit `information_schema` und zeigt je Feld ✓, *Tabelle fehlt*,
  *Spalte fehlt* oder *Typ passt nicht*, dazu Spalten mit ähnlichem Namen. Werte innerhalb von JSON werden
  nicht auf ihren Typ geprüft. Ist ein Feld nicht zugeordnet (oder laut Profil *nicht vorhanden*), die Tabelle hat
  aber eine gleichnamige Spalte, erscheint das als Warnung: ein Profil kennt vielleicht eine Spalte deines Servers nicht.
- **Kennzeichen**: wie dieser Server Kennzeichen vergleicht, welche Fundstellen ein Kennzeichenwechsel
  umschreibt und das Kennzeichen-Format für te_staff (siehe [Kennzeichen](#plates)).
- **Probelauf**: ein Lesezugriff je Entität mit `LIMIT 5`, genau so gebaut wie die Abfragen des Panels
  selbst; ein JSON-`null` unter einem JSON-Pfad bleibt leer wie ein fehlender Wert. Nutze ihn, bevor du dich auf eine neue Zuordnung verlässt.
- **Verweis-Listen**: wo ein Kennzeichen, eine Telefonnummer oder ein Charakter-Schlüssel noch vorkommt
  (siehe unten). **Passende Spalten vorschlagen** listet Textspalten, deren Name nach so einem Wert
  aussieht und die noch nicht in der Liste stehen, samt der Angabe, wie viele von fünf echten Werten
  (aus deiner Zuordnung) jeweils als ganzer Wert darin stehen — die 60 mit den meisten Treffern über alle
  Tabellen. Sicherungskopien (`…backup…`, `…_bak`, `…_20261201`) und Fremdschlüssel, die die Datenbank selbst
  nachzieht (`ON UPDATE CASCADE`), fehlen. **Übernehmen** trägt eine davon als
  *ganzer Wert*, *eigene Daten* ein; ändere das danach, wenn es etwas anderes ist. Bis du eine übernimmst,
  wird nur gelesen.
- **Eigene Anpassungen**: alles, was du geändert hast, jeweils mit *Zurücksetzen*. **Anpassungen
  exportieren** lädt sie als YAML herunter, **Importieren** ersetzt alle eigenen Anpassungen des Servers
  durch eine Datei im selben Format.

Jede Änderung landet im Protokoll (**Einstellungen → Protokoll**).

## Einreise

Kein Framework führt die Einreise eines Charakters; jedes Einreise-Skript macht es auf seine Art, oft als
Spalte neben dem Charakter (`users.immigrated = 1`) oder als eigene Tabelle. Die Entität `immigration` ordnet
das zu: `character` ist die Charakter-Kennung, `status` die Spalte, die sagt, ob der Charakter eingereist ist.
Nur diese beiden sind Pflicht; `officer`, `decidedAt` und `note` erscheinen, wo das Skript sie hat.

Der Status braucht eine **Werte-Übersetzung**: welche gespeicherten Werte `waiting` (wartet), `admitted`
(eingereist) und `denied` (abgelehnt) bedeuten. Ohne sie liest das Panel `0`/`false`/`waiting` als wartend,
`1`/`true`/`admitted` als eingereist und `denied` als abgelehnt. Auf der Datenbank-Seite nimmt das Feld sie
als Text, `admitted=1; waiting=0`, in YAML als `values` (unten). Gespeicherte Werte werden ohne Leerzeichen
am Rand und ohne Rücksicht auf Groß- und Kleinschreibung verglichen; ein Wert, den kein Eintrag nennt, gilt
als unbekannt und erscheint als nichts.

Das Profil `immigration_table` ist ein Beispiel für ein Skript mit einer Tabelle `immigration`
(`identifier`, `status` als Text, `officer`, `decided_at`, `note`). Es wird von selbst gewählt, wenn ein
Server genau diese Namen hat. Für ein Skript mit anderen Namen ordnest du die Felder auf der Datenbank-Seite
zu oder importierst eine Datei mit demselben `entities`-Block unter `kind: override`:

```yaml
key: my-server
kind: override
entities:
  immigration:
    table: users
    fields:
      character: identifier
      status: { column: immigrated, values: { admitted: [1], waiting: [0] } }
      officer: ~
      decidedAt: ~
      note: ~
```

Ohne Zuordnung von `immigration` zeigt die Seite **Einreise** einen Hinweis statt eines Fehlers: Die
Warteliste kommt dann nur live aus te_bridge ([Ereignisse des Einreise-Skripts](bridge-api.md#einreise)), und
die Charakterlisten zeigen keinen Einreise-Status.

## Multijob

Ein Multijob-Skript lässt einen Charakter mehrere Jobs halten; der Job des Charakters im Framework ist der aktive
davon. Kein Framework führt diese Anstellungen, deshalb liest das Modul **Multijob** sie über die Entität
`employment`: eine Zeile je Charakter und Job. Pflicht sind `character`, `job` und `grade` (der Rang darf als Zahl
oder als Text mit einer Zahl gespeichert sein); `suspended`, `dutySeconds`, `dutyCount`, `hiredAt` und `lastSeen`
zeigt das Panel, wo das Skript sie hat. `suspended` nimmt eine Werte-Übersetzung wie der Einreise-Status
(`suspended=1; employed=0`, ohne Angabe `1`/`true` und `0`/`false`).

Das Panel **liest** diese Tabelle nur. Hinzufügen, Entfernen und Rang ändern gehen über te_bridge an das
Multijob-Skript ([Bereich `multijob`](bridge-api.md#bereiche)), weil solche Skripte die Anstellungen im Speicher
halten: Ist der Spielserver nicht erreichbar, ändert sich nichts. Auch das Limit an Jobs je Charakter kommt vom Skript.

**Qbox** ist selbst so ein Skript: qbx_core führt alle Jobs und Gangs eines Charakters in `player_groups`
(`citizenid`, `group`, `type`, `grade`), den aktiven Job in `players.job`. Das Profil `qbox` ordnet `employment`
dieser Tabelle zu, mit `kind` = `type`, damit Gangs draußen bleiben, und te_bridge bringt den Anbieter `qbx_core` für
den Bereich `multijob` mit (`AddPlayerToJob`/`RemovePlayerFromJob`; das Limit ist die Convar
`qbx:max_jobs_per_player`). Schalte dafür das Modul **Multijob** ein. QBCore hat kein Multijob.

Das Profil `multijob_table` ist ein Beispiel für eine Tabelle `multijob_employments` (`identifier`, `job`, `grade`,
`suspended`, `duty_seconds`, `duty_count`, `hired_at`, `last_seen`). Für andere Namen ordnest du die Felder auf der
Datenbank-Seite zu oder importierst eine Datei:

```yaml
key: my-server
kind: override
entities:
  employment:
    table: my_multijob
    fields:
      character: identifier
      job: jobName
      grade: jobGrade
      suspended: suspended
      dutySeconds: ~
      dutyCount: ~
      hiredAt: created_at
      lastSeen: ~
references:
  - { kind: CHARACTER_ID, table: my_multijob, column: identifier }
```

Ohne Zuordnung von `employment` zeigt der Jobs-Block eines Charakters einen Hinweis statt eines Fehlers, und die
Fraktionen zeigen nur die Charaktere, deren aktiver Job der der Fraktion ist.

## Verweis-Listen

Ändert das Panel ein Kennzeichen oder eine Telefonnummer oder löscht es ein Fahrzeug oder einen
Charakter, muss es den Wert überall finden. Dabei arbeiten zwei Mechanismen zusammen:

1. **Eingebaute Suchläufe** bleiben, wie sie sind: jede Spalte mit `plate` im Namen, jeder Fremdschlüssel
   auf `phone_phones.phone_number` (lb-phone kaskadiert die selbst), Kennzeichen in JSON nur hinter einem
   Kennzeichen-Schlüssel oder als erster Listenwert. Das Panel schaltet `foreign_key_checks` nie ab — die
   Kaskade ist die halbe Logik.
2. **Verweis-Listen** aus der Zuordnung ergänzen, was ein Suchlauf nicht findet: Spalten ohne `plate` im
   Namen, Telefonnummern ohne Fremdschlüssel, Werte, die im JSON anderer Skripte stecken.

Jeder Eintrag hat einen **Treffer** (`exact` = der ganze Wert, `embedded` = innerhalb eines längeren
Texts) und eine **Rolle**:

| Rolle | Kennzeichen- / Nummernwechsel | Löschen |
|---|---|---|
| `record` | wird geändert | wird mit dem Fahrzeug immer gelöscht |
| `own` | wird geändert | wird gelöscht (bei Fahrzeugen optional) |
| `foreign` | bleibt: Datensatz eines anderen Spielers (seine Kontaktliste) | wird gelöscht |
| `ignored` | bleibt, und ein Rest dort blockiert die Änderung nicht | bleibt |

Profile bringen ihre Einträge mit; füge eigene für Skripte hinzu, die das Panel nicht kennt, oder
entferne einen Profileintrag für deinen Server.

## Kennzeichen { #plates }

Der Abschnitt **Kennzeichen** auf der Datenbank-Seite hält drei Einstellungen je Server. Ohne sie verhält sich
das Panel wie bisher; nach einem Update ist nichts einzustellen.

**Vergleich.** *Groß- und Kleinschreibung nicht unterscheiden* (Standard an): `ab 123` und `AB 123` sind bei
jeder Suche dasselbe Kennzeichen, und ein Kennzeichenwechsel ersetzt jede Schreibweise, die er neben einem
Kennzeichen-Schlüssel findet. Aus zählt nur die genaue Schreibweise (binärer Vergleich bei ganzen Werten, ein
Regex mit Groß-/Kleinschreibung in JSON; braucht MariaDB ab 10.0.5 oder MySQL 8). Nur abschalten, wenn deine
Skripte ein Kennzeichen überall gleich schreiben: GTA schreibt es groß in die Fahrzeug-Eigenschaften, und mit dem
Schalter aus ließe ein Kennzeichenwechsel eine andere Schreibweise auf dem alten Kennzeichen stehen. Eindeutige Schlüssel der
Datenbank vergleichen weiter nach ihrer Sortierung: in einer `_ci`-Spalte kommt `ab 123` neben `AB 123` nicht
hinein, egal was hier steht. *Leerzeichen am Rand nicht beachten* (Standard aus): an sind `AB 123 ` und `AB 123`
dasselbe Kennzeichen, auch in JSON; aus zählt der Rand so, wie die Datenbank vergleicht (die meisten
Sortierungen übergehen Leerzeichen am Ende bei `=`).

**Fundstellen beim Kennzeichenwechsel.** *Fundstellen suchen* schickt bis zu 15 zufällige Kennzeichen der
Fahrzeugtabelle durch dieselbe Suche wie ein Kennzeichenwechsel und listet jede Spalte, in der sie stehen — mit
der lesbaren Notiz aus der Verweis-Liste, wo es eine gibt. Abgewählte Fundstellen bleiben auf dem alten
Kennzeichen (alte Beweismittel, ein Protokoll). Die Fahrzeugzeile und jeder `record`-Verweis ziehen immer mit; ein
Verweis mit Rolle `foreign` bleibt immer stehen — dafür seine Rolle in der Verweis-Liste ändern. Eine Spalte, die
die Suche nicht von selbst findet (kein `plate` im Namen, etwa `evidence_records.target_ref`), braucht zuerst
einen Kennzeichen-Eintrag in der Verweis-Liste. Ein Kennzeichenwechsel lässt abgewählte Fundstellen aus Backup,
Umschreiben und Nachprüfung heraus und nennt sie in seiner Meldung und in der Notiz beim Spieler. Beim Löschen
eines Fahrzeugs sind dieselben Fundstellen vorab abgewählt.

**Format für „In DB geben“.** Das Kennzeichen, das te_staff einem Fahrzeug gibt, wenn das Teammitglied keines
eintippt, und das längste Kennzeichen, das man dort eintippen darf; das Panel prüft ein neues Kennzeichen gegen
dieselbe Länge. `@` ist ein Buchstabe, `#` eine Ziffer, `*` Buchstabe oder Ziffer, alles andere (`A`–`Z`, `0`–`9`,
Leerzeichen) bleibt, wie es ist. Standard: `@@@ ###` (`ABC 123`), höchstens 8 Zeichen — mehr zeigt GTA nicht an.
te_staff holt das Format über te_bridge beim Start und alle fünf Minuten (`GET /api/fivem/server/plates`); ohne
Antwort behält es das letzte, ohne Panel gilt der Standard.

Jede Änderung landet im Protokoll.

## Dateiformat

Profile und Exporte verwenden dasselbe YAML:

```yaml
key: my-server
label: Own adjustments
kind: override          # framework | script | override
resources: [my_script]       # nur Profile: FiveM-Resources, vorhanden, wenn te_bridge eine davon als gestartet meldet
detect: [users.identifier]   # nur Profile: Tabellen oder table.column, die das Profil braucht
characterId: "char{slot}:{license}"   # Format der Charakter-Kennung, optional
defaultSlots: 4              # Slots eines Spielers ohne eigene Zeile (Multichar), optional, 1–20
vehicleStashes: { trunk: "trunk-{plate}", glovebox: "glovebox-{plate}" }   # nur Profile: Kofferraum/Handschuhfach als Lager-Zeilen
entities:
  character:
    table: users
    fields:
      firstName: vorname
      bank: { column: accounts, json: $.bank }
      dateOfBirth: { column: dateofbirth, format: dd/MM/yyyy }   # nur Datumsfelder
      license: ~        # gibt es auf diesem Server nicht
  immigration:
    table: users
    fields:
      character: identifier
      status: { column: immigrated, values: { admitted: [1], waiting: [0] } }   # nur Felder mit festen Werten
references:
  - { kind: PHONE_NUMBER, table: my_phone_log, column: caller, match: exact, role: own, note: "own script" }
removedReferences: [PLATE:ox_inventory.data]
```

Tabellen- und Spaltennamen dürfen nur `A–Z a–z 0–9 _ $ - #` enthalten (höchstens 64 Zeichen, nicht nur Ziffern), JSON-Pfade
nur Schlüssel und Array-Indizes (`$.grade.level`, `$[0]`), Datumsformate nur Tag, Monat und Jahr
(`d`/`dd`, `M`/`MM`, `yy`/`yyyy`) mit `/`, `.`, `-` oder einem Leerzeichen dazwischen, gespeicherte Werte
einer Übersetzung nur Buchstaben, Ziffern, Leerzeichen und `_ . : -` (höchstens 64 Zeichen, bis 10 je Wert); `yes`,
`no`, `on` und `off` bleiben Text, du musst sie nicht in Anführungszeichen setzen.
Alles andere wird
mit der Zeile abgelehnt, aus der es stammt. Namen gelangen erst nach dieser Prüfung und immer in
Anführungszeichen ins SQL; Werte sind immer Bind-Parameter.

Um eine Zuordnung für ein Skript weiterzugeben, exportierst du deine Anpassungen und gibst die Datei
weiter; der Empfänger importiert sie auf seinem Server und prüft sie mit dem Probelauf.

`label` und `note` erscheinen so, wie sie geschrieben sind. Die mitgelieferten Profile schreiben sie englisch und
bringen für jede Sprache der Oberfläche eine Übersetzung mit; der Export benennt seine Ebene in deiner Sprache, der
Import beachtet das Label nicht.
