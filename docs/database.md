# Databases

The panel uses two databases:

| Database | What it holds | Supported |
|---|---|---|
| **Panel database** | Everything the panel owns: users, permissions, sanctions, settings, logs, sessions | MariaDB 10.6+, MySQL 8.0+, PostgreSQL 14+ |
| **Game database** | The FiveM server's own database (characters, vehicles, jobs …), read and written through the panel's FiveM features | MySQL and MariaDB (whatever oxmysql talks to) |

This page is about the **panel database**. The panel creates and updates its schema itself; you
only provide an empty database and a user that may change it.

## Choosing a database

Pick whichever you already run. The panel detects the type from the JDBC URL — there is no
separate switch, and all three drivers are included.

| Type | Minimum version | Notes |
|---|---|---|
| MariaDB | 10.6 | Create the database with `utf8mb4` (see below) |
| MySQL | 8.0 | `utf8mb4` is the default since 8.0 |
| PostgreSQL | 14 | Use `UTF8` encoding (the default) |

All three are tested on every change (Liquibase + Hibernate schema validation against real
servers in CI).

## Connection settings

| Property | Environment variable | Example |
|---|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | see the table below |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | `te_panel` |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | — |

JDBC URLs:

| Type | URL |
|---|---|
| MariaDB | `jdbc:mariadb://db-host:3306/te_panel` |
| MySQL | `jdbc:mysql://db-host:3306/te_panel` |
| PostgreSQL | `jdbc:postgresql://db-host:5432/te_panel` |

`db-host` is the database server as seen from the panel: `127.0.0.1` for the JAR on the same host,
`host.docker.internal` for the panel in Docker and the database on the Docker host (`127.0.0.1` would be
the container itself), otherwise the server's name or IP.

## Three ways to provide the database

### 1. Bundled database (Docker Compose)

The Compose setup can start a database next to the panel, so there is nothing to prepare. For
production, `deploy/docker-compose.yml` starts MariaDB ([installation](installation.md#with-docker)).
The development setup `docker/dev/compose.yml` ([development.md](development.md)) has MariaDB by
default, PostgreSQL and MySQL through the profiles `postgres` and `mysql`.

Database name, user and password come from the `.env` file. The data lives in a Docker volume.

### 2. Existing server, new database and own user

If you already run MariaDB, MySQL or PostgreSQL, create **one new database** and **one user that
only has permissions on it**, then point the panel at it through `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` (in the `.env` file with Docker, or as
the properties above when you run the JAR).

The user needs to create and alter tables in that database (the panel migrates its schema on
start); it needs no permissions anywhere else. Replace the password before running the snippets.

**MariaDB / MySQL**

```sql
CREATE DATABASE te_panel CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'te_panel'@'%' IDENTIFIED BY 'change-me';
GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'%';
FLUSH PRIVILEGES;
```

`'%'` accepts the user from any address. Replace it, in all three lines, with where the panel really
connects from:

| Panel | Host part |
|---|---|
| JAR on the same host (URL with `127.0.0.1`) | `'localhost'` ([below](#3-running-the-jar-without-docker)) |
| Docker, database on the Docker host | `'172.16.0.0/255.240.0.0'`, Docker's default address pool ([below](#database-on-the-docker-host)) |
| on another host | its address or network, for example `'10.0.0.%'` |

**PostgreSQL**

```sql
CREATE USER te_panel WITH PASSWORD 'change-me';
CREATE DATABASE te_panel OWNER te_panel ENCODING 'UTF8';
```

As the owner, the user may create tables in the database's `public` schema (required since
PostgreSQL 15, where `public` is no longer writable for everyone). Which addresses may log in is
decided by `pg_hba.conf`; most packages allow `127.0.0.1` already.

#### Database on the Docker host

With the panel in Docker and the database server installed directly on the host, the panel connects
from the gateway of its Compose network (an address in `172.16.0.0/12`), not from `127.0.0.1`. Three
things follow:

1. **URL** with `host.docker.internal`, for example
   `SPRING_DATASOURCE_URL=jdbc:mariadb://host.docker.internal:3306/te_panel`
   ([installation](installation.md#with-an-existing-database)).
2. **User** for that network:

   ```sql
   -- MariaDB / MySQL
   CREATE USER 'te_panel'@'172.16.0.0/255.240.0.0' IDENTIFIED BY 'change-me';
   GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'172.16.0.0/255.240.0.0';
   ```

   ```text
   # PostgreSQL, pg_hba.conf, then reload the server
   host  te_panel  te_panel  172.16.0.0/12  scram-sha-256
   ```

3. **Listen address:** MariaDB/MySQL and PostgreSQL packages often listen on `127.0.0.1` only, which
   the container does not reach. Let them listen on the Docker bridge as well, for example
   `bind-address = 0.0.0.0` in the `[mysqld]` section (MariaDB/MySQL) or
   `listen_addresses = '*'` in `postgresql.conf`, and restart the database server. Keep port 3306/5432
   closed to the internet in your firewall.

The panel's log says which part is missing: `Connection refused` (listen address),
`Access denied for user 'te_panel'@'172.…'` (user), `no pg_hba.conf entry` (PostgreSQL).

### 3. Running the JAR without Docker

Same as option 2: create the database and user with the snippet for your type and set the three
connection properties (environment variables or `application.properties`). With the database on the same
host, the user only needs to connect locally:

```sql
-- MariaDB / MySQL
CREATE DATABASE te_panel CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'te_panel'@'localhost' IDENTIFIED BY 'change-me';
GRANT ALL PRIVILEGES ON te_panel.* TO 'te_panel'@'localhost';
```

`'localhost'` also covers the connection over `127.0.0.1`. If your server runs with `skip_name_resolve`,
create the user as `'te_panel'@'127.0.0.1'` instead. `deploy/jar/panel.env.example` uses the same names:
`jdbc:mariadb://127.0.0.1:3306/te_panel`, user `te_panel`.

## How the schema is managed

- The schema is defined by **Liquibase** changelogs shipped inside the panel
  (`src/main/resources/db/changelog/`). On every start Liquibase applies the changes that are
  still missing and records them in the tables `DATABASECHANGELOG` and `DATABASECHANGELOGLOCK`.
- Hibernate then only **validates** the schema (`spring.jpa.hibernate.ddl-auto=validate`). If the
  database and the panel version do not match, the panel refuses to start instead of writing
  into a wrong schema.
- On the first start the log shows `SQL Precondition failed. Expected '1' got '0'` for changes meant for
  another database type, and on MariaDB/MySQL a few Liquibase warnings `Due to mariadb SQL limitations, …
  will lose primary key/autoincrement/not null settings` (`mysql` instead of `mariadb` on MySQL). Both are expected; the tables keep their keys.
- A fresh database gets some start data: a dashboard quick link to the manual and ACE templates
  for the tablet moderation.
- Web sessions are stored in the panel database too (tables `SPRING_SESSION` and
  `SPRING_SESSION_ATTRIBUTES`), so a restart does not log anybody out.

**Upgrading** is starting the new version: Liquibase applies its new changes. Take a backup of
the panel database before upgrading.

Some changes fill in data before they tighten a column. Since `0.1.0` the player name
(`users.username`), the Discord ID (`users.discord_id_long`) and the reason of a warning
(`user_warn.reason`) must not be empty: rows written by hand without them get `System`, the negative
row id (the Discord ID is unique, so not a shared `0`) and an empty reason when you upgrade.

Tables that grow with the game are cleaned up every night: the team actions from the game (`team_action`)
after the days of the setting `ic-menu.team-action-retention-days` (default 180), among others.

**Do not change the schema by hand.** Liquibase stores a checksum of every applied change; a
manually altered table is either rejected by the validation or breaks a later migration.

## For developers

- Every entity change needs a new changeset file under `db/changelog/changes/` (next free
  number) and an `include` in `db.changelog-master.yaml`. Never edit a changeset that has been
  released.
- Use plain Liquibase types (`BIGINT`, `INT`, `VARCHAR(n)`, `DATE`) or the `type.*` properties
  from the master file for booleans (`${type.boolean}`), timestamps (`${type.datetime}`), long
  text (`${type.text}`), binary data (`${type.blob}`), floating point (`${type.double}`,
  `${type.float}`) and ordinal enums (`${type.tinyint}`). They match what Hibernate expects on
  each database; Liquibase's own `BOOLEAN` and `BLOB` do not (TINYINT on MySQL, OID on
  PostgreSQL).
- IDs use `GenerationType.IDENTITY` (auto increment). Long strings use
  `@Column(length = Length.LONG32)`, not `@Lob` (that would be a large object on PostgreSQL).
- Custom SQL (native queries, `JdbcTemplate`, `@Formula`) must run on all three databases:
  no backticks, `IFNULL`, `GROUP_CONCAT`, `ON DUPLICATE KEY`, `FROM_UNIXTIME` or
  `CAST(… AS SIGNED/CHAR/DATETIME)`.
- The tests in `src/test/kotlin/…/persistence/` start MariaDB, MySQL and PostgreSQL with
  Testcontainers (Docker required) and run the full migration plus validation on each.
