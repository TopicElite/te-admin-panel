# Charaktere

Unter **FiveM-Daten** siehst du die Spielerdaten aus der Datenbank des FiveM-Servers: Charaktere, ihre Fahrzeuge,
Lager und Handys. Mit den passenden Rechten korrigierst du dort Daten, ohne selbst im Spiel zu sein.
Unter der Überschrift der Seiten Charaktere, Fahrzeuge und Lager nennt das Panel den Server, aus dessen
Spiel-Datenbank es liest: immer den Hauptserver. Um die Charaktere eines anderen Servers anzusehen, macht
ein Administrator ihn vorübergehend zum Hauptserver (Einstellungen → Server, [Aufgaben](../servers.de.md#aufgaben))
und gibt die Rolle danach zurück.

Spiel-Datenbank es liest: den Hauptserver. Gibt es mehrere Server, zeigt **Spieldaten von … Wechseln** stattdessen
die Daten eines anderen Servers, nur für dich und bis zur Abmeldung; Änderungen auf diesen Seiten gehen dann auch an
diesen Server, und oben auf jeder Spieldaten-Seite steht eine Warnung mit **Zurück zum Hauptserver**. Ein
Charakter, Fahrzeug oder Lager nennt seinen Server unter der Überschrift, und **Zurück zum Hauptserver** bleibt dort
auf derselben Seite.

!!! warning "Eingriffe ins Spielgeschehen"
    Jede Änderung wirkt direkt im Spiel. Handle nur auf Anfrage oder mit klarem Grund, etwa einem Ticket oder
    einem nachgewiesenen Bug.

Jede Änderung an einem Charakter oder seinen Fahrzeugen (Name, Geburtsdatum, Jobs, Items, Einparken, Verlegen,
Kennzeichen, Bundle …) landet automatisch als **Notiz in der Akte** des Spielers, mit altem und neuem Wert und
deinem Namen.

## Charakterliste { #character-list data-rights="canViewFiveMCharacterDetails" }

1. Öffne **FiveM-Daten → Charaktere**.
2. Suche über **Vorname**, **Nachname**, **Job** oder **Lizenz-Hash oder Kennung** (Teil der Lizenz oder der
   Kennung, bei QBCore/Qbox die `citizenid`) und klicke **Suchen**.
   Ein Spieler kann mehrere Charaktere haben; `#1`, `#2` … ist die Nummer des Charakters, die Spalte **Kennung**
   zeigt die Kennung.
3. Die Liste zeigt Job, Gang (nur wenn der Server Gangs liefert), Status (z. B. tot) und wann der Charakter zuletzt gesehen wurde. Ein Klick öffnet
   das Charakterprofil.

!!! tip "Über den Spieler suchen"
    Kennst du nur den Discord-Namen, öffne die Akte des Spielers (siehe [Spieler](players.md#player-file)). Im
    Reiter **Charaktere** stehen alle seine Charaktere.

## Das Charakterprofil { #profile data-rights="canViewFiveMCharacterDetails" }

Oben stehen Name, Nummer und Identifier des Charakters, daneben je nach Recht die Knöpfe:

| Knopf | Wohin |
|---|---|
| **Zum User** | Akte des Spielers, dem der Charakter gehört |
| **Handy** | Handy-Apps des Charakters (siehe [unten](#phone-apps)) |
| weitere Knöpfe | Seiten von Skript-Modulen zu dieser Figur (Tablet, Wirtschaft …), jeweils nur mit Modul und Recht |
| **Bundle vergeben** | Erstattung (siehe [unten](#bundle)) |
| **Charakter löschen** | siehe [unten](#delete-character) |

Darunter drei Spalten:

| Bereich | Inhalt |
|---|---|
| **Inventar** | Alle Items mit Menge, durchsuchbar über **Item suchen** |
| **Charakter-Daten** | Status (Online/Offline), Vorname, Nachname, Geburtstag, Telefon, aktiver Job mit Rang, Gang (falls vorhanden), Bargeld, Bankkonto, Schwarzgeld (nur, wo der Server es als Geld führt, nicht bei QBCore/Qbox), zuletzt gesehen |
| **Fahrzeuge** | Kennzeichen, Modell und Status (Eingeparkt, Ausgeparkt, Beschlagnahmt). Ein Klick auf die Zeile klappt Kofferraum und Handschuhfach auf, das Kennzeichen führt zur Fahrzeugseite |

Weiter unten folgen die Blöcke **Jobs** (alle Anstellungen), **Lager** (mit eigenem Recht) und
**Vergebene Bundles**.

## Charakterdaten bearbeiten { #edit data-rights="canViewFiveMCharacterDetails" }

Bearbeitet wird über das Stift-Symbol **✎** neben dem Feld oder über die Knöpfe in den Blöcken. Ist ein Knopf
ausgegraut und zeigt „Char ist Online!“, muss der Charakter erst ausloggen.

### Name ändern { #name data-rights="canChangeNameForFiveMCharacter" }

1. Klicke neben **Vorname** oder **Nachname** auf **✎**.
2. Trage **Vorname** und **Nachname** ein und klicke **Speichern**.

!!! note
    Ändere Namen nur auf Anfrage des Spielers oder auf Anweisung, und prüfe, ob der neue Name euren Namensregeln
    entspricht.

### Geburtsdatum ändern { #birthdate data-rights="canChangeBirthdateForFiveMCharacter" }

1. Klicke neben **Geburtstag** auf **✎**.
2. Wähle das **Neue Geburtsdatum** und klicke **Speichern**.

Hat der Charakter ein Tinder-Profil auf dem Handy, bekommt es das neue Datum automatisch mit.

### Telefonnummer ändern oder Handy entfernen { #phone-number data-rights="canChangePhoneNumberForFiveMCharacter" }

Das gilt für das Handy aus `lb-phone`; ohne es (z. B. QBCore/Qbox mit eigener Telefonnummer) erscheinen die Knöpfe
nicht. Ein eigenes Handy-Skript (Skript-Modul Handy & Tablet) ändert die Nummer auf seiner eigenen Seite.

Der Charakter muss **offline** sein, und der Spieler darf auch mit keinem anderen Charakter im Spiel sein.

1. Klicke beim Feld **Telefon** auf **✎**.
2. Lass **Neue Nummer** leer, damit eine freie Nummer vergeben wird, oder trage eine Wunschnummer ein (nur
   Ziffern, auch kurze Nummern sind möglich).
3. Lass **Zugehörige Datensätze mitnehmen** angehakt: Kontakte, Chats, Anrufe, Fotos, Wallet und Social-Media-Konten
   ziehen auf die neue Nummer um. Abgehakt startet das Handy leer, alles Bisherige wird gelöscht.
4. Klicke **Nummer ändern**.

Über das rote **✕** daneben entfernst du das Handy ganz, samt allen Inhalten. Zur Bestätigung tippst du die
aktuelle Nummer ein und klickst **Handy entfernen**. Der Charakter bekommt im Spiel ein neues Handy.

!!! note
    Vor jeder dieser Aktionen schreibt das Panel ein SQL-Backup. Kontakte und Sperren *anderer* Spieler behalten
    bewusst die alte Nummer; sie erfahren den Wechsel also nicht automatisch.

### Erstatten: Bundle vergeben { #bundle data-rights="canGiveBundleToFiveMCharacter" }

Der Charakter bekommt **ein** Bundle-Item mit den gewählten Items darin. Er öffnet es im Inventar und nimmt den
Inhalt heraus. Das klappt, egal ob er gerade online ist.

1. Klicke oben auf **Bundle vergeben**.
2. Suche Items über Namen oder Label (z. B. `water` oder „Wasser“) und klicke die Kacheln an, auch Waffen,
   Munition und Aufsätze. Unter **Im Bundle** trägst du je Item die Menge ein, höchstens 20 verschiedene Items.
   Eine Waffe belegt beim Herausnehmen je Stück einen eigenen Platz im Inventar.
3. Trage den **Grund** ein (Pflicht, z. B. die Ticketnummer), prüfe die Zusammenfassung und bestätige mit
   **Vergeben**.
4. Die Meldung sagt, wie es angekommen ist: **online zugestellt** (sofort im Inventar) oder
   **offline ins Inventar gelegt** (liegt beim nächsten Login bereit). Passt das Bundle nicht mehr ins Inventar,
   wird nichts vergeben und der Grund steht in der Meldung.

!!! warning "Nichts doppelt erstatten"
    Jede Vergabe steht im Block **Vergebene Bundles** und als Notiz in der Akte. Schau dort nach, bevor du
    erstattest. Meldet das Panel „Ausgang unbekannt“, wiederhole **nicht** einfach, sondern prüfe erst im Spiel,
    ob das Bundle schon da ist.

### Jobs { #jobs data-rights="canChangeJobForFiveMCharacter" }

Ein Charakter kann mehrere Anstellungen haben; eine davon ist der **aktive** Job. Der Block **Jobs** zeigt je
Anstellung Rang, Einstellungsdatum, Dienstzeit und wann der Charakter zuletzt im Dienst war. Die Marke
**suspendiert** heißt: im Multijob-Skript gesperrt, mit diesem Job kein Dienst möglich. Spalten, die der Server nicht
führt, fehlen.

| Aktion | So geht's |
|---|---|
| Job hinzufügen | **+ Job hinzufügen**, **Job** und **Rang** wählen, **Hinzufügen** |
| Rang ändern | **Rang** in der Zeile, **Neuer Rang** wählen, **Speichern** |
| Aktiven Job wechseln | **Aktiv setzen** in der Zeile |
| Anstellung entfernen | **Entfernen** in der Zeile. War es der aktive Job, fällt der Charakter auf den Standard-Job zurück |

Zeigt eine Zeile **⚠ abweichend**, passt der gespeicherte Rang des aktiven Jobs nicht zur Anstellung. Korrigiere
ihn über **Rang**.

!!! note
    Jobs ändert das Panel über den FiveM-Server, auch wenn der Charakter online ist. Ist der Server nicht
    erreichbar, ändert sich nichts. Steht statt der Liste ein Hinweis auf die Datenbank-Zuordnung, muss ein
    Administrator die Anstellungen dort einrichten.

### Fraktionssperre { #faction-ban data-rights="canChangeJobForFiveMCharacter" }

Mit dem Modul **Jobs** (Resource `te_jobs`) steht in der Akte, ob der Charakter eine **Fraktionssperre** hat
und bis wann: mit dem Modul **Multijob** im Block **Jobs**, sonst für sich an derselben Stelle. Solange sie läuft, bekommt er keinen Job eines Fraktions-Typs (Standard: Staatlich und Illegal): wer
ihm einen gibt, setzt ihn damit nicht durch, `te_jobs` stellt ihn sofort auf den Standard-Job zurück. Die Zeile neben
der Sperre nennt die Typen.

- **Setzen:** Dauer bei **Tage** eintragen (1–365, Vorschlag 5, sofern die [Spielregeln](jobs-world.md#rules) nichts
  anderes sagen) und **Fraktionssperre setzen** klicken.
- **Aufheben:** **Fraktionssperre aufheben** klicken und bestätigen.

Sind Fraktionssperren in den Spielregeln ausgeschaltet oder läuft `te_jobs` nicht, fehlt der Block.

Das geht nur über den FiveM-Server. Ist er nicht erreichbar, wird nichts geändert.

Das Feld **Gang** erscheint nur, wenn der Server für den Charakter eine Gang liefert (ESX kennt keine), und zeigt Gang und Rang nur an. Ändern lässt es sich im Panel nicht, das geht im Spiel.

### Item aus dem Inventar entfernen { #remove-item data-rights="canRemoveItemForFiveMCharacter" }

Der Charakter muss **offline** sein.

1. Klicke im **Inventar** auf das Item.
2. Gib die **Anzahl** an und klicke **Entfernen**.

!!! warning
    Entfernen lässt sich nicht rückgängig machen. Musst du etwas zurückgeben, nimm ein [Bundle](#bundle).

### Charakter löschen { #delete-character data-rights="canDeleteFiveMCharacter" }

Löscht **alle** Daten des Charakters aus der Datenbank des FiveM-Servers, auch Handy, Kontakte und
Social-Media-Konten. Der Charakter und der Spieler müssen offline sein.

1. Klicke oben auf **Charakter löschen**.
2. Unter **Fahrzeuge aufbewahren** hakst du Fahrzeuge an, die der Spieler behalten soll (etwa mit Echtgeld
   gekaufte). Hat ein Admin ein Kennzeichen-Muster eingestellt (Einstellung `characters.delete.keep-plate-pattern`),
   sind passende Fahrzeuge schon vorausgewählt. Alle anderen Fahrzeuge werden gelöscht.
3. Tippe zur Bestätigung Vor- und Nachnamen ein und klicke **Unwiderruflich löschen**.

Vor dem Löschen schreibt das Panel ein SQL-Backup; in der Akte entsteht eine Notiz mit dem Dateinamen.

### Aufbewahrte Fahrzeuge zuweisen { #kept-vehicles data-rights="canDeleteFiveMCharacter" }

Aufbewahrte Fahrzeuge aus gelöschten Charakteren desselben Spielers stehen bei jedem seiner Charaktere unter
**Gestashte Fahrzeuge**. **Zuweisen** gibt das Fahrzeug diesem Charakter; es verschwindet dann aus der
Aufbewahrung.

## Spieler kicken { #kick data-rights="canKickFiveMPlayer" }

Den Kick gibt es nicht auf der Charakterseite, sondern in der Akte des Spielers, Reiter **Charaktere**, Knopf
**Kick** (siehe [Spieler](players.md#fivem-account)). Der Spieler fliegt sofort vom Server, ist aber nicht
gebannt. Der Reiter erscheint nur bei Spielern mit FiveM-Konto und mindestens einem Charakter, und der Spieler muss
online sein.

## Fahrzeuge { #vehicles data-rights="canViewFiveMCharacterDetails" }

### Fahrzeugliste { #vehicle-list }

1. Öffne **FiveM-Daten → Fahrzeuge**.
2. Suche über **Kennzeichen** oder **Besitzer Name**.
3. Die Liste zeigt Modell, Besitzer, Garage und Status. **Details ›** öffnet die Fahrzeugseite.

**Hash … statt eines Modellnamens.** Manche Frameworks (ESX) speichern das Modell nur als Zahl, den Hash des
Modells. Das Panel benennt ihn, wenn die Spiel-Datenbank eine Fahrzeugliste mit diesem Modell hat (zum Beispiel die
von esx_vehicleshop); jedes andere Modell erscheint als **Hash …**, und **—** heißt, es ist kein Modell gespeichert
oder zugeordnet. Ein Hinweis über der Fahrzeugliste, dem Fahrzeug und den Fahrzeugen eines Charakters (auch in der Spielerakte) sagt,
was zutrifft; Administratoren richten die Namen auf der
Datenbank-Seite des Servers ein (**Einstellungen → Server → Datenbank**), zum Beispiel mit der Namensspalte eines
Garagen-Skripts.

Hier stehen nur Fahrzeuge, die einem Spieler oder einer Fraktion gehören; kurz gespawnte Fahrzeuge nicht.

### Fahrzeugseite { #vehicle-details }

| Bereich | Inhalt |
|---|---|
| **Fahrzeugdaten** | Kennzeichen, Modell, Garage, Status. Bei beschlagnahmten Fahrzeugen zusätzlich Abschleppgrund, Freigabe und Auslösegebühr. Dazu Karosserie, Motor und Sprit |
| **Besitzer** | Name und Identifier des Charakters, mit Link auf seine Seite |
| **Kofferraum**, **Handschuhfach** | Inhalt mit Menge |

### Einparken { #store-vehicle data-rights="canStoreFiveMVehicle" }

Für ausgeparkte Fahrzeuge, etwa wenn eines verbuggt in der Welt steht oder verschwunden ist.

1. Klicke bei **Status** auf **Einparken** (auch in der Fahrzeugliste des Charakters).
2. Wähle die **Garage**. Hat das Fahrzeug noch keine Garage, musst du eine wählen, sonst wäre es nirgends abholbar.
3. Bestätige mit **Einparken**.

Steht das Fahrzeug noch in der Welt, entfernt es der FiveM-Server dort. Beschlagnahmte Fahrzeuge lassen sich
nicht einparken.

### Verlegen { #transfer-vehicle data-rights="canStoreFiveMVehicle" }

**Verlegen** bei **Garage** stellt ein eingeparktes Fahrzeug in eine andere Garage, die zu seinem Fahrzeugtyp
passt. Für Fahrzeuge einer Fraktionsflotte verlangt das Garagen-Modul stattdessen sein Flotten-Recht.

### Items aus Kofferraum oder Handschuhfach entfernen { #vehicle-items data-rights="canRemoveItemForFiveMCharacter" }

Nur bei eingeparkten oder beschlagnahmten Fahrzeugen: Item anklicken, **Anzahl** angeben, **Entfernen**.

### Kennzeichen ändern { #plate data-rights="canChangePlateForFiveMVehicle" }

Nur bei eingeparkten, nicht beschlagnahmten Fahrzeugen.

1. Klicke bei **Kennzeichen** auf **Ändern**.
2. Trage das **Neue Kennzeichen** ein: höchstens 8 Zeichen (oder die kürzere Länge aus den
   Kennzeichen-Einstellungen des Servers), Buchstaben, Ziffern und Leerzeichen. Ob es frei ist, prüft das Panel beim Tippen.
3. Darunter siehst du, wo das alte Kennzeichen überall steht. Alle Fundstellen werden mit umgestellt
   (Kofferraum, Handschuhfach, Tuning, Werkstatt-Aufträge …), außer denen, die ein Admin unter
   **Einstellungen → Server → Datenbank → Kennzeichen** abgewählt hat; sie sind mit „bleibt auf dem alten Kennzeichen“
   markiert.
4. Klicke **Kennzeichen ändern** und tippe zur Bestätigung das alte Kennzeichen ein.

Vorher schreibt das Panel ein SQL-Backup; schlägt etwas fehl, bleibt alles beim Alten.

### Fahrzeug löschen { #delete-vehicle data-rights="canDeleteFiveMVehicle" }

Entfernt das Fahrzeug endgültig, samt allem, was an seinem Kennzeichen hängt: Tuning, Werkstatt-Aufträge,
Beschlagnahmung, Parkplatz und Ähnliches.

1. Klicke oben auf **Fahrzeug löschen**.
2. Das Panel zeigt, wo das Kennzeichen überall steht. Einträge kannst du abwählen, etwa wenn dasselbe Kennzeichen
   in einer anderen Tabelle zu einem anderen Fahrzeug gehört (Kennzeichen sind nicht über alle Systeme eindeutig).
   Was der Server beim Kennzeichenwechsel stehen lässt (Kennzeichen-Einstellungen), ist vorab abgewählt.
3. Klicke **Endgültig löschen** und tippe zur Bestätigung das Kennzeichen ein.

!!! note
    Ein ausgeparktes Fahrzeug entfernt vorher der FiveM-Server aus der Welt; ist er nicht erreichbar, wird nichts
    gelöscht. Vorher schreibt das Panel ein SQL-Backup, schlägt etwas fehl, bleibt die Datenbank unverändert.
    Fahrzeugschlüssel in Inventaren und Lagern bleiben liegen.

## Verbindungshistorie { #connection-history data-rights="canViewFiveMPlayerActivity" }

Unter **Aktivitäten → FiveM** siehst du, wer in den **letzten 8 Stunden** den Server betreten oder verlassen hat:
**Spieler online/offline** (Verbindung) und **Character online/offline** (Charakter gewählt bzw. verlassen), mit
Uhrzeit, Spieler und FiveM-Name samt Server-ID. Neue Ereignisse erscheinen ohne Neuladen.

!!! tip
    Untersuchst du einen Vorfall, notiere dir die Uhrzeit und schau, wer zu der Zeit online war. Für ältere
    Zeiträume nimm den Reiter **Aktivitäten** in der Akte des Spielers (siehe [Spieler](players.md#activity)).

## Lager { #stashes data-rights="canViewFiveMStashes" }

Unter **FiveM-Daten → Lager** findest du alle Lager des Inventar-Skripts (`ox_inventory`, `qb-inventory`):
persönliche Lager von Charakteren ebenso wie geteilte Lager von Fraktionen und Firmen. Inventar, Kofferräume und
Handschuhfächer stehen auf der Charakter- bzw. Fahrzeugseite; bei `qb-inventory` zusätzlich hier als
`trunk-<Kennzeichen>` und `glovebox-<Kennzeichen>`.

1. Suche über **Lagername**, **Besitzer Name** oder **Enthält Item (exakter Name)**. Beim Item muss der interne
   Name stehen, z. B. `black_money`.
2. Über **Besitzer** grenzt du ein: **Nur mit Charakter** oder **Nur geteilte Lager**.
3. **Details ›** zeigt den Inhalt. Gehört das Lager einem Charakter, kommst du von dort auf seine Seite; dort
   zeigt der Block **Lager** umgekehrt alle Lager des Charakters.

!!! note
    Die Seite zeigt den zuletzt gespeicherten Stand (**Gespeichert**). Wird ein Lager gerade im Spiel benutzt,
    kann es dort schon anders aussehen; gespeichert wird alle paar Minuten.

### Item aus einem Lager entfernen { #stash-remove-item data-rights="canRemoveItemFromFiveMStash" }

1. Öffne das Lager und klicke auf das Item.
2. Gib die **Anzahl** an und klicke **Entfernen**.

Ist das Lager im Spiel gerade geladen, entfernt der FiveM-Server das Item dort sofort; die Seite zeigt es noch,
bis das Spiel gespeichert hat. Ist es nicht geladen, verschwindet es direkt. Die Meldung sagt dir, welcher Fall
es war.

!!! warning
    Entfernen lässt sich nicht rückgängig machen. Bei Lagern eines Charakters entsteht eine Notiz in der Akte; bei
    geteilten Lagern gibt es keine Akte, notiere dir dort selbst, was du entfernt hast und warum.

Liegt im Slot inzwischen etwas anderes, wird nichts entfernt: Seite neu laden und erneut wählen. Meldet das Panel,
der Server kenne die Funktion noch nicht, geht es erst nach dem nächsten Neustart des FiveM-Servers.

## Handy-Apps eines Charakters { #phone-apps data-rights="canViewFiveMCharacterDetails&canViewFiveMPhoneApps" }

Das gilt für das Handy aus `lb-phone`. Auf der Charakterseite führt der Knopf **Handy** zu den Daten seiner
Handy-Apps; er erscheint nur, wenn der Charakter ein Handy hat. Oben wechselst du zwischen fünf Reitern:

| Reiter | Inhalt |
|---|---|
| **Kontakte** | Adressbuch mit Nummer, E-Mail, Adresse und Favorit. **Gehört zu** zeigt, welchem Charakter die Nummer wirklich gehört |
| **Nachrichten** | Links die 200 neuesten Chats, rechts der gewählte Verlauf mit den 300 neuesten Nachrichten und Anhängen. Chats, die der Spieler gelöscht hat, stehen trotzdem da und sind als ausgeblendet markiert |
| **Social-Konten** | Alle Konten (InstaPic, Birdy, Trendy, DarkChat, Mail), die auf diesem Handy angelegt wurden oder dort angemeldet sind, dazu das Tinder-Profil |
| **Wallet & Krypto** | Krypto-Bestände und Buchungen der Wallet-App. Den Kontostand selbst zeigt die Charakterseite |
| **Fotos** | Galerie, 48 je Seite; ein Klick öffnet das Bild groß |

!!! warning "Datenschutz"
    Hier liest du private Chats. Schau nur hinein, wenn ein Support-Fall es verlangt.

### Handy-Daten ändern { #phone-apps-edit data-rights="canEditFiveMPhoneApps" }

Du kannst:

- Kontakte anlegen, ändern und löschen,
- Nachrichten ändern oder löschen (alle im Chat sehen die Änderung),
- bei Konten Anzeigename, Bio, Verifiziert-Haken und „Privat“ setzen, ein Konto auf diesem Handy abmelden und
  **Passwort zurücksetzen**, etwa wenn sich ein Spieler ausgesperrt hat,
- Tinder-Profil, Krypto-Bestände, Wallet-Buchungen und Fotos ändern bzw. löschen.

!!! warning "Nur offline"
    Ändern geht erst, wenn der Charakter ausgeloggt ist; das Handy eines eingeloggten Charakters hält seine Daten
    im Speicher. Benutzernamen lassen sich nicht ändern, Konten nicht löschen.

Vor jeder Änderung schreibt das Panel ein SQL-Backup (der Dateiname steht in der Meldung), und in der Akte
entsteht eine Notiz. Ein gelöschtes Foto verschwindet aus der Galerie, die Datei beim Bild-Hoster bleibt. Ein neues
Passwort teilst du dem Spieler selbst mit; einsehen lässt es sich danach nicht mehr.
