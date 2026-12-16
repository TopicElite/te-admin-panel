# Architektur

Ein Überblick für Mitwirkende: woraus das Panel besteht, welchen Weg eine Anfrage nimmt und wo welches
Thema im Code liegt. Die lokale Umgebung steht unter [Entwicklung](development.de.md).

## Stack { #stack }

| Teil | Technik |
|---|---|
| Backend | Kotlin auf der JVM 25, Spring Boot 4, Gradle (Kotlin-DSL, immer über den Wrapper) |
| Webseiten | Thymeleaf, auf dem Server gerendert; CSS und JavaScript ohne Build-Schritt |
| Panel-Datenbank | MariaDB, MySQL oder PostgreSQL, Schema per Liquibase, Hibernate prüft nur |
| Spiel-Datenbank | MySQL/MariaDB jedes Spielservers, gelesen und geschrieben mit jOOQ über die [Zuordnung](game-database.de.md) |
| Anmeldung | Discord OAuth2 mit Spring Security, optional weitere [Login-Anbieter](login-providers.de.md), die mit Discord verknüpft werden |
| Discord | JDA, der Bot läuft im Panel |
| Spielserver | die Lua-Resources `te_bridge` und `te_staff` |

## Schichten und Pakete { #layers }

```
driver/controllers  →  services  →  repositories  →  entities
```

Controller nehmen die Anfrage an, prüfen das Recht und geben an einen Service weiter; Services enthalten die
Logik und die Transaktionen; Repositories sprechen mit der Datenbank. Prüfungen, die für jeden Aufrufer
gelten müssen (Browser wie API-Token), gehören in den Service, nicht in den Controller.

Unter `de.topicelite.admin_panel`:

| Paket | Inhalt |
|---|---|
| `driver/controllers` | Web-Controller; `api/` die REST-Controller (`api/v1` für Tokens) |
| `services` | Fachlogik, nach Thema gegliedert (`deploy`, `economy`, `fivem`, `txadmin`, …) |
| `entities`, `repositories`, `enums` | JPA-Modell der Panel-Datenbank |
| `settings`, `modules`, `onboarding`, `setup`, `branding`, `i18n` | Einstellungs-Register, Modul-Register, Einrichtungs-Führung, erster Start, Erscheinungsbild, Sprachen |
| `security`, `sso` | Header, CSP, Rate-Limits; weitere Login-Anbieter |
| `discord` | Anbindung an den Bot, Listener, Befehle, Nachrichtenvorlagen |
| `gameserver`, `gameschema`, `inventory`, `dataimport` | Server und Dateizugriff, Zuordnung der Spiel-Datenbank, Items in der Spiel-Datenbank, Import |
| `configs`, `utils` | Spring-Konfiguration, kleine Helfer |

## Wege einer Anfrage { #request-paths }

| Pfad | Angemeldet über |
|---|---|
| Webseiten und ihre AJAX-Aufrufe | Discord-Sitzung (+ CSRF) |
| `/api/fivem/**`, `/api/internal/**` | Signatur der Bridge (HMAC mit dem Schlüssel des Servers, Zeitstempel, Nonce) und Quelladresse, siehe [Bridge-Schnittstelle](bridge-api.de.md#signierte-anfragen) |
| `/api/v1/**` | persönlicher API-Token, eigene Security-Kette ohne Sitzung und CSRF, siehe [API](api.de.md) |
| `/api/plane/**` | HMAC des Plane-Webhooks |

Die Gegenrichtung, vom Panel zum Spielserver, geht an den HTTP-Handler von `te_bridge` (Routen `/v1/...`)
oder, für Server, die das Panel nicht direkt aufruft, über die Postfach-Tabelle `te_bridge_actions`.

## Anmeldung und Rechte { #login-and-rights }

1. Ohne Discord-Login in den Einstellungen startet das Panel im Einrichtungsmodus und leitet jede Anfrage
   nach `/setup`, geschützt durch einen Einmal-Code ([erster Start](owner-and-permissions.de.md)).
2. Nach dem Discord-Login lädt das Panel das Teammitglied über die Discord-ID. Owner kommen aus der
   Konfiguration (`panel.owners`) und brauchen keine Team-Rolle; Administratoren werden von Ownern ernannt.
3. Jede Anfrage prüft, dass das Mitglied aktiv und nicht gesperrt ist.
4. Panel-Rechte (`WebUserPermissions`) sind die eigenen Rechte des Mitglieds **oder** die seiner
   Tool-Gruppen — Gruppen fügen nur hinzu, nehmen nie weg. Rechte im Spiel (`IcPermissions`) kommen ebenso
   aus IC-Gruppen.

## Datenbanken { #databases }

- **Panel-Datenbank:** Treiber und Dialekt ergeben sich aus der JDBC-URL. Jede Schemaänderung ist ein
  neues Liquibase-Changeset ([Datenbanken](database.de.md)); Hibernate läuft mit `ddl-auto=validate`, IDs
  sind `IDENTITY`.
- **Spiel-Datenbank:** ein Verbindungspool je eingerichtetem Server. Im Code steht kein festes ESX-Schema:
  Tabellen und Spalten kommen aus der [Zuordnung der Spiel-Datenbank](game-database.de.md) (Framework- und
  Skript-Profile plus Anpassungen je Server), Abfragen baut jOOQ, Namen nur aus der Zuordnung, Werte nur als
  Parameter.

## Module { #modules }

Jede Funktion gehört zu einem [Modul](modules.de.md) im Register `PanelModules`. Ein abgeschaltetes Modul hat
keine Seiten und keine API-Routen (`404`), seine Hintergrund-Jobs ruhen, seine Discord-Listener bekommen
keine Ereignisse, und die Bridge-Routen dahinter antworten mit `204`. Menüpunkte und die auf den
Rechteseiten angebotenen Rechte kommen aus demselben Register. Ein Test schlägt für jeden Controller, Job
oder Listener ohne Modul fehl.

## Discord { #discord }

Der Bot ist ein `DiscordGateway`, kein festes Bean: Das Panel startet ohne Token, und die Verbindung wird
neu aufgebaut, wenn sich die Einstellungen ändern. Kanäle und Rollen werden in den Einstellungen Ereignissen
zugeordnet; ein Ereignis ohne Kanal wird übersprungen. Mehrere Panel-Instanzen können sich einen Bot teilen —
nur die Instanz mit **Diese Instanz sendet an Discord** schreibt nach Discord und registriert die
Slash-Commands.

## Oberfläche { #frontend }

- Kein Build-Schritt: Templates in `src/main/resources/templates`, CSS und JavaScript in `static/`,
  Bibliotheken liegen in `static/vendor/` (kein CDN).
- Strikte Content Security Policy mit Nonce: Jeder `<script>`-Block trägt `th:nonce`, es gibt keine
  Inline-Handler; Knöpfe nutzen `data-action` und `TEActions.register` ([Sicherheit](security.de.md)).
- Jeder sichtbare Text ist ein Schlüssel in `messages.properties` (Englisch) und `messages_de.properties`
  (Deutsch); siehe *Texte und Sprachen* unter [Entwicklung](development.de.md).

## Konventionen { #conventions }

- Zeiten werden in UTC gespeichert und gerechnet (`utcNow()`), angezeigt in der Systemzeitzone der Einstellungen
  (Templates `#times`, Skripte `TEI18n.dateTime`). Geplante Jobs (`@Scheduled(cron = …)`) tragen keine `zone`: sie
  laufen in der Systemzeitzone, auch nach einer Änderung.
- Flash-Attribute müssen serialisierbar sein (sie liegen in der JDBC-Sitzung).
- Das Löschen wichtiger Objekte fragt nach dem Namen, und der Controller prüft ihn, nicht nur der Browser.
- Code und Doku ändern sich im selben Commit; das Handbuch in `docs/handbook/` erscheint auf dieser Website
  und im Panel.

## Tests und CI { #tests }

Jeder Push baut das Panel und führt die Tests, die JavaScript-Tests (`node --test`) und `luacheck` über die
Lua-Resources aus. Weitere Scans (CodeQL, Trivy, Gitleaks) laufen auf dem Hauptzweig. Wie man Panel und einen
Test-Spielserver lokal startet, steht unter [Entwicklung](development.de.md).
