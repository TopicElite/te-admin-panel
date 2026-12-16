# Windows

Was heute mit Windows geht, für das Panel selbst und für Spielserver (FXServer) unter Windows. „Getestet“
steht auf dieser Seite nur, wo wir es ausprobiert haben. Alles andere ist als **ungetestet** oder **nicht
unterstützt** markiert; volle Windows-Unterstützung ist für eine spätere Version geplant.

## Kurz

| Aufbau | Stand |
|---|---|
| Panel in **Docker Desktop** unter Windows 10/11 | Getestet (Windows 11, WSL-2-Backend) |
| Panel auf **Windows Server** | Noch kein unterstützter Weg; am nächsten kommt eine Linux-VM auf dem Server ([unten](#panel-auf-windows-server)) |
| Panel als **JAR direkt unter Windows** | Nicht unterstützt |
| **FXServer unter Windows**, Panel woanders | Alles ohne Dateizugriff geht wie unter Linux; Dateizugriff und Deploy-Anfragen nicht ([Tabelle](#spielserver-unter-windows)) |

## Panel unter Windows 10/11 (Docker Desktop)

Unsere Windows-Tests liefen mit dem Panel-Image in Docker Desktop mit WSL-2-Backend unter Windows 11.
Installiert wird es wie unter [Installation mit Docker](installation.de.md#mit-docker) beschrieben. Die
Hinweise zu PowerShell, Git Bash und Ports in [Entwicklung → Windows](development.de.md#windows) gelten
ebenso.

Im Container läuft das Panel unter Linux und bringt `ssh` und `rsync` selbst mit. Spielserver auf anderen
Rechnern gehen über SSH wie in [Server → SSH](servers.de.md#ssh) beschrieben, solange **sie** unter Linux
laufen.

## Panel auf Windows Server

Docker Desktop unterstützt Windows Server nicht, der Container-Weg oben fällt dort also weg. Die Wege, die
wir kennen, **alle nicht von uns getestet**:

- **Eine Linux-VM** (zum Beispiel Hyper-V mit Debian oder Ubuntu) und darin das Panel mit Docker oder als
  JAR mit systemd, genau wie auf jedem Linux-Rechner. Für das Panel ist das eine gewöhnliche
  Linux-Installation; offen ist nur der Weg zu den Dateien des Spielservers (siehe unten).
- **WSL 2 mit Docker Engine** in der Linux-Distribution, auf Windows-Server-Versionen, die WSL 2 anbieten.

## Panel als JAR direkt unter Windows

In dieser Version nicht unterstützt. Das Panel braucht Java 25, das es für Windows gibt, aber:

- die mitgelieferten Startdateien sind nur für Linux: `deploy/jar/start.sh` (POSIX-Shell) und die
  systemd-Unit; einen Windows-Dienst gibt es nicht;
- Deploy-Anfragen starten `rsync`, das Windows nicht mitbringt, und rsync liest einen Pfad wie
  `C:/fivem/resources` als Host `C` — schon eine Kopie zwischen zwei Ordnern auf demselben Rechner
  scheitert;
- Dateizugriff per SSH startet `ssh` und `ssh-keyscan` mit Optionen, die nur mit OpenSSH unter Linux und
  macOS ausprobiert sind;
- die Grafana-Kontoverknüpfung ruft ein Hilfsskript über `sudo` auf ([Integrationen](integrations.de.md)).

## Spielserver unter Windows

Für das Panel ist ein Spielserver eine Reihe von Verbindungen (txAdmin, Spiel-Datenbank, te_bridge) und,
wahlweise, Zugriff auf seine Ordner ([Server](servers.de.md)). Nur der Ordnerzugriff hängt vom
Betriebssystem des Spielservers ab.

| Funktion | Braucht | FXServer unter Windows |
|---|---|---|
| txAdmin: Start, Stopp, Restart-Plan, Wartungsmodus, Resources, Live-Konsole | txAdmin über HTTP | Vom Betriebssystem unabhängig (getestet mit Linux-FXServern) |
| Spiel-Datenbank: Spielerseiten, Charaktere, Fahrzeuge, Fraktionen, Jobs, Items aus der Datenbank | MySQL-/MariaDB-Verbindung | Vom Betriebssystem unabhängig (getestet mit Datenbanken in Linux-Containern) |
| te_bridge, te_staff, te_jobs, te_world: Menü im Spiel, Reports, Team-Aktionen, Jobs, Welt | die Resources im FXServer, HTTP in beide Richtungen | Vom Betriebssystem unabhängig (getestet mit Linux-FXServern) |
| Import aus txAdmin per **Upload** | eine hochgeladene Datei | Geht (fasst den Server nicht an) |
| Deploy-Anfragen: Übertragen, Backup, Rollback | Ordnerzugriff **und** `rsync` | **Nicht unterstützt** — Dateien selbst kopieren |
| txAdmin-Reiter „Configs“ (`server.cfg`, `configs/*.cfg`) | Ordnerzugriff | Per SSH nicht unterstützt; lokal ungetestet |
| Items, Shops, Crafting: Lua-Dateien auf einem Server erzeugen | Ordnerzugriff | Per SSH nicht unterstützt; lokal ungetestet |
| Item-Bilder in die Inventar-Resource hochladen | Ordnerzugriff | Per SSH nicht unterstützt; lokal ungetestet |
| Import aus txAdmin **vom Server** | Ordnerzugriff (txAdmin-Profil) | Per SSH nicht unterstützt; lokal ungetestet — stattdessen die Datei hochladen |
| „Verbindung testen“: Prüfung der Ordner | Ordnerzugriff | Per SSH nicht unterstützt; lokal ungetestet |

### Ordnerzugriff per SSH

Für einen Windows-FXServer **nicht unterstützt**. Das Panel schickt kleine `bash`-Skripte per SSH, die GNU
coreutils und findutils nutzen (`realpath`, `stat`, `find -printf`, `sha256sum`), und Deploy-Anfragen
brauchen `rsync` auf dem Server ([Server → SSH](servers.de.md#ssh)). Der OpenSSH-Server von Windows startet
stattdessen `cmd` oder PowerShell. Ein Windows-Rechner mit nachinstalliertem bash, GNU-Werkzeugen und rsync
ist nicht ausprobiert.

### Ordnerzugriff „lokal“ (Panel auf demselben Windows-Rechner)

**Ungetestet.** Zwei Wege könnten gehen; keinen davon haben wir ausprobiert:

- **Panel in Docker Desktop auf demselben Windows-10/11-Rechner**, der FXServer-Ordner in den Container
  eingehängt wie unter [Spielserver auf demselben Host](installation.de.md#spielserver-auf-demselben-host).
  Das Panel sieht dann einen Linux-Pfad und nutzt sein eigenes `rsync`, Deploy-Anfragen nähmen also den
  üblichen Weg. Unsere Tests nutzten ein Docker-Volume eines FXServers im Container, keinen Windows-Ordner.
  Auf Windows Server nicht möglich (kein Docker Desktop).
- **Panel als JAR auf demselben Rechner**: Lokale Ordner liest und schreibt das Panel nur mit Java und
  nimmt Ordner wie `C:/fivem/server/resources` an (mit Schrägstrichen). Lesen, Schreiben und Auflisten
  könnten also gehen; **Deploy-Anfragen nicht** (rsync, siehe [oben](#panel-als-jar-direkt-unter-windows)).

### Panel unter Linux, FXServer unter Windows

Alles in der Tabelle ohne Ordnerzugriff geht. Für den Rest in den Server-Einstellungen den Dateizugriff
auf **Kein Dateizugriff** stellen: Der Server ist dann weder Quelle noch Ziel von Deploy-Anfragen, Dateien
kopierst du selbst dorthin. Den Windows-Ordner auf dem Linux-Rechner des Panels einzuhängen (etwa per SMB)
und als lokalen Ordner zu nutzen, ist nicht getestet.
