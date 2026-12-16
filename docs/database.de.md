# Datenbanken

Das Panel nutzt zwei Datenbanken:

| Datenbank | Was sie enthält | Unterstützt |
|---|---|---|
| **Panel-Datenbank** | Alles, was dem Panel gehört: Benutzer, Rechte, Sanktionen, Einstellungen, Protokolle, Sitzungen | MariaDB 10.6+, MySQL 8.0+, PostgreSQL 14+ |
| **Spiel-Datenbank** | Die eigene Datenbank des FiveM-Servers (Charaktere, Fahrzeuge, Jobs …), gelesen und geschrieben über die FiveM-Funktionen des Panels | MySQL und MariaDB (alles, womit oxmysql spricht) |

Diese Seite behandelt die **Panel-Datenbank**. Das Panel legt sein Schema selbst an und hält es aktuell;
du stellst nur eine leere Datenbank und einen Benutzer bereit, der sie ändern darf.

## Datenbank wählen

Nimm die, die du ohnehin schon betreibst. Das Panel erkennt den Typ an der JDBC-URL — es gibt keinen
eigenen Schalter, und alle drei Treiber sind enthalten.

| Typ | Mindestversion | Hinweise |
|---|---|---|
| MariaDB | 10.6 | Datenbank mit `utf8mb4` anlegen (siehe unten) |
| MySQL | 8.0 | `utf8mb4` ist seit 8.0 der Standard |
| PostgreSQL | 14 | Kodierung `UTF8` verwenden (der Standard) |

Alle drei werden bei jeder Änderung getestet (Liquibase und Hibernate-Schemaprüfung gegen echte
Server in der CI).

## Verbindungseinstellungen

| Property | Umgebungsvariable | Beispiel |
|---|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | siehe Tabelle unten |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | `te_panel` |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | — |

JDBC-URLs:

| Typ | URL |
|---|---|
| MariaDB | `jdbc:mariadb://db-host:3306/te_panel` |
| MySQL | `jdbc:mysql://db-host:3306/te_panel` |
| PostgreSQL | `jdbc:postgresql://db-host:5432/te_panel` |

`db-host` ist der Datenbankserver aus Sicht des Panels: `127.0.0.1` für die JAR auf demselben Host,
`host.docker.internal` für das Panel in Docker mit der Datenbank auf dem Docker-Host (`127.0.0.1` wäre der
Container selbst), sonst Name oder IP des Servers.

## Drei Wege, die Datenbank bereitzustellen

### 1. Mitgelieferte Datenbank (Docker Compose)

Der Compose-Aufbau kann neben dem Panel eine Datenbank starten, du musst also nichts vorbereiten. Für
den Betrieb startet `deploy/docker-compose.yml` MariaDB ([Installation](installation.de.md#mit-docker)).
Der Entwicklungsaufbau `docker/dev/compose.yml` ([development.de.md](development.de.md)) bringt
standardmäßig MariaDB mit, PostgreSQL und MySQL über die Profile `postgres` und `mysql`.

Datenbankname, Benutzer und Passwort kommen aus der Datei `.env`. Die Daten liegen in einem
Docker-Volume.

### 2. Vorhandener Server, neue Datenbank und eigener Benutzer

Betreibst du schon MariaDB, MySQL oder PostgreSQL, leg **eine neue Datenbank** und **einen Benutzer an,
der nur auf ihr Rechte hat**. Dann richte das Panel über `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME` und `SPRING_DATASOURCE_PASSWORD` darauf aus (mit Docker in der Datei `.env`,
beim Start der JAR als die Properties oben).

Der Benutzer muss in dieser Datenbank Tabellen anlegen und ändern dürfen (das Panel migriert sein Schema
beim Start); anderswo braucht er keine Rechte. Ersetze das Passwort, bevor du die Schnipsel ausführst.

**MariaDB / MySQL**

```sql
CREATE DATABASE te_panel CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'te_panel'@'%' IDENTIFIED BY 'change-me';
GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'%';
FLUSH PRIVILEGES;
```

`'%'` lässt den Benutzer von jeder Adresse zu. Ersetze es, in allen drei Zeilen, durch die Stelle, von der
das Panel wirklich kommt:

| Panel | Host-Teil |
|---|---|
| JAR auf demselben Host (URL mit `127.0.0.1`) | `'localhost'` ([unten](#3-die-jar-ohne-docker-betreiben)) |
| Docker, Datenbank auf dem Docker-Host | `'172.16.0.0/255.240.0.0'`, Dockers Standard-Adressbereich ([unten](#datenbank-auf-dem-docker-host)) |
| auf einem anderen Host | dessen Adresse oder Netz, zum Beispiel `'10.0.0.%'` |

**PostgreSQL**

```sql
CREATE USER te_panel WITH PASSWORD 'change-me';
CREATE DATABASE te_panel OWNER te_panel ENCODING 'UTF8';
```

Als Besitzer darf der Benutzer Tabellen im Schema `public` der Datenbank anlegen (nötig seit
PostgreSQL 15, wo `public` nicht mehr für alle beschreibbar ist). Welche Adressen sich anmelden dürfen,
entscheidet `pg_hba.conf`; die meisten Pakete lassen `127.0.0.1` schon zu.

#### Datenbank auf dem Docker-Host

Läuft das Panel in Docker und der Datenbankserver direkt auf dem Host, verbindet sich das Panel vom
Gateway seines Compose-Netzes (eine Adresse in `172.16.0.0/12`), nicht von `127.0.0.1`. Daraus folgen drei
Dinge:

1. **URL** mit `host.docker.internal`, zum Beispiel
   `SPRING_DATASOURCE_URL=jdbc:mariadb://host.docker.internal:3306/te_panel`
   ([Installation](installation.de.md#mit-einer-vorhandenen-datenbank)).
2. **Benutzer** für dieses Netz:

   ```sql
   -- MariaDB / MySQL
   CREATE USER 'te_panel'@'172.16.0.0/255.240.0.0' IDENTIFIED BY 'change-me';
   GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'172.16.0.0/255.240.0.0';
   ```

   ```text
   # PostgreSQL, pg_hba.conf, danach den Server neu laden
   host  te_panel  te_panel  172.16.0.0/12  scram-sha-256
   ```

3. **Lauschadresse:** MariaDB-/MySQL- und PostgreSQL-Pakete lauschen oft nur auf `127.0.0.1`, das der
   Container nicht erreicht. Lass sie auch auf der Docker-Bridge lauschen, zum Beispiel
   `bind-address = 0.0.0.0` im Abschnitt `[mysqld]` (MariaDB/MySQL) oder `listen_addresses = '*'` in
   `postgresql.conf`, und starte den Datenbankserver neu. Port 3306/5432 bleibt in der Firewall zum
   Internet hin zu.

Welcher Teil fehlt, sagt das Log des Panels: `Connection refused` (Lauschadresse),
`Access denied for user 'te_panel'@'172.…'` (Benutzer), `no pg_hba.conf entry` (PostgreSQL).

### 3. Die JAR ohne Docker betreiben

Wie Weg 2: Leg Datenbank und Benutzer mit dem Schnipsel für deinen Typ an und setz die drei
Verbindungs-Properties (Umgebungsvariablen oder `application.properties`). Liegt die Datenbank auf
demselben Host, muss sich der Benutzer nur lokal anmelden:

```sql
-- MariaDB / MySQL
CREATE DATABASE te_panel CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'te_panel'@'localhost' IDENTIFIED BY 'change-me';
GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'localhost';
```

`'localhost'` deckt auch die Verbindung über `127.0.0.1` ab. Läuft dein Server mit `skip_name_resolve`,
leg den Benutzer stattdessen als `'te_panel'@'127.0.0.1'` an. `deploy/jar/panel.env.example` nutzt
dieselben Namen: `jdbc:mariadb://127.0.0.1:3306/te_panel`, Benutzer `te_panel`.

## Wie das Schema verwaltet wird

- Das Schema ist durch **Liquibase**-Changelogs festgelegt, die im Panel mitgeliefert werden
  (`src/main/resources/db/changelog/`). Bei jedem Start spielt Liquibase die noch fehlenden Änderungen
  ein und vermerkt sie in den Tabellen `DATABASECHANGELOG` und `DATABASECHANGELOGLOCK`.
- Hibernate **prüft** das Schema danach nur noch (`spring.jpa.hibernate.ddl-auto=validate`). Passen
  Datenbank und Panel-Version nicht zusammen, startet das Panel nicht, statt in ein falsches Schema zu
  schreiben.
- Beim ersten Start stehen im Log `SQL Precondition failed. Expected '1' got '0'` für Änderungen, die für
  einen anderen Datenbanktyp gedacht sind, und bei MariaDB/MySQL ein paar Liquibase-Warnungen `Due to mariadb
  SQL limitations, … will lose primary key/autoincrement/not null settings` (bei MySQL `mysql` statt `mariadb`). Beides ist normal; die
  Tabellen behalten ihre Schlüssel.
- Eine frische Datenbank bekommt ein paar Startdaten: einen Quick Link zum Handbuch auf dem Dashboard
  und ACE-Vorlagen für die Tablet-Moderation.
- Auch die Web-Sitzungen liegen in der Panel-Datenbank (Tabellen `SPRING_SESSION` und
  `SPRING_SESSION_ATTRIBUTES`), ein Neustart meldet also niemanden ab.

**Aktualisieren** heißt: die neue Version starten. Liquibase spielt ihre neuen Änderungen ein. Sichere
die Panel-Datenbank vor dem Aktualisieren.

Manche Änderungen füllen Daten auf, bevor sie eine Spalte strenger machen. Seit `0.1.0` dürfen der
Spielername (`users.username`), die Discord-ID (`users.discord_id_long`) und der Grund einer Verwarnung
(`user_warn.reason`) nicht leer sein: Zeilen, die von Hand ohne sie geschrieben wurden, bekommen beim
Aktualisieren `System`, die negative Zeilen-ID (die Discord-ID ist eindeutig, also keine gemeinsame `0`)
bzw. einen leeren Grund.

Tabellen, die mit dem Spiel wachsen, räumt das Panel jede Nacht auf, unter anderem die Team-Aktionen aus dem Spiel
(`team_action`) nach den Tagen der Einstellung `ic-menu.team-action-retention-days` (Standard 180).

**Ändere das Schema nicht von Hand.** Liquibase speichert eine Prüfsumme jeder eingespielten Änderung;
eine von Hand geänderte Tabelle fällt entweder bei der Prüfung durch oder bricht eine spätere Migration.

## Für Entwickler

- Jede Änderung an einer Entity braucht eine neue Changeset-Datei unter `db/changelog/changes/`
  (nächste freie Nummer) und ein `include` in `db.changelog-master.yaml`. Bearbeite nie ein Changeset,
  das schon veröffentlicht ist.
- Verwende schlichte Liquibase-Typen (`BIGINT`, `INT`, `VARCHAR(n)`, `DATE`) oder die
  `type.*`-Properties aus der Master-Datei für Booleans (`${type.boolean}`), Zeitstempel
  (`${type.datetime}`), lange Texte (`${type.text}`), Binärdaten (`${type.blob}`), Gleitkommazahlen
  (`${type.double}`, `${type.float}`) und ordinale Enums (`${type.tinyint}`). Sie passen zu dem, was
  Hibernate auf jeder Datenbank erwartet; Liquibases eigene Typen `BOOLEAN` und `BLOB` tun das nicht
  (TINYINT auf MySQL, OID auf PostgreSQL).
- IDs verwenden `GenerationType.IDENTITY` (Auto-Increment). Lange Strings verwenden
  `@Column(length = Length.LONG32)`, nicht `@Lob` (das wäre auf PostgreSQL ein Large Object).
- Eigenes SQL (Native Queries, `JdbcTemplate`, `@Formula`) muss auf allen drei Datenbanken laufen:
  keine Backticks, kein `IFNULL`, `GROUP_CONCAT`, `ON DUPLICATE KEY`, `FROM_UNIXTIME` oder
  `CAST(… AS SIGNED/CHAR/DATETIME)`.
- Die Tests in `src/test/kotlin/…/persistence/` starten MariaDB, MySQL und PostgreSQL mit
  Testcontainers (Docker nötig) und führen auf jeder die vollständige Migration samt Prüfung aus.
