# Windows

Was heute mit Windows geht, für das Panel selbst und für Spielserver (FXServer) unter Windows. „Getestet“
steht auf dieser Seite nur, wo wir es ausprobiert haben. Alles andere ist als **ungetestet** oder **nicht
unterstützt** markiert. Seit 1.1.0 kann das Panel als Windows-Dienst laufen, erreicht Dateien per SFTP statt
über Shell-Skripte und führt Deploy-Anfragen ohne `rsync` aus. Getestet haben wir das unter **Windows 11**
(Panel als Dienst, Dateizugriff lokal und per SSH zum OpenSSH-Server von Windows, eine Deploy-Anfrage mit
Rollback); Windows Server und ein FXServer mit te_bridge unter Windows sind **noch nicht** getestet. Jeder
Abschnitt sagt, was genau lief.

## Kurz

| Aufbau | Stand |
|---|---|
| Panel in **Docker Desktop** unter Windows 10/11 | Getestet (Windows 11, WSL-2-Backend) |
| Panel als **Windows-Dienst** (JAR mit WinSW), Windows Server oder 10/11 | Neu in 1.1.0, **unter Windows 11 getestet** (Einrichtung, Start, Login, Dateizugriff, Deploy-Anfrage mit Rollback); Windows Server ungetestet; Deploy-Anfragen kopieren ohne `rsync` ([unten](#panel-als-windows-dienst)) |
| Panel auf **Windows Server** in einer Linux-VM oder WSL 2 | Ungetestet ([unten](#panel-auf-windows-server)) |
| **FXServer unter Windows**, Panel woanders | Alles ohne Dateizugriff geht wie unter Linux; Dateizugriff per SSH (SFTP) und Deploy-Anfragen sind neu in 1.1.0, **unter Windows 11 getestet** mit den Ordnern eines Testservers (ohne laufenden FXServer); die übrigen Dateifunktionen ungetestet ([Tabelle](#spielserver-unter-windows)) |

## Panel unter Windows 10/11 (Docker Desktop)

Unsere Windows-Tests liefen mit dem Panel-Image in Docker Desktop mit WSL-2-Backend unter Windows 11.
Installiert wird es wie unter [Installation mit Docker](installation.de.md#mit-docker) beschrieben. Die
Hinweise zu PowerShell, Git Bash und Ports in [Entwicklung → Windows](development.de.md#windows) gelten
ebenso.

Im Container läuft das Panel unter Linux und bringt `ssh` und `rsync` selbst mit. Spielserver auf anderen
Rechnern gehen über SSH wie in [Server → SSH](servers.de.md#ssh) beschrieben; ein Spielserver unter Windows
braucht dafür den OpenSSH-Server ([unten](#ordnerzugriff-per-ssh)).

## Panel auf Windows Server

Docker Desktop unterstützt Windows Server nicht, der Container-Weg oben fällt dort also weg. Die Wege, die
wir kennen, **alle nicht von uns getestet**:

- **Das Panel als Windows-Dienst**, [nächster Abschnitt](#panel-als-windows-dienst).

- **Eine Linux-VM** (zum Beispiel Hyper-V mit Debian oder Ubuntu) und darin das Panel mit Docker oder als
  JAR mit systemd, genau wie auf jedem Linux-Rechner. Für das Panel ist das eine gewöhnliche
  Linux-Installation; offen ist nur der Weg zu den Dateien des Spielservers (siehe unten).
- **WSL 2 mit Docker Engine** in der Linux-Distribution, auf Windows-Server-Versionen, die WSL 2 anbieten.

## Panel als Windows-Dienst

Neu in 1.1.0 und **unter Windows 11 getestet** (Einzelheiten unten): die JAR mit Java 25, gestartet von
`deploy/jar/start.ps1` (dem Gegenstück zu `start.sh`) unter dem Dienst-Wrapper
[WinSW](https://github.com/winsw/winsw) mit der Vorlage `deploy/windows/te-admin-panel.xml`, als eigenes
virtuelles Konto. Schritt für Schritt: [Installation → als Windows-Dienst](installation.de.md#als-windows-dienst).
Das Serverformular schlägt Windows-Beispielpfade vor (`C:/FXServer/…`, `C:/te-panel/data/keys/…`).

**Getestet** unter Windows 11 (Insider-Build 26300) mit WinSW 2.12.0, eingerichtet genau wie in der
Installationsanleitung (`install`, `sc.exe config … obj= "NT SERVICE\te-admin-panel"`, `icacls` wie
beschrieben): Der Dienst startet (44 s bis zur Login-Seite), läuft als `NT SERVICE\te-admin-panel`,
`start.ps1` warnt nicht, der Discord-Login klappt. **Host-Key abfragen** aus dem Dienstkonto klappt und zeigt
dieselben Fingerabdrücke wie ein lokales `ssh-keyscan`; lokale Ordner (`C:/FXServer-test/dev/resources`)
bestehen **Verbindung testen** und erscheinen im Dateibaum des Deploy-Formulars; eine Deploy-Anfrage von einem
lokalen Ordner zu einem Server per SSH kopiert ohne `rsync` (Ziel identisch, Backup in
`C:\te-panel\data\deploy-backups`, Status „Deployed“), und ihr Rollback stellt das Ziel exakt wieder her.

**Noch nicht getestet:** Dienst stoppen und neu starten (Strg+C, `stoptimeout`), Windows Server 2022/2025, die
Richtung SSH → lokal, Löschen und erneutes Hochladen in einer Deploy-Anfrage, Symlinks und Junctions, Groß- und
Kleinschreibung in Pfaden.

Was sich von Linux unterscheidet:

- Deploy-Anfragen nehmen dort nie `rsync` (Windows bringt es nicht mit, und rsync läse `C:/fivem` als Host
  `C`). Das Panel kopiert stattdessen Datei für Datei über seinen eigenen Dateizugriff — lokal mit Java, auf
  anderen Rechnern per SFTP. Das Ergebnis ist gleich, nur dauern große Pfade länger
  ([Server → Deploy-Anfragen](servers.de.md#deploy-anfragen));
- Dateizugriff per SSH läuft in Java (SFTP) und braucht kein `ssh`-Programm. **Host-Key abfragen** startet
  weiter `ssh-keyscan` des Windows-OpenSSH-Clients;
- Symlinks zu kopieren braucht für das Dienstkonto den Entwicklermodus oder das Recht, symbolische Links zu
  erstellen;
- die Grafana-Kontoverknüpfung ruft ein Hilfsskript über `sudo` auf ([Integrationen](integrations.de.md)) und
  geht nicht.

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
| Deploy-Anfragen: Übertragen, Backup, Rollback | Ordnerzugriff (`rsync` nur, wenn beide Seiten es haben) | Neu in 1.1.0: Datei für Datei per SFTP oder lokal kopiert; **unter Windows 11 getestet** lokal → SSH mit Backup und Rollback, SSH → lokal ungetestet |
| txAdmin-Reiter „Configs“ (`server.cfg`, `configs/*.cfg`) | Ordnerzugriff | Per SSH (SFTP) neu in 1.1.0, **ungetestet**; lokal ungetestet |
| Items, Shops, Crafting: Lua-Dateien auf einem Server erzeugen | Ordnerzugriff | Per SSH (SFTP) neu in 1.1.0, **ungetestet**; lokal ungetestet |
| Item-Bilder in die Inventar-Resource hochladen | Ordnerzugriff | Per SSH (SFTP) neu in 1.1.0, **ungetestet**; lokal ungetestet |
| Import aus txAdmin **vom Server** | Ordnerzugriff (txAdmin-Profil) | Per SSH (SFTP) neu in 1.1.0, **ungetestet**; lokal ungetestet — oder die Datei hochladen |
| „Verbindung testen“: Prüfung der Ordner | Ordnerzugriff | Neu in 1.1.0, **unter Windows 11 getestet** per SSH (SFTP) und lokal |

### Ordnerzugriff per SSH

Neu in 1.1.0, **unter Windows 11 getestet** gegen den OpenSSH-Server von Windows (Win32-OpenSSH, SSH-Benutzer
in der Administratorengruppe): Host-Key, **Verbindung testen** auf `/C:/…`-Ordnern und eine Deploy-Anfrage mit
Rollback liefen. Ungetestet: ein SSH-Benutzer **ohne** Administratorrechte, Windows Server. Das Panel liest und schreibt Dateien per SFTP
und führt dafür keinen Shell-Befehl aus; der Spielserver braucht also nur den OpenSSH-Server von Windows (ein
optionales Windows-Feature), kein bash, keine GNU-Werkzeuge, kein `rsync` ([Server → SSH](servers.de.md#ssh)).
Die Ordner trägst du als `C:/FXServer/resources` oder `/C:/FXServer/resources` ein. Windows kennt keine
POSIX-Besitzer und -Modi: neue Dateien bekommen die Rechte ihres Ordners, und das Panel lässt Rechte, wie sie
sind. Deploy-Anfragen zu und von einem solchen Server kopieren Datei für Datei per SFTP.

Unter Windows noch nicht geprüft: Groß- und Kleinschreibung in Pfaden, was der Server bei Junctions meldet, die
Fehlercodes beim Umbenennen einer Datei und ob der SSH-Benutzer Symlinks anlegen darf.

#### OpenSSH-Server einrichten

In einer PowerShell als Administrator auf dem Spielserver:

```powershell
Add-WindowsCapability -Online -Name OpenSSH.Server~~~~0.0.1.0
Start-Service sshd
Set-Service sshd -StartupType Automatic
```

Auf Insider-Builds von Windows (und auf Rechnern ohne Zugriff auf Windows Update) kann `Add-WindowsCapability`
mit „Quelldateien wurden nicht gefunden“ scheitern. Installiere dann das OpenSSH-Release von Microsoft per
winget und starte den Dienst genauso:

```powershell
winget install --id Microsoft.OpenSSH.Preview -e
Start-Service sshd
Set-Service sshd -StartupType Automatic
```

Prüfe, ob die Windows-Firewall Port 22 durchlässt (`Get-NetFirewallRule -Name *OpenSSH*`).

**Der öffentliche Schlüssel des Panels:** Für ein Konto der Administratorengruppe liest der OpenSSH-Server von
Windows **nicht** `~/.ssh/authorized_keys`, sondern `C:\ProgramData\ssh\administrators_authorized_keys`, und das
nur, wenn außer Administratoren und SYSTEM niemand Zugriff auf die Datei hat:

```powershell
Add-Content -Path C:\ProgramData\ssh\administrators_authorized_keys -Value 'ssh-ed25519 AAAA… te-panel'
icacls.exe C:\ProgramData\ssh\administrators_authorized_keys /inheritance:r /grant '*S-1-5-32-544:F' /grant 'SYSTEM:F'
```

(`*S-1-5-32-544` ist die Administratorengruppe in jeder Windows-Sprache.) Ein Konto ohne Administratorrechte nutzt
wie unter Linux `C:\Users\<Name>\.ssh\authorized_keys`; dieser Weg ist ungetestet. Den Host-Key vergleichst du wie
unter [Server → SSH](servers.de.md#ssh) beschrieben, unter Windows aus `C:\ProgramData\ssh\ssh_host_*_key.pub`.

### Ordnerzugriff „lokal“ (Panel auf demselben Windows-Rechner)

Der zweite Weg unten ist **unter Windows 11 getestet**, der erste nicht:

- **Panel in Docker Desktop auf demselben Windows-10/11-Rechner**, der FXServer-Ordner in den Container
  eingehängt wie unter [Spielserver auf demselben Host](installation.de.md#spielserver-auf-demselben-host).
  Das Panel sieht dann einen Linux-Pfad und nutzt sein eigenes `rsync`, Deploy-Anfragen nehmen also den
  üblichen Weg. Unsere Tests nutzten ein Docker-Volume eines FXServers im Container, keinen Windows-Ordner.
  Auf Windows Server nicht möglich (kein Docker Desktop).
- **Panel als Windows-Dienst auf demselben Rechner**: Lokale Ordner liest und schreibt das Panel nur mit
  Java und nimmt Ordner wie `C:/fivem/server/resources` an (mit Schrägstrichen); das Dienstkonto braucht
  Rechte darauf ([Installation](installation.de.md#ordner-und-ssh-schlussel-fur-den-dienst)). Getestet:
  **Verbindung testen**, der Dateibaum des Deploy-Formulars und eine Deploy-Anfrage von so einem Ordner zu
  einem Server per SSH, mit Rollback ([oben](#panel-als-windows-dienst)). Ein lokaler Ordner als **Ziel** einer
  Deploy-Anfrage ist ungetestet.

### Panel unter Linux, FXServer unter Windows

Alles in der Tabelle ohne Ordnerzugriff geht. Für den Rest den Ordnerzugriff per SSH mit dem OpenSSH-Server
von Windows nutzen ([oben](#ordnerzugriff-per-ssh), unter Windows 11 mit dem Panel als Windows-Dienst
getestet, ein Linux-Panel dagegen ungetestet) oder in den Server-Einstellungen den
Dateizugriff auf **Kein Dateizugriff** stellen: Der Server ist dann weder Quelle noch Ziel von Deploy-Anfragen, Dateien
kopierst du selbst dorthin. Den Windows-Ordner auf dem Linux-Rechner des Panels einzuhängen (etwa per SMB)
und als lokalen Ordner zu nutzen, ist nicht getestet.
