# txAdmin

Unter **txAdmin** steuerst du die FiveM-Server und bearbeitest ihre Configs, ohne dich in txAdmin selbst
anzumelden. Oben wählst du den Server; zur Auswahl stehen alle, die ein Admin unter **Einstellungen →
Server** eingerichtet hat ([Server](../servers.md)). Darunter steht immer der Live-Status: **Verbindung zu txAdmin**
(„Verbunden (Echtzeit)“, wenn das Panel txAdmin erreicht), **Server** (läuft er), **Laufzeit** und **Nächster
Restart**. Alle Zeiten des Panels stehen in seiner Systemzeitzone; Zeilen, die txAdmin selbst in die Konsole
schreibt (z. B. „FXServer Starting - …“), behalten das Zeitformat von txAdmin.

Bei einem Live-Server steht oben ein Hinweis: Alles auf dieser Seite wirkt dort sofort auf den Server,
auf dem gespielt wird.

## Rechte je Server-Art { #rights }

Jeder Bereich hat ein eigenes Recht, getrennt für **Testserver** und **Live-Server**. Wer auf einem
Testserver neu starten darf, darf das auf einem Live-Server noch lange nicht. Ob ein Server Test oder Live
ist, legt ein Admin in den Server-Einstellungen fest. Reiter und Server, für die du kein Recht hast,
erscheinen gar nicht erst.

| Recht | Testserver | Live-Server |
|---|---|---|
| Server starten, stoppen, neu starten | ja | ja |
| Restart-Plan ändern | ja | ja |
| Resources ansehen | ja | ja |
| Resources steuern | ja | gibt es nicht |
| Live-Konsole mitlesen | ja | ja |
| Befehle in die Konsole eingeben | ja | ja |
| Logs & Panel-Protokoll ansehen | ja | ja |
| Configs: alle Dateien, anlegen, Zugriff vergeben (vergibt nur ein Admin) | ja | ja |

Dazu kommt **Wartungsmodus verwalten** für den Reiter Wartungsmodus. Testserver lassen sich mit denselben
Rechten auch über einen persönlichen [API-Token](api-tokens.md) bedienen, Live-Server nie.

!!! warning "txAdmin sieht nicht, wer du bist"
    Das Panel meldet sich mit einem eigenen txAdmin-Konto an. Wer was ausgelöst hat, steht deshalb nur im
    **Panel-Protokoll** (Reiter Logs). Dort landet jede Aktion mit deinem Namen, auch wenn sie fehlschlägt.

## Übersicht { #overview }

Der erste Reiter bündelt Server, Restart-Plan und die Liste **Spieler online**: Server-ID, Spielername,
Discord-Name und der Charakter, mit dem jemand gerade spielt. Ein Klick auf den Discord-Namen öffnet die
Spielerakte, ein Klick auf den Charakter die Charakterseite, sofern du die Rechte dafür hast. Die Liste
frischt sich alle 30 Sekunden auf und lässt sich oben filtern.

!!! note "Namen und Charaktere gibt es nur für den Hauptserver"
    Bei anderen Servern steht dort nur die Anzahl. Der Hauptserver ist der Server, dessen Spieldaten das
    Panel nutzt.

### Server starten, stoppen, neu starten { #server-control }

**Starten** fragt einmal nach. Für **Neu starten** und **Stoppen** zeigt der Dialog, wer gerade auf dem
Server ist (beim Hauptserver mit Namen, sonst nur die Anzahl), und du musst den **Servernamen eintippen**.
Beides wirft alle Spieler vom Server. txAdmin selbst bleibt online, nur der FiveM-Prozess wird beendet oder
neu gestartet. Lehnt txAdmin ab, steht seine eigene (englische) Antwort abgesetzt als „Antwort von txAdmin: …“
in der Meldung.

!!! warning "Ein gestoppter Server bleibt aus"
    Er läuft erst wieder, wenn ihn jemand startet. Auch der nächste geplante Restart startet ihn nicht.

### Restart-Plan { #schedule }

Die regulären Restart-Zeiten stehen in den txAdmin-Einstellungen und werden hier nicht geändert. Du kannst:

- **Nächsten Restart überspringen**: Er fällt einmal aus, danach gilt wieder der Plan. Rückgängig über
  **Übersprungenen Restart wieder aktivieren**.
- **Einmaliger Restart um** eine Uhrzeit **Setzen**. Liegt sie heute schon hinter uns, ist morgen gemeint.
  Er muss **vor** dem nächsten regulären Restart liegen, sonst lehnt txAdmin ab. Aufheben über
  **Einmaligen Restart aufheben**.

## Wartungsmodus { #maintenance }

Der Reiter **Wartungsmodus** sperrt den Server für alle ohne Freigabe: Sie warten im
Verbindungs-Bildschirm und verbinden automatisch, sobald die Wartung endet. Hier:

- **Wartung starten** / **Wartung beenden**,
- **Spieler ohne Freigabe kicken**,
- die **Anzeige im Verbindungs-Bildschirm** (Überschrift und Nachricht) mit **Texte speichern** pflegen,
- **Freigegebene Discord-Rollen** (**+ Rolle**) und **Freigegebene Benutzer** (**+ Benutzer**, mit Notiz)
  verwalten.

Recht: **Wartungsmodus verwalten**. Den Reiter gibt es nur beim Hauptserver; er braucht keinen
txAdmin-Zugang.

## Resources { #resources }

Die Liste zeigt jede Resource mit Ordner, Status und Version; oben suchst du und filterst nach Status. Die
Liste gibt es nur, solange der Server läuft.

Auf **Testservern** kannst du mit **Resources steuern** einzelne Resources starten, stoppen, neu starten
oder `ensure` ausführen und mit **refresh (neue Resources einlesen)** neu angelegte Resources einlesen
lassen. Der neue Status erscheint nach ein bis zwei Sekunden.

!!! note "Auf Live-Servern nur Anzeige"
    Resources steuert man dort ausschließlich über die Live-Konsole.

## Live-Konsole { #console }

Die Server-Konsole läuft live mit, wie in txAdmin, mit Farben und Uhrzeit. **Automatisch mitscrollen** hält
die Anzeige am Ende; scrollst du hoch, bleibt sie stehen. **Anzeige leeren** leert nur deine Ansicht. Mit
**Befehle in die Konsole eingeben** erscheint darunter ein Eingabefeld: `Enter` sendet, `↑` / `↓` holt die
letzten Befehle zurück.

!!! danger "Konsolenbefehle laufen ohne Rückfrage"
    Sie wirken sofort auf dem Server und können dort alles, auch Resources auf einem Live-Server stoppen.
    Jeder Befehl steht mit deinem Namen im Panel-Protokoll.

Sagt ein Hinweis, dass das txAdmin-Konto des Panels auf diesem Server keine Befehle senden darf, bleibt das
Eingabefeld gesperrt: Dem Konto fehlt das txAdmin-Recht *Console: Write*, und txAdmin würde jeden Befehl ohne
Antwort verwerfen. Lesen geht weiter. Das Recht vergibt ein Administrator in txAdmin
([txAdmin-Konto](../servers.md#txadmin-account)).

## Logs { #logs }

| Reiter | Inhalt |
|---|---|
| Server-Log | Ereignisse vom Server: Verbindungen, Chat, Tode, Menü-Aktionen. Läuft live mit, **Ältere laden** holt weiter zurück |
| txAdmin-Aktionen | Was in txAdmin ausgelöst wurde; Aktionen aus dem Panel stehen dort unter dem Panel-Konto |
| txAdmin-System | Meldungen von txAdmin selbst, etwa bei Abstürzen und Neustarts |
| Panel-Protokoll | Die letzten 200 Aktionen aus dem Panel mit Name, Ziel und Ergebnis, auch Änderungen an Configs (nur der Pfad, nie der Inhalt) |

## Configs { #configs }

Der Reiter **Configs** zeigt die `server.cfg` und alle Dateien unter `configs/` im Datenordner des
gewählten Servers, etwa für Geheimwerte, Rechte (`add_ace`) oder Einstellungen, die auf mehreren Servern
gleich sein sollen. Ein Klick auf eine Datei öffnet den Editor. Der Reiter braucht keinen txAdmin-Zugang,
aber Dateizugriff auf den Server.

- **Bearbeiten und speichern:** Der Editor färbt Befehle, Einstellungsnamen, Resources, Werte und
  Kommentare ein; `Strg` + `S` speichert, ein **Kommentar für den Verlauf** ist optional. Gespeichert wird
  nur, wenn die Datei seit dem Öffnen unverändert ist. Hat sie inzwischen jemand per SFTP oder im
  txAdmin-Editor geändert, lehnt das Panel ab und behält deinen Entwurf. Auf einem Live-Server fragt es
  vorher nach.
- **Verlauf:** jede Änderung mit Person, Kommentar und Zeilenzahl. **Ansehen** zeigt den Unterschied oder
  die ganze Datei, **Zurückrollen** setzt die Datei auf einen älteren Stand. Änderungen von außerhalb
  sichert das Panel vor dem nächsten Speichern als eigenen Stand.
- **Mit einem anderen Server vergleichen:** **Unterschied laden** zeigt, was in derselben Datei auf dem
  gewählten Server anders ist; **Inhalt übernehmen von …** kopiert ihn. So testest du eine Änderung auf dem
  Testserver und bringst sie danach auf den Live-Server.
- **Neue Config:** legt eine Datei unter `configs/` an (Kleinbuchstaben, Ziffern, „-“ und „_“). Wirksam
  wird sie erst, wenn die `server.cfg` sie mit `exec configs/<name>.cfg` einbindet.

!!! warning "Änderungen wirken erst beim nächsten Neustart"
    Das Panel führt nichts aus. Ein Fehler in der `server.cfg` kann den Start verhindern. Deshalb lehnt das
    Panel ab, wenn `endpoint_add_tcp` oder `endpoint_add_udp` fehlt oder ein `exec` auf eine Datei unter
    `configs/` zeigt, die es nicht gibt.

### Zugriff je Datei { #config-access }

Das Recht **Configs** des jeweiligen Servers (vergibt nur ein Admin) erlaubt alle Dateien, das Anlegen und
die Freigaben. Im Editor unter **Zugriff** gibst du eine Datei zusätzlich für **Tool-Gruppen** oder
**Discord-Rollen** frei und speicherst mit **Zugriff speichern**. Wer dort steht, darf die Datei sehen und
bearbeiten, samt Verlauf. Wer eine Datei nicht freigegeben hat, sieht sie nicht einmal in der Liste. In der
Liste steht bei Dateien ohne Freigabe „nur Verwalter“.

!!! note "Geheimwerte im Verlauf"
    Der Verlauf speichert den vollen Inhalt, also auch Passwörter und Schlüssel. Angezeigt wird er nur
    Personen mit Zugriff auf die Datei.

## Updates der te-Resources { #updates data-rights="canUpdateResourcesTest canUpdateResourcesLive admin" }

Unter **Updates** (im Menü neben txAdmin) vergleicht das Panel die laufenden te-Resources eines Servers mit ihren
offiziellen Releases. Eine Resource, die zurückliegt, bekommt auf einem Testserver den Knopf **Aktualisieren**.
Das Update läuft in Schritten, die Seite verfolgt sie:

1. **Plan:** Das Panel lädt das Release, prüft seine SHA-256 und seine Build-Attestation (der Nachweis, dass GitHub
   es aus dem offiziellen Repository gebaut hat) und vergleicht es mit dem Ordner auf dem Server. Noch wird nichts
   geschrieben.
2. **Plan prüfen:** welche Dateien neu sind, ersetzt oder entfernt werden, welche bleiben. Eigene Dateien,
   `config.lua`, Dateien auf `.local.lua` und was das Panel erzeugt, fasst es nie an. Eine ausgelieferte Datei, die
   du selbst geändert hast, ist ein **Konflikt**: sie bleibt, außer du hakst **neue Datei nehmen** an.
3. **Einspielen:** Das Panel legt ein Backup des ganzen Ordners an, schreibt den Plan und lädt die neue Version
   **jetzt** (refresh und ensure über txAdmin, braucht zusätzlich *Resources steuern*) oder beim **nächsten
   Neustart** des Servers.
4. **Aktiv**, sobald te_bridge die neue Version meldet. Kommt die Meldung nach einem Neustart nicht binnen zwei
   Minuten, gilt das Update als fehlgeschlagen: in die Konsole schauen.

**Zurücknehmen** stellt den Ordner aus dem Backup wieder her, wie er vor dem Update war. Bricht ein Update mit „erst
te_bridge aktualisieren“ ab, zuerst te_bridge auf derselben Seite aktualisieren.

**Live-Server** aktualisieren sich nie von selbst. Ist ein Update auf einem Testserver **aktiv**, zeigt dasselbe
Release auf dem Live-Server **Auf Live übernehmen** (Recht *te-Resource-Updates auf Live übernehmen*): Das Panel nimmt genau
die ZIP, die auf dem Testserver lief, rechnet einen eigenen Plan gegen den Live-Ordner, und die neuen Dateien werden
beim **nächsten Neustart** des Live-Servers wirksam. Bis dahin läuft der alte Code. Ohne Test kann nur ein Owner
übernehmen, mit einem Grund, der ins Protokoll kommt.

## Wenn etwas klemmt { #troubleshooting }

| Was du siehst | Woran es liegt |
|---|---|
| „Die Datei wurde geändert, seit du sie geöffnet hast“ | Jemand hat die Config zwischendurch geändert. Mit dem Verlauf abgleichen und die eigene Änderung erneut machen; dein Entwurf steht noch im Editor |
| Verbindung „Getrennt“ | Das Panel erreicht txAdmin nicht. Es versucht es alle paar Sekunden neu, die Meldung darunter nennt den Grund |
| „Die Resource-Liste gibt es nur, solange der Server läuft“ | Der Server ist gestoppt, erst starten |
| „Das txAdmin-Passwort ist noch als temporär markiert“ | Das Panel-Konto muss sich einmal selbst in txAdmin anmelden und ein endgültiges Passwort setzen; das erledigt der Betreiber |
