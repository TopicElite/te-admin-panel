# Fahrzeug-Skripte

Fünf Spiel-Resources aus dem Repository [te-scripts](scripts.de.md). te_mechanic braucht te_garage, die übrigen laufen für sich. Sie brauchen kein Panel-Modul (te_garage lässt sich im Panel
pflegen, siehe [Im Panel](#panel)) und sprechen das Framework nur
über [te_bridge](bridge.de.md) an, laufen also unter ESX, QBCore und Qbox:

| Resource | Was sie tut | Tabellen |
|---|---|---|
| **te_carwax** | Wachs und Lackversiegelung: ein Werkstatt-Job benutzt ein Item am Fahrzeug, geht Punkt für Punkt drumherum, danach bleibt das Fahrzeug eine Zeit lang sauber (Wachs) oder verschmutzt langsamer (Versiegelung) | `te_vehicle_protection` |
| **te_transport** | Werttransport für eine Sicherheitsfirma: Route planen (`/transport`), Koffer an Stationen abholen, an einer Bank übergeben; das Firmenkonto bekommt einen Anteil; andere Spieler können den Transporter überfallen | keine (im Speicher) |
| **te_carsteal** | Auftragsdiebstahl beim Hehler: Auftragsbuch, Hinweise in Stufen, Peilsender mit Polizeimeldung, Begutachtung und Auszahlung am Hof, Ruf | `te_carsteal_reputation` |
| **te_garage** | Garagen: öffentliche, Job- und Abschlepphof-Garagen, Schlüssel mit Schloss knacken und Kurzschließen, Job-Flotten, Garagenhallen (Innenräume mit mehreren Etagen), React-NUI | eigene Spalten an der Fahrzeugtabelle des Frameworks (`owned_vehicles` oder `player_vehicles`, unter QBCore/Qbox dazu `owner`), `impound_records`, `te_garage_favourites`, `te_garage_hall_*` |
| **te_mechanic** | Werkstätten: Hebebühnen, Leistungsprüfstand und Lackierkabine, Aufträge aus einem Katalog von Leistungen, Ersatzteile aus dem Werkstattlager, Verschleiß und Schäden, Tuning, Abschleppen, Polizeiprüfung, Abrechnung aufs Firmenkonto, React-NUI | eigene Spalten an der Fahrzeugtabelle des Frameworks (`mileage`, `wear`, `service_log`, `inspection_until`, `inspection_fake`, `vin`), `te_mechanic_*`, `te_mechanic_tuning`, `te_vehicle_protection` |

Jeder Ordner hat eine `README.md` mit der vollständigen Beschreibung, den Items und Einstellungen (englisch):
[te_carwax](https://github.com/TopicElite/te-scripts/blob/main/te_carwax/README.md),
[te_transport](https://github.com/TopicElite/te-scripts/blob/main/te_transport/README.md),
[te_carsteal](https://github.com/TopicElite/te-scripts/blob/main/te_carsteal/README.md),
[te_garage](https://github.com/TopicElite/te-scripts/blob/main/te_garage/README.md),
[te_mechanic](https://github.com/TopicElite/te-scripts/blob/main/te_mechanic/README.md).

## Installieren

`te_carwax-<version>.zip`, `te_transport-<version>.zip`, `te_carsteal-<version>.zip`, `te_garage-<version>.zip` und `te_mechanic-<version>.zip`
aus ihren [Releases in te-scripts](scripts.de.md#install) neben `te_bridge` entpacken, genauso wie
[te_bridge](bridge.de.md#te_bridge-beschaffen), und die gewünschten danach starten:

```cfg
ensure oxmysql
ensure te_bridge
ensure te_transport
ensure te_garage
ensure te_carsteal
ensure te_mechanic
# ensure te_carwax  # nur auf Servern ohne te_mechanic
```

**Mit te_mechanic braucht man te_carwax nicht.** te_mechanic bringt Wachs und Versiegelung selbst mit und startet
nicht, solange te_carwax läuft; das sagt es dann auch in der Server-Konsole („te_carwax is not needed with
te_mechanic, remove it from server.cfg“). te_carwax nur auf einem Server ohne te_mechanic starten.

**te_carwax hieß vorher anders.** Die alte `ensure`-Zeile erkennt der Server nicht von selbst: auf `ensure te_carwax`
ändern und den alten Ordner löschen. Gespeichertes Wachs und Versiegelungen bleiben in `te_vehicle_protection`, die Items
bleiben gleich; Garagen-Skripte, die die Ausparken-Events auslösen, brauchen die neuen Event-Namen. Schritt für Schritt:
[„Switching from the old name“](https://github.com/TopicElite/te-scripts/blob/main/te_carwax/README.md#switching-from-the-old-name).

Jede braucht te_bridge 1.2.0 oder neuer. Die Tabellen entstehen beim ersten Start. Einstellungen: die geänderten Zeilen aus `config.default.lua`
(te_carsteal, te_garage, te_mechanic: `config/config.default.lua`) in eine `config.lua` daneben kopieren; te_bridge
liest und mischt sie (Tabellen Schlüssel für Schlüssel, eine Liste ersetzt die Standardliste ganz). `config.default.lua`
selbst nie ändern, jedes Update ersetzt sie; die eigene `config.lua` gehört nicht zum Release. Beide sind reine Daten:
Punkte als `{ x = , y = , z = , w = Blickrichtung }`, nicht `vector4`, und die eigene Datei gibt wie die Standarddatei
eine Tabelle zurück (te_carwax, te_transport und te_carsteal schreiben `Config.…`-Zeilen: `local Config = {}` darüber
und `return Config` darunter stehen lassen). Einige Maps, die man mit eigenen Schlüsseln
füllt, ersetzt die eigene Datei ganz: te_mechanic `Workshops` und `Pricing.vehicleValues`, te_garage
`BlipCategoryLabels`, `GaragePeds.overrides` und `Halls.assign`. Die Garagen von te_garage sind keine Einstellungen,
sondern `config/garages.lua` (vom Panel geschrieben, siehe unten, oder von Hand). Diese Datei gehört nicht zum
Release, ein Update behält sie; te_garage bringt die Beispiel-Garagen als `config/garages.default.lua` mit und nutzt
sie nur, solange es keine `config/garages.lua` gibt. Ohne Panel das Beispiel nach `config/garages.lua` kopieren und
die Kopie ändern (gleiches Lua-Format mit `vector3`/`vector4`). Die optionale `config/garages.local.lua` (ebenfalls
nicht ausgeliefert, das Panel schreibt sie nie) läuft direkt nach den Garagen: sie kann `Config.Garages` ganz ersetzen
oder einzelne Garagen ergänzen und streichen; Beispiel im README von te_garage. Texte gibt es auf Englisch und Deutsch (`Locale` = `en`
oder `de`).

## Auf einem bestehenden Server installieren { #existing-server }

te_garage legt an der Fahrzeugtabelle eine eigene Spalte `garage_id` an. Auf einem Server, der vorher ein anderes
Garagen-Skript hatte, fehlt sie bei jedem Fahrzeug, und Skripte, die weiterlaufen (ein Autohaus, ein Coin-Shop),
füllen nur die eigene Spalte des Frameworks (QBCore/Qbox `garage`, ESX `parking`) oder gar keine. Umziehen musst du
nichts, jedes eigene Fahrzeug lässt sich ausparken:

- **Eingeparkt, ohne te_garage-Garage**: nennt die alte Spalte eine Garagen-Id von te_garage oder ordnet ein Eintrag in
  `ExistingVehicles.legacyGarages` den alten Namen einer zu (`{ pillboxgarage = 'car_park' }`), ist diese öffentliche
  Garage sein Zuhause. Sonst steht es in jeder öffentlichen Garage seines Typs (Auto, Boot, Luftfahrzeug), oder nur in
  `ExistingVehicles.defaultGarage[<typ>]`, wenn du eine einstellst. „Alle Standorte“ zeigt „Jede öffentliche Garage“,
  der Wegpunkt führt zur nächsten. Nach dem Ausparken hat das Fahrzeug eine normale `garage_id`. Dasselbe gilt für eine
  `garage_id`, deren Garage du entfernt hast.
- **Ausgeparkt (stored 0)**: beim nächsten Start von te_garage wieder eingeparkt, mit oder ohne `garage_id`. Ein Fahrzeug,
  das nach `restart te_garage` noch in der Welt steht, lässt sich normal einparken; sein Zustand bleibt der zuletzt gespeicherte.
- **Von einem anderen Skript beschlagnahmt** (QBCore/Qbox state 2, ohne Impound-Eintrag von te_garage): an jedem
  Abschlepphof seines Typs sofort abholbar, für den Betrag, den das alte Skript gespeichert hat (`depotprice`), sonst
  `ImpoundFee`. Von te_garage beschlagnahmte Fahrzeuge behalten Frist und Hof. ESX kennt keinen Beschlagnahmt-Zustand;
  mit `ImportLegacyImpound` werden die Beschlagnahmungen von jg-advancedgarages übernommen.
- **Nicht in öffentlichen Garagen**: Flottenfahrzeuge (`owner = 'job:<name>'`, nur in den Job-Garagen ihrer Fraktion),
  ESX-Firmenfahrzeuge (Spalte `job` gesetzt; für te_garage `owner` auf `job:<name>` setzen) und Fahrzeuge in angemeldeten Haus-
  oder Werkstatt-Garagen. Eine Haus- oder Werkstatt-Garage, die ihre Resource nicht mehr anmeldet, gilt als entfernt;
  ihre Fahrzeuge bekommt der Besitzer dann in den öffentlichen Garagen zurück.
- **Keine Farben gespeichert** (alte Zeile nur mit Kennzeichen und Modell, Kauf aus qb-vehicleshop mit `{}`): das Spiel
  würfelte Farben, Perleffekt, Felgen und Kennzeichen-Stil bei jedem Erscheinen neu. te_garage gibt dem Fahrzeug
  Metallic-Weiß, dasselbe Aussehen wie ein neues Fahrzeug aus te_bridge, in der Vorschau und beim ersten Ausparken, und
  speichert es dann, Fahrzeug für Fahrzeug. Extras und Livery kennt nur der Spiel-Client: der erste Wurf gilt für Vorschau
  und Ausparken und wird beim nächsten Einparken gespeichert. Gespeicherter Lack, Tuning und Schaden ändern sich nie.

## Was sie von te_bridge nutzen

| Bereich | te_carwax | te_transport | te_carsteal |
|---|---|---|---|
| Framework (Spieler, Job, Geld, Items, Kennzeichen) | ✓ | ✓ | ✓ (auch Polizei im Dienst) |
| `target` | ✓ | ✓ | ✓ |
| `progress` | ✓ | ✓ | |
| `textui` | ✓ | | ✓ |
| `menu` | ✓ | | |
| `keys` | | ✓ | ✓ Fahrzeug sichern (Schloss knacken mit te_garage) |
| `society` (Firmenkonto) | | ✓ Auszahlung | |
| `dispatch` (Polizeimeldung) | | ✓ | ✓ |
| `minigame` | | | ✓ Peilsender entfernen |
| `log` | | ✓ | ✓ |

Fehlt für einen Kann-Bereich ein Skript, läuft die Resource ohne diesen Teil weiter: te_transport zahlt ohne
Banking-Skript für `society` nichts aus und sagt das dem Fahrer, bei te_carsteal lässt sich der Peilsender ohne
Minispiel nicht entfernen. Bereiche und Anbieter: [te_bridge](bridge.de.md) und die
[Bridge-Schnittstelle](bridge-api.de.md).

## Neben den Skripten deines Frameworks { #foreign-scripts }

Ein Server aus einem Rezept hat für dieselben Aufgaben schon Skripte. te_garage und te_mechanic nennen jedes davon einmal in
der Server-Konsole, wenn es läuft (auch, wenn es erst später startet); sie stoppen nie etwas, das entscheidest du.
Installiert, aber nicht gestartet stört nicht.

| Skript | Neben | Was schiefgeht | Was tun |
|---|---|---|---|
| `qb-vehiclekeys`, `qbx_vehiclekeys` | te_garage | schließt Fahrzeuge ab, für die es keinen Schlüssel vergeben hat, und schaltet ihren Motor aus: Fahrzeuge aus te_garage und der Transporter von te_transport bleiben zu | entfernen, te_garage hat eigene Schlüssel |
| `esx_vehiclelock` | te_garage | eine zweite Schließtaste an te_garage vorbei | entfernen |
| `qb-garages`, `qbx_garages`, `esx_garage` | te_garage | dieselbe Spalte für den Parkzustand, eine andere für die Garage: Fahrzeuge fehlen oder lassen sich doppelt ausparken | entfernen |
| `qb-mechanicjob`, `qbx_mechanicjob` | te_mechanic | beide speichern Tuning in dieselbe Spalte, Reparaturen ohne Aufträge und Verschleiß | entfernen oder nie beide am selben Fahrzeug nutzen |
| `esx_mechanicjob` | te_mechanic | repariert mit `fixkit` und eigener Werkstatt an te_mechanic vorbei | wie oben |

`qb-crafting` neben te_crafting stört nicht: Seine Werkbänke sind Items, die Spieler aufstellen, mit eigenen Rezepten.

## Im Panel { #panel }

Für te_garage gibt es zwei optionale Skript-Module im Panel (einschalten unter *Einstellungen → Module*):

- **Garagen** (`garages`, Recht `canManageGarages`): Standorte, Ausparkplätze, Hallen und Zugang, als Entwurf gepflegt
  und als `config/garages.lua` von te_garage geschrieben (auf dem Testserver erzeugen, dann Deploy-Anfrage). Der Pfad
  der Datei ist die Property `config.garage.garages-relative-path`, Standard `[scripts]/te_garage/config/garages.lua`;
  er muss dorthin zeigen, wo te_garage wirklich liegt — ein falscher Pfad schreibt ohne Fehler eine Datei, die niemand
  lädt. Nach dem Erzeugen startet *Script neu starten* te_garage auf dem Testserver neu; Garagen werden nur beim Start
  gelesen. Ein Update von te_garage behält die erzeugte `garages.lua` (eine vorhandene Datei gilt
  weiter). `config/garages.local.lua` fasst das Panel nicht an, sie würde seine Garagen danach ändern — mit diesem
  Modul also weglassen.
- **Flotte** (`fleet`, Recht `canManageFleet`): Job-Fahrzeuge (`owner = 'job:<name>'`), auch als Reiter auf der
  Job-Seite. Schreibt **direkt und sofort** in die Fahrzeugtabelle des Hauptservers (kein Entwurf, kein Neustart), mit
  den Namen der [Zuordnung der Game-Datenbank](game-database.md) (ESX `owned_vehicles`, QBCore/Qbox `player_vehicles`).
  Braucht die Spalten, die te_garage beim Start anlegt (`owner`, `min_grade`, …); ohne sie sagt die Seite das und legt
  nichts an. Die Grenzen unter *Einstellungen → Betrieb* (`fleet.max-per-add`, `fleet.plate-prefix-max-length`,
  `fleet.plate-digits`) spiegeln `Config.FleetMaxPerAdd`, `Config.FleetPlatePrefixMaxLen` und `Config.FleetPlateDigits`
  von te_garage: beide zusammen ändern.

Die Zuordnung der Game-Datenbank hat ein Skript-Profil `te_garage` (Garage, Abschlepp-Details, Kennzeichen in Favoriten
und Hallen-Stellplätzen); es greift, sobald te_bridge te_garage als laufend meldet.

## Hinweise

- **Auszahlung in te_transport**: Die Bank nimmt eine Lieferung nur an, solange der Transporter im Umkreis
  `DeliveryVehicleRadius` steht. Eine Tour mit lauter leeren Stationen bringt den Startwert (`Levels[0]`); eine Tour, bei
  der die Stationen nicht angefahren wurden, lässt sich an der Bank beenden, bringt aber nichts.
- **te_transport** liefert kein Kartenbild mit. Ohne Bild zeichnet der Routenplaner die Orte auf einem neutralen Raster
  und legt jede Station und Bank, solange er offen ist, als Blip auf die Karte im Pausenmenü. Ein eigenes Bild kommt
  nach `html/assets/` und als eigene Zeile in `files` der `fxmanifest.lua`, eingestellt über `Config.Map` (siehe README).
- **te_transport mit te_banking**: Steht der Angestellte von te_banking an einem Abgabepunkt (sechs der sieben
  Standard-Banken), hängt te_transport seine Optionen an ihn statt einen zweiten hinzustellen; ohne te_banking bringt
  es seinen eigenen mit.
- **Koffer in te_transport**: Immer nur ein Koffer ist in jemandes Händen. Einsteigen in den Transporter verstaut ihn,
  andere Fahrzeuge sind gesperrt; nach Tod, Trennung oder mehr als `Config.CaseRange` (150 m) Abstand zum Transporter
  liegt er wieder dort, wo er herkam. Jedes Mitglied mit dem Rang kann Koffer herausnehmen und abgeben.
- **te_carsteal** zahlt standardmäßig Schwarzgeld (`Config.PayoutAccount`). Frameworks ohne Schwarzgeld (QBCore, Qbox)
  brauchen `'cash'` oder `'bank'`. Die Admin-Befehle `/carsteal` (`/autodiebstahl`) und `/carstealpoint`
  (`/autodiebstahlpunkt`) brauchen die ACE `command.<englischer Name>`.
- **Befehle** haben je Sprache (`Locale`) einen Namen; der englische gilt immer, eine ACE heißt immer
  `command.<englischer Name>`. Deutsche Namen: te_garage `/impound` = `/beschlagnahmen`, `/givekey` = `/schluesselgeben`,
  `/removekey` = `/schluesselnehmen`; te_transport `/transport` = `/werttransport`; te_carsteal siehe oben;
  te_mechanic `/engine` = `/motor`, `/roadsiderepair` = `/notreparatur`, `/inspectionsticker` = `/pruefplakette`,
  `/uifix` = `/fensterfix` (vollständige Liste im README). Befehle, die es nur für eine Taste gibt
  (`+garage_togglelock`, `+tenitro`, `teneon` …), behalten einen festen Namen, damit die Tastenbelegung der Spieler
  einen Sprachwechsel übersteht. Eigene Namen stellst du je Resource in `Config.Commands` ein (Schlüssel ist der
  englische Name, `false` schaltet einen Befehl ab): [Befehlsnamen](bridge.de.md#befehlsnamen). Der Debug-Befehl
  `/mechanic_stock` von te_mechanic (nur mit `Config.Debug`) braucht die ACE `command.mechanic_stock`.
- **te_garage** arbeitet auf der Fahrzeugtabelle des Frameworks (Namen von te_bridge). Unter QBCore/Qbox legt es an
  `player_vehicles` eine Spalte `owner` an und füllt sie aus `citizenid`; Job-Flotten stehen dort als `job:<name>`.
  Fahrzeuge von vor te_garage oder anderswo gekauft: siehe [Auf einem bestehenden Server installieren](#existing-server).
  Garagenhallen nutzen die Innenräume von `bob74_ipl`, wenn es läuft. Schlüssel für andere Skripte: te_bridge-Bereich
  `keys` (te_garage ist eingebauter Anbieter).
  Abschleppgebühren und Hallenpreise kommen aus den Einstellungen, mit laufendem te_economy aus dessen Preiskatalog.
  Admins mit der ACE `te_garage.halls` finden das Layout-Werkzeug der Hallen unter `/teadmin` (Admin-Werkzeuge von
  te_bridge, mit te_staff auch dort); der Reiter Flotte braucht `te_garage.fleet`. Fahrzeuge unter den deutschen
  Garagen-Schlüsseln älterer Beispieldateien wechseln beim ersten Start von selbst auf die englischen, außer dein
  `Config.Garages` nutzt den alten Schlüssel noch (Liste in der README). Seine Debug-Zeilen (F8-Konsole der Spieler
  in der Nähe eines Fahrzeugs, zusätzliche Zeilen in seiner Log-Datei) kommen nur mit `Debug = true`, Standard aus.
- **te_mechanic** bringt eine Werkstatt auf der unveränderten GTA-V-Karte mit: `mechanic` („Airfield Garage“) auf dem
  Vorfeld des Sandy Shores Airfield, mit jeder Stationsart (Bühnen für Autos, LKW und Motorräder, Lackierkabine,
  Leistungsprüfstand, Platz für Flugzeuge). Ihr Job ist `mechanic` (unter ESX mit `install/jobs/esx.sql` anlegen), ihre
  Punkte hängen an einem `anchor`: wer den Anker verschiebt, verschiebt die ganze Werkstatt. Die bisherigen Standards
  `bennys`, `peters` und `deadframe` brauchen eine passende Gebäude-Karte und sind jetzt Beispiele in
  `config/workshops.example.lua`; wer eine davon nutzte, übernimmt sie mit demselben Schlüssel in `config/config.lua`,
  Aufträge, Lager und Firmenkonto bleiben (README → The default workshop).
- **te_mechanic neu starten**, ebenso te_bridge oder te_garage, die es mitnehmen, nur, wenn kein Spieler verbunden ist,
  sonst mit dem nächsten Server-Neustart: ein Client, der die gestreamten Props geladen hat, benutzt sie noch, während
  die Resource sie entlädt, und das Spiel kann abstürzen, auch weit weg von einer Werkstatt. Chamäleonlacke sind nach so einem Neustart weiß, bis der Spieler neu verbindet.
- **te_mechanic** kommt mit seinen Werkstatt-Props, 3D-Modellen von Inaarix
  ([forum.cfx.re/u/inaarix](https://forum.cfx.re/u/inaarix/summary)), mit Erlaubnis des Autors als Open Source
  veröffentlicht; bitte bei Weiterverwendung den Credit behalten. Die Item-Bilder sind nicht dabei. Alle Modellnamen
  stehen in `Models` seiner Einstellungen, eigene Modelle sind also möglich. Die Daten der 16 Chamäleonlacke sind dabei; sie stammen aus
  [BJDevelopes/esx-chameleonpaint](https://github.com/BJDevelopes/esx-chameleonpaint) und bleiben unter der GPL-3.0
  (Einzelheiten im README und in [THIRD_PARTY_NOTICES.md](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md)). Die Abrechnung bucht vom Bankkonto des Kunden, sonst bar, und schreibt dem
  Firmenkonto nur gut, was wirklich abgebucht wurde (`society`); der Kunde zahlt höchstens, was er zugesagt hat (eigener
  Auftrag, angenommener Kostenvoranschlag), wer offline ist, wird später oder beim Abholen abgerechnet. Ab 10.000 $ Auftragswert wird beim Bestellen oder Annehmen eine Anzahlung vom Bankkonto abgebucht (`Pricing.deposit`, Standard: Kosten der Teile); sie zählt zur Rechnung, ohne Deckung gibt es keinen Auftrag. Ein Auto in Verwahrung geht zurück, sobald die zugesagte Arbeit bezahlt ist; Arbeit, der der Kunde nie zugestimmt hat, hält es höchstens 48 Stunden fest (`Custody.reclaimFreeAfterHours`). Hat der Kunde zugestimmt (eigener Auftrag, angenommener Kostenvoranschlag, Abschleppen), hat die Werkstatt im Dienst einen Schlüssel für sein Auto, bis der Auftrag zu Ende ist; es lässt sich also ohne Schlüsselübergabe in der Werkstattgarage parken. Nach dem Abrechnen behält sie ihn noch 15 Minuten oder bis das Auto eingeparkt ist (`Custody.keyGraceMinutes`, 0 = gar nicht); das eingeparkte Auto kann der Kunde sofort abholen. Ein Auftrag, den der Mechaniker allein anlegt, gibt keinen. te_garage ist Pflicht (steht in `dependencies` des Manifests; danach starten), te_hud,
  te_economy und te_phone sind optional (ohne te_hud keine Fahrzeuganzeige und kein Fortschrittsbalken), te_staff
  braucht es nie. `/admintuning` steht als Admin-Werkzeug in `/teadmin` (bzw. im Reiter Fahrzeuge von te_staff neben *Full Tunen*, wenn es läuft;
  ACE `command.admintuning`, dazu optional ein te_staff-Recht über `AdminTuningStaffRight`). Standardmäßig (`Config.Protection.enabled = true`) macht
  es Wachs und Versiegelung selbst, te_carwax ist dann überflüssig und darf nicht daneben laufen (aus der `server.cfg`
  nehmen; nur wer te_carwax behalten will, setzt `Protection.enabled = false`); ebenso nicht neben `rcore_tuning`.
  te_economy ist optional: ohne es kommen alle Preise aus den Einstellungen. Wachs und Versiegelung sind die Items von
  te_carwax (`car_wax`, `paint_sealant`), die Lachgasflasche ist `nos_bottle`; ältere Versionen nutzten deutsche Namen,
  te_mechanic stellt sie in seinen Werkstattlagern auf die neuen um (README → Items).
- **te_carwax**: Garagen-Skripte, die nach dem Ausparken den Schmutzstand zurücksetzen, können
  `te_carwax:client:onTakeOut` und `te_carwax:server:syncOnTakeOut` auslösen, damit der Schutz hält.
