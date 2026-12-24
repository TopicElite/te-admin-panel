# Module

Jede Funktion des Panels ist ein Modul, das Administratoren unter **Einstellungen → Module**
(`/settings/modules`) ein- und ausschalten.

## Was das Abschalten bewirkt

Ist ein Modul aus:

- verschwinden seine Einträge aus der Seitenleiste;
- antworten seine Seiten und API-Routen mit **404 Not Found**, auch `/api/v1/…`;
- verschwinden seine Rechte von den Rechteseiten (Teammitglieder und Tool-Gruppen). Ein Recht, das zu
  mehreren Modulen gehört, bleibt sichtbar, solange eines davon an ist;
- lassen sich seine Scopes für API-Tokens nicht mehr auswählen. Tokens behalten die Scopes, die sie
  schon haben;
- halten seine geplanten Aufgaben an. Aufräumarbeiten, die Daten nach ihrer Aufbewahrungsfrist löschen
  (zwischengespeicherte Discord-Nachrichten, Report-Screenshots, API-Nutzung, Deploy-Backups), laufen
  weiter — ein abgeschaltetes Modul hält Daten also nie länger;
- ignorieren seine Discord-Listener jedes Ereignis, und seine Slash-Befehle und Kontextmenüs werden von
  deinem Discord-Server entfernt. Beim Einschalten registriert das Panel sie neu — ohne Neustart;
- antworten die Routen, die der Spielserver dafür aufruft (`/api/fivem/…`, `/api/internal/…`), mit
  **204 No Content**: Die Bridge zählt das Ereignis als zugestellt, und das Panel speichert nichts.

Vergebene Rechte und Token-Scopes **bleiben erhalten**, solange ein Modul aus ist, und gelten wieder,
sobald es eingeschaltet wird. Unterbrochene Arbeit (eine offene Massen-Entbannung, Discord-Startaufgaben
des Moduls) geht weiter, wenn das Modul wieder an ist.

Nach der Installation sind die Kernfunktionen an. Aus sind die Integrationen (Grafana, Twitch, Plane,
CheaterStats) und jedes Modul, das neben `te_bridge` und `te_staff` ein eigenes Skript auf dem Spielserver
braucht; schalte diese nur ein, wenn das Skript läuft:

| Modul | Braucht |
|---|---|
| Einreise (`immigration`) | ein Einreise-Skript, angebunden über te_bridge ([Einreise](bridge-api.md#einreise)) |
| Handy-Apps (`phone-apps`) | `lb-phone` |
| Multijob (`multijob`) | ein Multijob-Skript, angebunden über te_bridge ([Bereich `multijob`](bridge-api.md#bereiche)), und seine Tabelle als `employment` zugeordnet ([Multijob](game-database.md#multijob)) |
| Jobs (`jobs`) — Skript-Modul | `te_jobs` (kommt mit dem Panel, [Jobs und Welt](jobs-world.md)) |
| Welt (`world`) — Skript-Modul | `te_world` (kommt mit dem Panel, [Jobs und Welt](jobs-world.md)) |
| Garagen (`garages`), Flotte (`fleet`) — Skript-Module | `te_garage` (aus te-scripts, [Fahrzeug-Skripte](vehicle-scripts.de.md#panel)) |
| Coin-Shop (`coinshop`) — Skript-Modul | `te_coinshop` (aus te-scripts, [Wirtschaft](economy.de.md)) |
| Creator Codes (`creator-codes`) — Skript-Modul | `te_creatorcode` (aus te-scripts, [Wirtschaft](economy.de.md)) und das Modul Twitch; das Geld der Belohnungen kommt aus `te_economy`, wenn es läuft |
| Preiskatalog (`economy`) — Skript-Modul | `te_economy` (aus te-scripts, [Wirtschaft](economy.de.md)); bearbeitet dieselben Tabellen wie das Menü von te_economy im Spiel |

Wie ein Skript-Modul aufgebaut ist: [Skript-Module](#script-modules).

Die Einrichtungs-Führung nennt dieselben im Schritt *Module*. Eine Installation, die schon vor diesem
Standard lief, behält diese Module an (das Update schreibt ihren Zustand einmal fest).

Fragt ein eingeschaltetes Modul die Spiel-Datenbank nach einer Tabelle oder Spalte, die es nicht gibt, meldet das
Panel das einmal als Warnung und schweigt dann, bis sich ein Server oder ein Modul ändert.

## Welche Module für meinen Server { #recommendation }

Das Framework macht keinen Unterschied: ESX, QBCore und Qbox kommen über `te_bridge` und die
[Zuordnung der Spiel-Datenbank](game-database.de.md) ins Panel, und die Vorgaben passen für alle drei.
Entscheidend ist, welche Skripte auf dem Server laufen:

| Dein Server | Module |
|---|---|
| Jeder Server mit `te_bridge` (ESX, QBCore, Qbox) | Vorgaben lassen: Charaktere, Fahrzeuge, Lager, Telefonnummern, Live-Map, Fraktionen, Inventar (Items, Shops, Crafting) laufen über die Bridge und die Zuordnung |
| **ohne `te_staff`** (optional, [te_staff](te-staff.de.md)) | *IC-Menü & FiveM-Rechte* (`ic-menu`), *Warteschlange* (`queue`) und *Reports aus dem Spiel* (`ingame-reports`) ausschalten: Sie stellen te_staff ein und wirken ohne es nicht |
| `lb-phone`, ein Multijob-Skript, ein Einreise-Skript | *Handy-Apps*, *Multijob*, *Einreise* einschalten ([Tabelle oben](#was-das-abschalten-bewirkt)) |
| `te_jobs`, `te_world` | *Jobs*, *Welt* einschalten |
| `te_garage` | *Garagen* und für Job-Flotten *Flotte* einschalten |
| `te_coinshop`, `te_creatorcode` | *Coin-Shop*, *Creator Codes* einschalten (braucht *Twitch*) |
| `te_economy`, Preise sollen auch im Panel geändert werden | *Preiskatalog* einschalten |
| kein Discord-Support (Tickets, Voice-Support) | die nicht genutzten Discord-Module ausschalten; *Tickets* zuletzt, nach *Ticket-Formular* und *Reports aus dem Spiel* |
| keine Deploys zwischen Servern, kein txAdmin | *Deploy-Anfragen*, *txAdmin* (und damit *txAdmin-Configs*, *Wartungsmodus*) ausschalten |

Ausprobieren kostet nichts: Ein abgeschaltetes Modul behält Daten und Rechte und kommt so zurück, wie es war.

## Abhängigkeiten

Manche Module brauchen andere. Der Schalter lehnt dann ab und nennt den Grund:

- Ein Modul lässt sich nicht **ab**schalten, solange ein aktives Modul es braucht
  (z. B. *Tickets*, solange *Ticket-Formular* oder *Reports aus dem Spiel* an ist);
- ein Modul lässt sich nicht **ein**schalten, solange ein Modul aus ist, das es braucht;
- **Kernmodule** (Panel-Kern, Nutzer & Rechte, Dashboard, Handbuch) lassen sich nicht abschalten.

Jedes Schalten landet im Protokoll (**Einstellungen → Protokoll**).

## Modulliste

| Gruppe | Module (Schlüssel) |
|---|---|
| Kern | Panel-Kern (`panel`, Kern: Anmeldung, Einrichtung, Einstellungen, Profil, die Verbindungsprüfung des Spielservers sowie Betreten/Verlassen), Nutzer & Rechte (`users`, Kern), Dashboard (`dashboard`, Kern), Handbuch (`docs`, Kern), Sanktionen (`sanctions`), Notizen & Beobachtung (`notes`), Quick-Links (`quicklinks`), API-Tokens (`api-tokens`) |
| Discord | Tickets (`tickets`), Ticket-Formular (`ticket-form`, braucht Tickets), Support-Bewertungen (`support-ratings`), Voice-Support (`voice-support`), Discord-Sanktionen (`discord-sanctions`), Discord-Community (`discord-community`), Discord-Logs (`discord-logs`), Embed-Builder (`embed-builder`), Changelog & Roadmap (`changelog`) |
| FiveM-Spieldaten | Charaktere (`characters`), Fahrzeuge & Kennzeichen (`vehicles`, braucht Charaktere), Lager (`stashes`), Telefonnummern (`phone-numbers`, braucht Charaktere), Live-Map (`livemap`), Reports aus dem Spiel (`ingame-reports`, braucht Tickets), Multijob (`multijob`, braucht Charaktere), Fraktionen (`factions`), IC-Menü & FiveM-Rechte (`ic-menu`), Warteschlange (`queue`) |
| Skripte | Handy-Apps (`phone-apps`, braucht Charaktere), Inventar (`inventory`) und jedes installierte Skript-Modul (Jobs `jobs`, Welt `world`, …) |
| Betrieb und Integrationen | Deploy (`deploy`), txAdmin (`txadmin`), txAdmin-Configs (`txadmin-configs`, braucht txAdmin), Grafana (`grafana`), Twitch (`twitch`), Plane (`plane`), CheaterStats (`cheaterstats`, braucht Security-Prüfung), Security-Prüfung (`security`), Massen-Entbannung (`mass-unban`, braucht Sanktionen), Import (`import`, braucht Sanktionen; siehe [import.de.md](import.de.md)), Wartungsmodus (`maintenance`, braucht txAdmin), Support-Aktivität (`support-activity`), Einreise (`immigration`) |

Wer **API-Tokens** abschaltet, schließt die gesamte `/api/v1`-API.

## Skript-Module { #script-modules }

Ein **Skript-Modul** gehört zu einem eigenen Spielskript und liegt komplett in einem Ordner `script-modules/<modul>/`:
Code, Seiten, Texte, Datenbank-Änderungen und seine Handbuch-Seite. Das Panel findet beim Start jeden vorhandenen
Modul-Ordner; fehlt der Ordner, gibt es das Modul nicht. Dieses Release enthält **jobs**,
**world**, **garages** (mit Flotte), **coinshop**, **creator-codes** und **economy**.

Ein Skript-Modul

- meldet sich mit einem Objekt an, das `ScriptModule` umsetzt (Module, Rechte, Einstellungen, Handbuch-Seiten,
  Seiten-Stellen);
- speichert seine Rechte in der Tabelle `module_permission` statt in Spalten; sie erscheinen auf den Rechteseiten und
  in Tool-Gruppen wie jedes andere Recht;
- bringt seine Texte in `src/main/resources/i18n/<modul>.properties` (Englisch) und `<modul>_de.properties` mit;
- bringt seine Datenbank-Änderungen in `src/main/resources/db/changelog/modules/<modul>.yaml` mit; der Master-Changelog
  bindet den Ordner zuletzt ein, ein später hinzugefügtes Modul legt seine Tabellen also beim nächsten Start an;
- ergänzt Seiten des Kerns über **Seiten-Stellen** (etwa Knöpfe auf der Charakter-Seite oder Reiter auf der
  Fraktionsseite) und Kernfunktionen über Kern-Schnittstellen (Garagen auf der Fahrzeugseite, Preise der Ankauf-Shops).

**Läuft die Resource?** te_bridge meldet dem Panel die gestarteten Resources seines Servers (in der Antwort auf
„Verbindung testen“ und nach jedem Start oder Stopp einer Resource), dieselbe Liste, nach der die Zuordnung der
Game-Datenbank geht. Läuft die Resource von **Jobs** oder **Welt** auf dem Hauptserver nicht, zeigen ihre Seiten einen
Hinweis statt Daten und ändern nichts. Gibt es noch keine Meldung (ältere Bridge, Server noch nicht erreicht), sagt
der Hinweis das; „Verbindung testen“ auf der Server-Seite holt die Liste.

## Für Entwickler

Kern-Module, ihre Routen, Einträge in der Seitenleiste und Abhängigkeiten stehen in
`src/main/kotlin/de/topicelite/admin_panel/modules/PanelModules.kt`; die Rechte und die Module, zu denen
sie gehören, in `PanelPermissions.kt`. Skript-Module erklären dasselbe in ihrem `ScriptModule`-Objekt; `ModuleRegistry`
führt beide. Eine neue Seite muss ihre Route bei ihrem Modul eintragen, sonst bleibt sie erreichbar, wenn das Modul aus
ist.

Ein Modul-Ordner hat `src/main/kotlin/de/topicelite/admin_panel/scriptmodules/<modul>/`, `src/main/resources/`,
`src/test/kotlin/` und `docs/handbook/`; Gradle nimmt jeden vorhandenen Ordner in den einen Build des Panels auf. Der Kern
nennt nie ein Skript-Modul: Er liest Rechte mit `WebUserPermissions.has("…")`, zeigt Seiten-Stellen mit
`@pageSlots.of('<stelle>', webUser)` und fragt Kern-Schnittstellen (`GarageDirectory`, `SellPriceSource`, `DefaultJobSource`, `SearchSource`,
`FilesPublishedEvent`). `ScriptModuleBoundaryTest` lässt den Build scheitern, wenn der Kern ein Modul nennt oder ein Modul
ein anderes nutzt, das es nicht per `requires` nennt. Ein Schema-Profil für die Resource eines Moduls (`game-schema/*.yml`)
liegt im Modul-Ordner, nicht im Kern.

Hintergrundfunktionen nennen ihr Modul mit `@BelongsToModule("<key>")` an der Klasse oder Methode:

- `@Scheduled`-Aufgaben werden übersprungen, solange das Modul aus ist (`ModuleJobGuard`); eine
  Aufräumarbeit, die Daten nach ihrer Aufbewahrungsfrist löscht, setzt `runsWhenOff = true`;
- JDA-Listener bekommen keine Ereignisse, und JDA-Ready-Callbacks laufen nicht, solange es aus ist; ein
  Callback läuft, sobald sein Modul eingeschaltet wird;
- eine Klasse, die mehreren Modulen dient, gehört zum Kernmodul `panel` und prüft in jedem Zweig
  `ModuleService.isEnabled(...)`;
- Slash-Befehle sind je Modul in `SlashCommands` aufgelistet.

`ModuleOwnershipTest` lässt den Build scheitern, wenn eine geplante Aufgabe, ein Listener, ein
Ready-Callback oder eine Controller-Route kein Modul hat. Anderer Code, der nur bei eingeschaltetem
Modul laufen soll, fragt `ModuleService.isEnabled("<key>")` ab oder hört auf `ModuleToggledEvent`.
