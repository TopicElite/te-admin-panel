# Administration

Diese Seite ist für Admins und Teammitglieder mit Verwaltungsrechten: wo im Panel welche Grundeinstellung liegt und
worauf du achten musst. Wie das Panel installiert und betrieben wird, steht auf den Betreiber-Seiten der
Dokumentation; dorthin verweisen die Links.

!!! warning "Mit Bedacht ändern"
    Einstellungen, Gruppen und Security wirken sofort. Ein Fehler kann im schlimmsten Fall den Zugang zum Panel
    oder zum Spielserver sperren. Notiere dir vor größeren Änderungen die alten Werte und sprich sie im Team ab.

## Überblick { #overview }

| Wo | Was | Recht |
|---|---|---|
| **Einstellungen** (Seitenleiste) | Erscheinungsbild, Spiel-Oberfläche, Discord, Anmeldung, Betrieb, Server, Integrationen, Module, Protokoll, Führung | Admin |
| **Administration → Tool-Gruppen**, **IC-Menü-Gruppen**, **FiveM-Gruppen**, **FiveM-Rechte** | Rechte-Gruppen, siehe [Gruppen](groups.md) | je eigenes Recht |
| **Vorlagen → Sanktions-Vorlagen**, **ACE-Vorlagen** | Vorlagen, siehe [Gruppen](groups.md#sanction-templates) | je eigenes Recht |
| **Administration → Quick-Links** | Links im Dashboard | `canManageQuickLinks` |
| **Administration → API-Tokens** | Tokens aller Teammitglieder, siehe [API-Tokens](api-tokens.md) | Admin |
| **Administration → Grafana-Gruppen** | wer in Grafana welche Logs sieht | `canManageGrafana` |
| **Administration → Security-Whitelist**, **Konfiguration → Security**, **Konfiguration → CheaterStats** | Schutz beim Verbinden | Security-Rechte |
| **Administration → Ticket-Konfiguration**, **Discord-Community**, **Discord-Logs** | siehe [Discord](discord.md) | je eigenes Recht |
| **Administration → Import** | Daten aus anderen Systemen übernehmen | `canImportData` |
| **Administration → Warteschlangen-Prioritäten** | Warteschlange nach Discord-Rollen | Admin |

Was zu einem abgeschalteten Modul gehört, fehlt in der Seitenleiste.

## Einstellungen { #settings data-rights="admin" }

Unter **Einstellungen** (Seitenleiste, nur für Admins) pflegst du alles, was das Panel für den Betrieb braucht. Die
Bedeutung jeder einzelnen Einstellung steht unter [Konfiguration](../configuration.md).

### Reiter { #settings-tabs }

| Reiter | Was steht dort? |
|---|---|
| **Führung** | Die Einrichtung Schritt für Schritt, siehe [Einrichtungs-Führung](#setup-guide). |
| **Erscheinungsbild** | Systemsprache, Name und Bilder des Panels, siehe [Erscheinungsbild](#appearance). |
| **Spiel-Oberfläche** | Aussehen der Oberflächen im Spiel: Akzentfarbe, Schrift, Ecken, Bewegung, Leuchten, Flächen, Logo, Größe, Währung und Zahlenformat, dazu die **Interaktion** (Target-Skript oder Tasten-Hinweis `[E]`). Jedes Feld ist freiwillig; leer heißt, der Spielserver behält seinen eigenen Wert. Die Akzentfarbe wählst du im Farbfeld neben dem Textfeld oder tippst sie als `#rrggbb`; **Panel-Akzent übernehmen** übernimmt die Akzentfarbe des Panels. Mehr unter [Konfiguration](../configuration.md#game-ui). |
| **Discord** | Unterreiter **Bot und Zuordnung**: Bot-Token, Server-ID, Zustand der Verbindung, **Diese Instanz sendet an Discord**, **Whitelist erforderlich**, **Discord-Mitgliedschaft erforderlich** (Spieler müssen auf dem Discord-Server sein; standardmäßig an) und wofür welche Rollen und Kanäle dienen. Rollen und Kanäle wählst du aus Listen, sobald der Bot verbunden ist; was nicht zugeordnet ist, überspringt das Panel. Unterreiter **Vorlagen**: siehe [Discord-Vorlagen](#discord-templates). |
| **Anmeldung** | Client-ID und Client-Secret der Discord-Anmeldung, die Owner und die weiteren Login-Anbieter. Ändern dürfen nur Owner; Admins sehen den Reiter gesperrt. |
| **Betrieb** | Aufbewahrung der Deploy-Backups, Inventar-Grenzen und die **Suche nach neuen Versionen** mit **Jetzt prüfen**. Ist eine neuere Version erschienen, zeigt das Dashboard Ownern und Admins einen Hinweis; **Ausblenden** gilt bis zur nächsten Version. Dieselbe Karte listet neuere Versionen von Resources, die te_bridge auf den Spielservern gefunden hat. Mit dem Startskript einer JAR-Installation spielt der Owner das Panel-Update dort mit **Jetzt einspielen** ein; **Panel-Updates mit einem Klick** schaltet das ab oder lässt Patch-Releases zusätzlich in einer gewählten Stunde von selbst einspielen. |
| **Item-Bilder** | Woher die Bilder der Items kommen (Panel, eigener Webserver oder `ox_inventory`) mit **Verbindung testen**. |
| **Server** | Die FiveM-Server mit Dateizugriff, txAdmin, Game-Datenbank und Bridge, jeweils mit **Verbindung testen**, dazu die Aufgaben **Arbeitsserver** und **Standard-Ziel**. Mehr unter [Server](../servers.md) und [Game-Datenbank](../game-database.md). |
| **Integrationen** | Grafana, Twitch, Plane, CheaterStats, Roadmap und Website: je Dienst Modul-Schalter, Zugänge und **Verbindung testen**, siehe [Integrationen](../integrations.md). |
| **Module** | Funktionen an- und abschalten, siehe [Module](#modules). |
| **Protokoll** | Wer wann welche Einstellung, Discord-Zuordnung, welches Modul, welchen Server, welche Rechte oder welches Admin-Recht geändert und wen gesperrt hat, mit altem und neuem Wert, dazu Ersteinrichtung und Wiederherstellung. Mitglieder und Gruppen stehen mit Namen, Rechte mit ihrer Beschriftung. Nur lesbar. |

### Geheime Werte { #secrets }

Schlüssel und Passwörter speichert das Panel verschlüsselt und zeigt sie nie wieder an. Du siehst nur „gesetzt“ und
wann und von wem sie zuletzt geändert wurden. Ein leeres Feld lässt den Wert unverändert; **Leeren** löscht ihn.
Ein leeres normales Feld setzt dagegen auf den Standard zurück. Im Protokoll steht bei Geheimnissen nur „geändert“.

!!! warning
    Falsche Werte unter **Server** oder **Discord** trennen das Panel vom Spielserver bzw. von Discord. Notiere die
    alten Werte vorher.

## Einrichtungs-Führung { #setup-guide data-rights="admin" }

Unter **Einstellungen → Führung** geht das Panel der Reihe nach alles durch, was es für den Betrieb braucht. Jeder
Schritt zeigt die passenden Felder, sagt, wozu er dient und was ohne ihn nicht geht. Gespeichert wird über dieselben
Formulare wie in den Reitern, mit denselben Prüfungen und demselben Protokoll. Ob ein Schritt erledigt ist, liest
die Führung aus den Einstellungen selbst; was du in einem Reiter einstellst, zählt genauso. Mehr für Betreiber unter
[Einrichtungs-Führung](../setup-guide.md).

### Ablauf { #setup-flow }

- Nach dem ersten Login landet ein Owner auf der Führung, solange noch nichts eingerichtet ist. Danach zeigt das
  Dashboard Ownern und Admins die Karte **Einrichtung: x von y**, bis alles erledigt oder übersprungen ist.
- Jeder Schritt hat **← Zurück**, **Überspringen** und **Weiter →**. Ein Fehler beim Speichern erscheint im Schritt
  selbst. Übersprungenes holst du mit **Wieder aufnehmen** zurück.
- Zustände: **offen**, **erledigt**, **übersprungen**, **Problem** (etwas ist eingetragen, funktioniert aber nicht)
  und **wartet** (ein früherer Schritt fehlt, z. B. der Bot).
- Schritte abgeschalteter Module entfallen. Schritte mit **nur Owner** sehen Admins, ändern können sie nur Owner.
- **Führung ausblenden** entfernt die Karte vom Dashboard; die Führung bleibt unter Einstellungen erreichbar.

### Erscheinungsbild { #setup-appearance }

Systemsprache, Name, Kurzname und Community-Name des Panels; Logos, Farben und alles Weitere im Reiter
**Erscheinungsbild**. Ohne eigene Angaben gelten Standardname und Standardbilder. Erledigt, sobald etwas vom Standard
abweicht oder ein Bild hochgeladen ist.

### Module wählen { #setup-modules }

Schalte ab, was dein Server nicht nutzt. Module, die ein eigenes Skript auf dem Spielserver brauchen, sind bei einer
Neuinstallation aus; schalte sie nur ein, wenn das Skript läuft. ESX, QBCore oder Qbox macht keinen Unterschied; ohne
te_staff schaltest du *IC-Menü & FiveM-Rechte*, *Warteschlange* und *Reports aus dem Spiel* aus
([Welche Module für meinen Server](../modules.de.md#recommendation)). Auch Integrationen (Grafana, Twitch, Plane,
CheaterStats) sind aus: Schalte die, die du nutzen willst, hier ein, erst dann erscheint der Schritt *Integrationen*.
Erledigt, sobald einmal ein Modul geschaltet wurde.

### Discord-Bot { #setup-discord-bot }

Bot-Token und Server-ID. Der Schritt erklärt, was im Discord Developer Portal zu tun ist (Token, die Intents
*Server Members* und *Message Content*, Einladungslink mit den nötigen Rechten). Erledigt, sobald der Bot verbunden
ist; scheitert die Verbindung, zeigt der Schritt den Grund als Problem. Im selben Formular steht **Diese Instanz
sendet an Discord**: Nutzt eine zweite Panel-Instanz (z. B. ein Testsystem) denselben Bot, schaltest du ihn dort vor
dem Speichern aus; sie liest dann nur. Beim einzigen Panel bleibt er an.

### Rollen { #setup-discord-roles }

Welche Discord-Rollen als Team zählen und wofür weitere Rollen dienen (Pings, Whitelist, Streamer). Wartet auf den
Bot. Erledigt, sobald eine Team-Rolle gewählt ist; ein Problem, wenn **Whitelist erforderlich** an ist, die Prüfung
aber nicht möglich ist.

### Kanäle { #setup-discord-channels }

In welche Kanäle das Panel Banns, Beobachtungen, Sicherheitsmeldungen und Ankündigungen schreibt. Nichts davon ist
Pflicht; was fehlt, wird nicht gesendet. Wartet auf den Bot, erledigt mit dem ersten zugeordneten Kanal.

### FiveM-Server { #setup-servers }

Deine Server mit Dateizugriff, txAdmin, Game-Datenbank und Bridge, jeweils mit **Verbindung testen** (das Ergebnis
wird nicht gespeichert). Darunter die Aufgaben **Arbeitsserver** und **Standard-Ziel**. Erledigt, sobald ein Server
eingetragen ist, der Hauptserver eine Game-Datenbank hat und keine Aufgabe mehrdeutig ist; ein Problem, solange bei
einem SSH-Server der Host-Key nicht bestätigt ist.
**Schlüssel erzeugen** legt den Bridge-Schlüssel an und zeigt ihn einmal; **Anfragen der Bridge** zeigt die letzte
abgelehnte Anfrage mit Absender-Adresse, und **Diesen Absender erlauben** löst den üblichen Fall eines Panels in
Docker ([te_bridge](../bridge.md#panel-in-docker-hinter-nat-oder-proxy)). Eine abgelehnte Bridge erscheint auch als
Karte im Dashboard.
te_bridge selbst kommt als `te_bridge-<version>.zip` mit dem Release (davor: der Ordner `te_bridge` des Repositorys).
Welche Adresse in **Bridge: Adresse** und in `te_bridge_url` gehört, hängt davon ab, wo Panel und Spielserver laufen;
[te_bridge → Welche Adresse wohin](../bridge.md#welche-adresse-wohin) nennt sie je Aufbau, mit einer Checkliste für
beide Richtungen. Lehnt die Bridge das Panel ab, nennt **Verbindung testen** die Adresse für `te_bridge_allowed_ips`.

### Integrationen { #setup-integrations }

Zugänge der eingeschalteten Integrationen (Grafana, Twitch, Plane, CheaterStats), jede mit Link auf ihre Seite unter
**Einstellungen → Integrationen**. Erscheint nur, wenn eine davon an ist. Erledigt, sobald jede mindestens eine
gespeicherte Angabe hat.

### Team und Admins { #setup-team }

Wer außer den Ownern das Panel verwaltet. Admins ernennen nur Owner, deshalb ist der Schritt für Admins gesperrt.
Erledigt, sobald es einen Admin gibt oder ein aktives Teammitglied mit Team-Rolle, das kein Owner ist — der Owner
allein ist noch kein Team.

### Weitere Anmeldewege { #setup-login-providers }

Optional: Anmeldung über einen eigenen Login-Dienst zusätzlich zu Discord. Reicht Discord, überspringst du den
Schritt. Erledigt, sobald ein Anbieter bereit ist; ein eingeschalteter Anbieter, der nicht funktioniert, ist ein
Problem. Nur für Owner, siehe [Weitere Login-Anbieter](#login-providers).

## Module { #modules data-rights="admin" }

Unter **Einstellungen → Module** schaltest du Funktionen des Panels an und ab. Ein abgeschaltetes Modul verschwindet
aus der Seitenleiste, aus den Rechteseiten (Team, Tool-Gruppen) und aus der Auswahl der API-Token-Berechtigungen;
seine Seiten antworten mit „nicht gefunden“, seine Discord-Befehle und geplanten Aufgaben ruhen. Vergebene Rechte
bleiben gespeichert und gelten nach dem Einschalten wieder.

1. Klicke beim Modul auf **Abschalten** bzw. **Einschalten**.
2. Ist der Knopf gesperrt, steht der Grund daneben: Kernmodule lassen sich nie abschalten, ein Modul, das ein anderes
   braucht, erst nach diesem, und eines mit Voraussetzung erst, wenn die Voraussetzung an ist.

Mehr unter [Module](../modules.md).

## Erscheinungsbild { #appearance data-rights="admin" }

Im Reiter **Einstellungen → Erscheinungsbild** stellst du ein:

- **Systemsprache** für alle, die im Profil keine eigene gewählt haben, und für Seiten ohne Anmeldung.
- **Name**, Kurzname und Community-Name (Browser-Tab, Seitenleiste, Login-Seite), Text der Login-Seite.
- **Akzentfarben**; das Panel prüft beim Speichern, ob der Kontrast reicht.
- Links zu **Impressum** und **Datenschutz**.
- **Logos und Bilder** mit je eigenem Hochladen und Zurücksetzen.

Ohne eigene Angaben gelten Standardname und Standardbilder.

## Discord-Vorlagen { #discord-templates data-rights="admin" }

Unter **Einstellungen → Discord → Vorlagen** legst du fest, wie die Nachrichten des Panels in Discord aussehen:
**Kopfzeile**, **Titel**, **Text**, **Farbe**, **Vorschaubild**, **Bild** und **Fußzeile**. Listen und Knöpfe setzt
das Panel selbst ein. Die Liste zeigt je Nachricht, ob sie **Standard** oder **angepasst** ist.

- **Platzhalter** wie `{panel.name}` füllt das Panel beim Senden. Erlaubt sind nur die Platzhalter, die unter der
  Vorlage stehen; andere lehnt das Speichern ab.
- Abtippen musst du sie nicht: `{` im Feld oder der Knopf **Platzhalter einfügen** öffnet die Liste der erlaubten,
  Weitertippen filtert, `Enter` fügt ein. Unbekannte markiert das Feld sofort.
- Eine Zeile, in der ein Platzhalter leer bleibt, entfällt ganz.
- Die **Vorschau** zeigt die Nachricht mit Beispielwerten.
- **Auf Standard zurücksetzen** löscht die eigene Vorlage.

Dort stehen auch die **Texte im Spiel**: die Karten im Verbindungsfenster (gebannt, nicht freigeschaltet, Wartung …),
Zeilen und Knöpfe der Warteschlange und die Kick-Gründe. Für sie gibt es keine Farbe, keine Bilder und keine
Vorschau. Texte, die der Spielserver ohne Rückfrage zeigt, holt er alle fünf Minuten; eine Änderung wirkt also nach
spätestens fünf Minuten.

## Owner und Admins { #owners-admins data-rights="admin" }

**Owner** legt der Betreiber in der Konfiguration des Servers fest, nie in der Datenbank. Sie haben alle Rechte,
brauchen keine Team-Rolle und tragen in der Teamliste das Abzeichen **Owner**. Im Panel lassen sie sich nicht
sperren, nicht entrechten und nicht herabstufen.

**Admins** haben ebenfalls alle Rechte. Das Admin-Recht vergeben und entziehen **nur Owner**: beim Teammitglied unter
**Administrator** mit **Zum Admin machen** bzw. **Entziehen**. Admins sehen den Knopf gesperrt. Jede Vergabe steht im
Protokoll der Einstellungen. Mehr unter [Owner und Rechte](../owner-and-permissions.md).

### Ersteinrichtung und Wiederherstellung { #first-setup }

Beim ersten Start ohne Discord-Anmeldung zeigt das Panel die Einrichtungsseite `/setup` mit einem Einmal-Code aus dem
Server-Log. Kommt später kein Owner mehr herein, kann jemand mit Zugriff auf den Server die Anmeldung über eine
Wiederherstellung neu einrichten; alle anderen Einstellungen bleiben. Beides beschreibt
[Owner und Rechte](../owner-and-permissions.md).

### Weitere Login-Anbieter { #login-providers }

Unter **Einstellungen → Anmeldung → Login-Anbieter anlegen** richten Owner zusätzliche Anmeldewege ein:
**OpenID Connect** (Keycloak, Authentik, Entra …) oder **OAuth2** (z. B. GitHub). Jeder aktive Anbieter bekommt einen
Knopf auf der Login-Seite.

**Discord bleibt Pflicht:** Beim ersten Login über einen Anbieter verknüpft jede Person einmalig ihr Discord-Konto;
Owner, Admin-Recht und alle Rechte hängen weiter an der Discord-ID. Je Anbieter lassen sich Teamzugehörigkeit und
Tool-Gruppe aus den Gruppen des Anbieters übernehmen. Alte Verknüpfungen löst ein Owner auf der Seite des Anbieters
unter **Verknüpfte Konten**. Einrichtung im Detail: [Login-Anbieter](../login-providers.md).

## Quick-Links { #quick-links data-rights="canManageQuickLinks admin" }

Die Linkspalte rechts im Dashboard pflegst du unter **Administration → Quick-Links**. Jeder Link hat eine
**Bezeichnung**, eine **Adresse**, ein **Icon (Emoji)** und eine **Reihenfolge** (kleinere Zahl steht weiter oben).

- **Global — für alle sichtbar:** Der Link erscheint bei allen Teammitgliedern.
- **Sichtbar für diese Tool-Gruppen:** Der Link erscheint nur bei Mitgliedern der gewählten Gruppen (mehrere
  möglich). Ohne Auswahl sehen ihn nur Admins.
- Admins sehen immer alle Links.

Erlaubt sind vollständige Adressen mit `http://` oder `https://` und Seiten im Panel, die mit `/` beginnen
(zum Beispiel `/docs`). Jeder Link öffnet in einem neuen Tab.

## Grafana-Gruppen { #grafana-groups data-rights="canManageGrafana admin" }

Unter **Administration → Grafana-Gruppen** legst du Gruppen an, die in Grafana nur einen Teil der Logs sehen. Jede
Gruppe ist eine eigene Organisation in Grafana; ihre einzige Datenquelle läuft über einen Filter des Panels. Die Main
Org bleibt ungefiltert und ist für Admins gedacht. Voraussetzung ist die Grafana-Integration samt Log-Filter
(siehe [Integrationen](../integrations.md)).

| Bereich | Was du tust |
|---|---|
| **Log-Filter** | Mindestens einen Job freigeben (ohne Job sieht die Gruppe nichts). Kategorien, Resources und Stufen schränken weiter ein. Ist eine Kategorie gesetzt, fallen alle Logs ohne Kategorie weg. **Filter speichern**. |
| **Zuordnung über Tool-Gruppen** | Tool-Gruppen, deren Mitglieder dazugehören, und die Rolle (Viewer oder Editor; Editor darf Explore nutzen, sieht aber auch dort nur gefiltert). **Zuordnung speichern** ändert in Grafana noch nichts. |
| **Abgleich: Vorschau anzeigen** | Listet, wer hinzukommt, wessen Rolle sich ändert und wer herausfällt. **Abgleich ausführen** ändert nur die angehakten Konten. Wer noch keinen Grafana-Zugang hat, steht darunter; den Zugang legst du im Reiter „Grafana“ beim Teammitglied an. |
| **Dashboards** | Dashboards aus der Main Org wählen und **Übertragen**: Die Gruppe bekommt Kopien mit der gefilterten Datenquelle, Panels mit Server-Metriken fallen weg. Ändert sich ein Dashboard, überträgst du es erneut. |
| **Gruppe löschen** | Gruppennamen eintippen. Löscht die Organisation in Grafana; die Zugänge der Mitglieder bleiben. |

!!! warning
    Wer zusätzlich in der Main Org steht, sieht dort weiter alles. Eine Gruppe schränkt erst ein, wenn das
    Teammitglied aus der Main Org genommen wird (Reiter „Grafana“ beim Teammitglied). Das macht der Abgleich bewusst
    nicht von selbst.

## Daten importieren { #import data-rights="canImportData admin" }

Unter **Administration → Import** übernimmst du Spieler und Sanktionen aus anderen Systemen: txAdmin (Datei hochladen
oder vom Server lesen), Banns und Timeouts des Discord-Servers sowie CSV- oder JSON-Dateien mit eigener
Feldzuordnung – auch für Banns, die aus einem Anti-Cheat exportiert wurden.

Jeder Import zeigt erst eine **Vorschau**, läuft dann im Hintergrund und lässt sich als Ganzes **rückgängig** machen.
Spieler werden nur über ihre Kennungen gefunden, nie über den Namen; ein zweiter Lauf überspringt, was schon da ist.

!!! note
    Der Import schreibt **nur ins Panel**: kein Kick, kein Bann auf dem Spielserver oder in Discord, keine Meldung
    im Sanktions-Kanal. Das Recht `canImportData` vergibt nur ein Admin.

Einträge, die der Import keinem Spieler zuordnen kann, nennt das Protokoll des Batches mit ihren Kennungen. Eine
gespeicherte Feldzuordnung lässt sich als Datei herunterladen und in einem anderen Panel wieder laden.

Alle Quellen und Optionen im Detail: [Import](../import.md).

## Queue-Prioritäten { #queue-priorities data-rights="admin" }

Unter **Administration → Warteschlangen-Prioritäten** ordnest du Discord-Rollen eine Priorität in der Warteschlange des
Spielservers zu (Bezeichnung, Discord-Rollen-ID, Priorität). Ein niedrigerer Wert kommt früher dran; ohne Eintrag
gilt 500000. Hat ein Spieler mehrere Rollen, zählt die niedrigste Zahl, bei Gleichstand die Reihenfolge des
Beitritts.

Ob der Spielserver überhaupt eine Warteschlange hat, wird am Spielserver selbst eingestellt (te_staff). Ohne
Warteschlange verbinden Spieler direkt, diese Prioritäten wirken dann nicht.

## Security { #security data-rights="canViewSecurityConfig canEditSecurityConfig canViewSecurityWhitelist" }

Die Security-Prüfungen laufen, wenn ein Spieler sich mit dem Spielserver verbindet. Sie sollen neue Troll-Konten und
bekannte Cheater fernhalten. Mit **Security Konfiguration anzeigen** siehst du die Seiten unten nur an; ändern
braucht **Security Konfiguration bearbeiten**.

### Account-Alter { #account-age data-rights="canViewSecurityConfig canEditSecurityConfig" }

Unter **Konfiguration → Security**:

- **Mindest-Alter (Tage):** Wie alt ein Discord-Konto mindestens sein muss (0 bis 365).
- **Account-Alter Check aktiviert:** schaltet die Prüfung an oder aus.
- **Automatischer Ban bei zu jungem Account:** bannt zu junge Konten automatisch, statt sie nur abzuweisen.
- **Discord-Bann bei zu jungem Account:** Wer dem Discord-Server mit zu jungem Konto beitritt, wird dort gebannt
  (seine Nachrichten der letzten 7 Tage werden gelöscht). Aus: bleibt auf Discord und wird normal begrüßt; die
  Prüfung beim Verbinden mit dem Spielserver bleibt davon unberührt.

Ist das Panel beim Verbinden nicht erreichbar, prüft der Spielserver selbst nach. Er nimmt dafür das hier
eingestellte Mindest-Alter (und prüft das Alter nicht, solange die Prüfung hier aus ist).

Änderungen gelten sofort für alle neuen Verbindungen.

### CheaterStats { #cheaterstats data-rights="canViewSecurityConfig canEditSecurityConfig" }

CheaterStats ist ein externer Dienst, der Discord-Konten gegen bekannte Cheater-Daten prüft. Jede Abfrage kostet
Tokens. Unter **Konfiguration → CheaterStats** (nur mit eingeschaltetem Modul) stellst du je Endpunkt ein, wann er
läuft: **Nicht verfügbar**, **Nur händisch** (Knopf in der Akte), **Nur beim ersten Connect** oder **Automatisch beim
Verbinden**. Je Stufe legst du Schwellen fest:

| Stufe | Folge |
|---|---|
| **Nur melden** | Der Spieler kommt auf den Server, das Team bekommt eine Discord-Meldung. |
| **Beitritt verweigern** | Der Spieler kommt nicht auf den Server, wird aber nicht gebannt. |
| **Sicherheitsbann** | Der Spieler wird dauerhaft gebannt und an den Anti-Cheat gemeldet. |

Dazu gehören Budgets und Ban-Logik, ignorierte Server, Token-Verbrauch und eine Fehlerliste. Den Zugang zum Dienst
richtet ein Admin unter **Einstellungen → Integrationen → CheaterStats** ein ([Integrationen](../integrations.md)).
Prüfungen von Hand auslösen dürfen nur Teammitglieder mit `canRunCheaterStatsChecks`.

### Security-Whitelist { #security-whitelist data-rights="canViewSecurityWhitelist" }

Die **Security-Whitelist** nimmt einzelne Konten von den Prüfungen aus, etwa Testkonten oder Teammitglieder mit
jungem Discord-Konto.

1. Öffne **Administration → Security-Whitelist** und klicke **+ Hinzufügen**.
2. Gib die **Discord ID** und einen **Grund** ein.
3. Wähle, was ausgenommen wird: **Account-Alter ignorieren** und/oder **CheaterStats ignorieren**.
4. **Hinzufügen**. Bearbeiten und Entfernen gehen über die Liste.

Hinzufügen, bearbeiten und entfernen braucht `canEditSecurityWhitelist`; ansehen `canViewSecurityWhitelist`. Nutze
die Whitelist sparsam: Ein entfernter Eintrag gilt bei der nächsten Prüfung wieder ganz normal.
