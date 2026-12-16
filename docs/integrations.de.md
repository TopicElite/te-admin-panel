# Integrationen

Integrationen verbinden das Panel mit Diensten außerhalb davon. Jede ist ein [Modul](modules.de.md):
Sie ist **nach der Installation aus**, und solange sie aus ist, antworten ihre Seiten mit 404 und ihre
Einstellungen sind ausgeblendet.

Eingerichtet wird alles in der Weboberfläche unter **Einstellungen → Integrationen** (nur für
Administratoren):

1. Öffne die Integration und klick auf **Einschalten**.
2. Füll ihre Einstellungen aus und speichere. Geheimnisse (Passwörter, Tokens) werden verschlüsselt
   gespeichert und nie wieder angezeigt, siehe [Konfiguration](configuration.de.md#einstellungen).
3. Klick auf **Verbindung testen**. Der Test liest nur; er ändert nichts.

Änderungen wirken ohne Neustart. Jede Einstellung lässt sich auch aus der Umgebung vorbelegen
(`PANEL_SETTING_<KEY>`, [Konfiguration](configuration.de.md#einstellungen-aus-der-umgebung-vorbelegen)).

## Grafana

Grafana-Zugänge für Teammitglieder, Log-Gruppen mit gefilterter Sicht auf Loki, Dashboard-Kopien je
Gruppe und ein Link auf ein Dashboard der Team-Aktionen im Spiel.

| Schlüssel | Standard | Zweck |
|---|---|---|
| `grafana.base-url` | — | Adresse, über die das Panel die Grafana-API anspricht, am besten direkt (`http://127.0.0.1:3000`) |
| `grafana.public-url` | API-Adresse | Adresse in Links, die Menschen anklicken |
| `grafana.admin-user`, `grafana.admin-password` (geheim) | — | Ein **Server-Admin** von Grafana. Ein Service-Account-Token reicht nicht: Er deckt nur eine Organisation ab |
| `grafana.main-org-id` | `1` | Die ungefilterte Organisation, aus der die Gruppen Dashboards kopieren |
| `grafana.loki-url` | — | Loki, Ziel des Log-Filters (`http://127.0.0.1:3100`) |
| `grafana.loki-proxy-port` | `0` (aus) | Port des Log-Filters, gebunden an `127.0.0.1`. Ohne ihn lassen sich keine Log-Gruppen anlegen |
| `grafana.account-linking` | aus | Grafana-Zugänge der Teammitglieder verwalten (braucht das Hilfsskript unten) |
| `grafana.ic-actions-dashboard-url` | — | Dashboard, das auf der Seite eines Teammitglieds verlinkt wird; `?var-adminDiscordId=<id>` wird angehängt |

### Log-Gruppen und der Log-Filter

Grafana OSS kennt keine Rechte je Label oder Datenquelle. Das Panel gibt deshalb jeder Log-Gruppe eine
eigene Grafana-Organisation, deren einzige Datenquelle Loki **über den Log-Filter des Panels** ist.
Der Filter lauscht auf `grafana.loki-proxy-port` (nur 127.0.0.1), prüft einen Schlüssel je Gruppe,
erlaubt eine feste Liste lesender Endpunkte und schreibt die Label-Matcher der Gruppe in jeden
Stream-Selektor. Alles, was er nicht versteht, lehnt er ab.

- Grafana muss `127.0.0.1:<port>` erreichen, muss also auf demselben Host laufen wie das Panel (nicht in
  einem eigenen Container).
- Nimm nie den eigenen Port des Panels; das Panel lehnt ihn ab. Lässt sich der Port nicht öffnen, steht
  der Grund auf der Seite **Grafana-Gruppen** und im Verbindungstest.
- Gib einer Gruppen-Organisation nie eine zweite Datenquelle oder einen Org-Admin: Beides umgeht den
  Filter.

### Konto-Verknüpfung (optional)

Grafana verknüpft Discord-Logins über seine Tabelle `user_auth`, die die Grafana-API weder lesen noch
schreiben kann. Das Panel nutzt dafür ein kleines Hilfsskript:
[`scripts/grafana/te-grafana-link.sh`](../scripts/grafana/te-grafana-link.sh).

1. Installier es auf dem Grafana-Host: `install -o root -g root -m 0755 te-grafana-link.sh /usr/local/sbin/te-grafana-link`
   (braucht `sqlite3`; es erwartet die Datenbank unter `/var/lib/grafana/grafana.db` und den
   generischen OAuth-Login von Grafana mit der Discord-ID als `auth_id`).
2. Erlaube dem Panel-Nutzer, genau diesen Befehl per sudo ohne Passwort auszuführen:
   `panel ALL=(root) NOPASSWD: /usr/local/sbin/te-grafana-link`
3. Schalte `grafana.account-linking` ein und starte den Verbindungstest.

Der Pfad ist absichtlich fest; ein Pfad aus den Einstellungen würde jeden Administrator jedes beliebige
Programm ausführen lassen. Ohne das Skript (zum Beispiel im Docker-Image) bleibt nur dieser Teil aus:
Log-Gruppen, Dashboards und der Dashboard-Link funktionieren weiter, der Reiter „Grafana" der
Teammitglieder und der Mitglieder-Abgleich der Gruppen sind ausgeblendet.

Schalte in Grafana nie `oauth_allow_insecure_email_lookup` ein: Discord-Adressen sind nicht immer
bestätigt, so könnte ein fremdes Discord-Konto einen bestehenden Grafana-Zugang übernehmen.

## Twitch

Live-Benachrichtigungen für Streamer in Discord und Statistiken je Streamer.

| Schlüssel | Standard | Zweck |
|---|---|---|
| `twitch.client-id` | — | Client-ID deiner eigenen Twitch-Anwendung ([dev.twitch.tv](https://dev.twitch.tv/console/apps)) |
| `twitch.client-secret` (geheim) | — | Ihr Client-Secret |
| `twitch.refresh-interval-seconds` | `120` | Wie oft alle Streamer abgefragt werden (30–3600). Eine Anfrage deckt bis zu 100 Streamer ab |

Das Panel nutzt einen App-Access-Token, deshalb gibt Twitch nie vergangene Zuschauerzahlen heraus: Die
Statistik entsteht aus den eigenen Abfragen des Panels und gibt es erst ab dem Tag, an dem die
Integration eingeschaltet wurde. Ein kürzerer Takt liefert genauere Zuschauer-Durchschnitte und
Stream-Dauern.

### Twitch-Anwendung registrieren

Das Panel liest nur öffentliche Daten (wer live ist, Zuschauer, Spiel). Es braucht kein Bot-Konto,
keine Chat-Rechte und keine Anmeldung eines Streamers, nur eine eigene Anwendung:

1. In der [Twitch-Entwicklerkonsole](https://dev.twitch.tv/console) mit einem Twitch-Konto anmelden.
   Twitch verlangt dafür die Zwei-Faktor-Anmeldung an diesem Konto.
2. **Applications → Register Your Application**:
   - **Name:** frei, aber bei Twitch eindeutig (zum Beispiel der Name deines Panels).
   - **OAuth Redirect URLs:** Pflichtfeld des Formulars, das Panel nutzt es nicht; `http://localhost`
     reicht.
   - **Category:** zum Beispiel *Website Integration*.
   - **Client Type:** *Confidential*.
3. **Create**, dann bei der neuen Anwendung **Manage**: die **Client ID** kopieren, **New Secret**
   drücken und das **Client Secret** kopieren. Es wird nur einmal gezeigt; ein neues ersetzt das alte.
4. Im Panel: **Einstellungen → Module**, **Twitch** einschalten; dann **Einstellungen → Integrationen →
   Twitch**, Client-ID und Client-Secret eintragen, speichern und **Verbindung testen**.

Das Secret liegt verschlüsselt in der Panel-Datenbank ([Geheimnisse](configuration.de.md)) und wird nie
wieder angezeigt; zum Ändern trägst du ein neues ein. Streamer und den Discord-Kanal für Live-Posts
richtest du auf den Twitch-Seiten des Panels ein ([Handbuch](handbook/twitch.de.md)).

## Plane

[Plane](https://plane.so) (selbst gehostet) als Issue-Tracker: Bug-Meldungen aus einem Discord-Forum
werden zu Work Items, Support-Tickets lassen sich per Knopf oder `/ticket plane` übergeben, `/plane todo`
legt Aufgaben an, Deploy-Anfragen melden ihren Fortschritt an verknüpften Issues, und Statuswechsel
fließen zurück nach Discord.

| Schlüssel | Standard | Zweck |
|---|---|---|
| `plane.base-url` | — | Adresse der Plane-API, am besten direkt statt über ein CDN |
| `plane.public-url` | API-Adresse | Adresse in Links, die Menschen anklicken |
| `plane.workspace-slug` | — | Workspace, wie er in der URL steht |
| `plane.api-token` (geheim) | — | Persönlicher Access-Token des Kontos, als das das Panel handelt |
| `plane.webhook-secret` (geheim) | — | Secret des Plane-Webhooks; ohne es nimmt der Webhook nichts an |
| `plane.bug-label` | `🐞 Bug` | Label für Bug-Meldungen, falls es im Projekt existiert |
| `plane.ticket-label` | `🎫 Ticket` | Label für übergebene Tickets; wird angelegt, falls es fehlt |
| `plane.provisioning` | aus | Plane-Konten für Teammitglieder automatisch anlegen (siehe unten) |
| `plane.provision-url`, `plane.provision-secret` (geheim) | — | Endpunkt und gemeinsames Secret der Konto-Anlage |

### Zuordnungen

Unter den Einstellungen zeigt die Seite vier Tabellen. Projekte und Status liest das Panel aus Plane,
die Tags aus dem Bug-Forum — du wählst also aus, statt zu tippen:

- **Projekte:** *Aufgaben* bietet das Projekt für `/plane todo` und Ticket-Übergaben an, *Deploys*
  durchsucht bei einer Deploy-Anfrage dessen Issues und meldet dort den Deploy-Fortschritt.
- **Bug-Forum: Tag → Projekt.** Das Forum selbst wählst du unter Einstellungen → Discord
  („Bug-Forum (Plane)"). Ein Beitrag ohne zugeordneten Tag wird nicht gemeldet.
- **Status:** je Plane-Status der Forum-Tag, den er am Bug-Thread setzt, ob der Thread archiviert wird,
  und der Roadmap-Abschnitt. Leer heißt: Es passiert nichts.
- **Deploy-Rückmeldung:** welchen Status das Panel setzt, wenn eine Deploy-Anfrage angelegt, ausgerollt,
  nach dem Neustart live, zurückgerollt oder zurückgezogen wird. Nicht zugeordnete Schritte fügen nur
  einen Kommentar hinzu.

### Webhook

Leg in Plane einen Workspace-Webhook auf `<Panel-Adresse>/api/plane/webhook` für Issue- und
Kommentar-Ereignisse an und trag sein Secret als `plane.webhook-secret` ein. Jede Zustellung muss eine
gültige `X-Plane-Signature` tragen (HMAC-SHA256 des Bodys); unsignierte oder falsch signierte Anfragen
werden abgelehnt, unabhängig von jeder Firewall. Plane verweigert Webhooks an private Adressen, außer
sie sind in seinem `WEBHOOK_ALLOWED_IPS` erlaubt.

### Konto-Anlage (optional)

Die Plane-API kann keine Nutzer anlegen. Mit eingeschaltetem `plane.provisioning` ruft das Panel vor
einer Meldung ein kleines Discord-Login-Add-on für Plane auf (`/provision`), damit der Meldende Autor
des Work Items wird. Ohne es trägt jedes Item das Konto des API-Tokens, und alles andere funktioniert
mit jeder Plane-Instanz.

## Roadmap und Website

Gehört zum Modul **Changelog & Roadmap**. `/roadmap` spiegelt Plane-Tickets mit ausgewählten Labels,
„Roadmap aktualisieren" bearbeitet einen Discord-Post, und das Panel kann `changelog.json` und
`roadmap.json` für eine Website schreiben.

| Schlüssel | Standard | Zweck |
|---|---|---|
| `roadmap.areas` | — | Bereiche in Anzeigereihenfolge, kommagetrennt; ein Ticket bekommt den Bereich des gleichnamigen Plane-Moduls |
| `roadmap.candidate-labels` | — | Plane-Labels, die ein Ticket auf die Roadmap bringen, kommagetrennt |
| `roadmap.sent-embed-id` | `0` | Nummer des gesendeten Posts (Embeds → Gesendete Embeds), den „Roadmap aktualisieren" bearbeitet; 0 = keiner |
| `roadmap.auto-publish` | aus | Den Post zwei Minuten, nachdem Plane ein veröffentlichtes Item verschoben hat, von selbst neu schreiben |
| `roadmap.post-intro` | deutsche Einleitungszeile | Erste Zeile des Posts |
| `roadmap.post-greeting` | — | Letzte Zeile; leer = Gruß mit dem Community-Namen aus Erscheinungsbild |
| `website.data-dir` | — | Absoluter Ordner für `changelog.json` und `roadmap.json`; leer = kein Export |

Den Abschnitt eines Tickets und den Status, der als „live" gilt, liefern die Plane-Zuordnungen (siehe
oben). Das Panel schreibt nur diese beiden Dateinamen in den Website-Ordner, und zwar atomar.

## CheaterStats

Prüft Spieler gegen [CheaterStats](https://cheaterstats.cc), wenn sie sich verbinden, und auf Abruf
aus der Nutzerakte. Jeder Aufruf kostet Tokens aus deinem Tarif.

| Schlüssel | Standard | Zweck |
|---|---|---|
| `cheaterstats.api-token` (geheim) | — | API-Token; ohne ihn wird nichts geprüft |
| `cheaterstats.base-url` | `https://apiv2.cheaterstats.cc/v2` | Basis aller Endpunkte |

Der Verbindungstest ruft `apikeystats` auf, das keine Tokens kostet. Was wann läuft, Budgets,
Schwellenwerte und den automatischen Bann stellst du unter **Konfiguration → CheaterStats** ein (Recht
`canEditSecurityConfig`). Rate-Limits und aufgebrauchte Budgets lassen Spieler durch: Kein Spieler wird
ausgesperrt, weil CheaterStats nicht geantwortet hat.
