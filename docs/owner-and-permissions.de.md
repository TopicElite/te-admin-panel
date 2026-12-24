# Owner, Admins und der erste Start

Das Panel kennt drei Vertrauensstufen:

| | Owner | Admin | Teammitglied |
|---|---|---|---|
| Kommt aus | der Property `panel.owners` | dem Admin-Recht, im Panel vergeben | der Team-Rolle in Discord |
| In der Datenbank gespeichert | **nie** | ja (`web_user.administrator`) | ja |
| Hat | alle Rechte | alle Rechte | die Rechte, die es bekommen hat (einzeln oder über eine Tool-Gruppe) |
| Vergibt | das Admin-Recht | normale Rechte, Tool-Gruppen | — |
| Braucht die Team-Rolle in Discord | nein | ja, für API-Tokens | ja |
| Lässt sich im Panel sperren oder entrechten | **nein** | von einem Owner | von einem Admin oder einem Mitglied mit dem Recht |

## Owner

Owner sind die Discord-IDs in `panel.owners`, durch Kommas getrennt:

```properties
panel.owners=123456789012345678,234567890123456789
```

oder als Umgebungsvariable:

```bash
PANEL_OWNERS=123456789012345678,234567890123456789
```

Ungültige Einträge werden beim Start mit einer Warnung im Log übersprungen. Eine Liste, die Einträge,
aber keine einzige gültige ID hat, macht niemanden zum Owner und gilt **nicht** als leer: Die
Einrichtung bietet dann nicht an, einen Login zu übernehmen. Das tut sie nur, wenn die Liste gar nicht
gesetzt ist.

- Die Liste wird bei jeder Anfrage gelesen und nie in die Datenbank geschrieben. Deine Discord-ID
  findest du, indem du in Discord den *Entwicklermodus* einschaltest (Einstellungen → Erweitert) und
  auf deinem Profil *Benutzer-ID kopieren* wählst.
- Ein Owner ist immer Admin: `isAdmin = isOwner || administrator`. Das Admin-Kennzeichen eines Owners
  ist nicht gesetzt — wer aus `panel.owners` entfernt wird, verliert seine Rechte also wirklich.
- Owner melden sich ohne Team-Rolle und ohne Mitgliedschaft auf dem Discord-Server an. So sperrst du
  dich nicht aus, während du das Panel einrichtest.
- Im Panel tragen Owner das Abzeichen **Owner**. Ihr Sperr-Knopf, ihre Rechte und ihr Admin-Schalter
  sind ausgegraut, mit dem Hinweis, dass Owner aus den Properties kommen.
- **Owner entfernen:** Nimm die ID aus `panel.owners` und starte neu ([wie](installation.de.md#restart): mit Docker `docker compose up -d`, `restart` behält die alte `.env`). Bei der nächsten Anfrage ist die
  Person wieder ein normaler Nutzer. Ohne Team-Rolle enden ihre Sitzungen und ihre API-Tokens hören
  auf zu funktionieren (sie werden nicht widerrufen und gehen wieder, wenn die Person wieder Zugang
  bekommt). Hat sie zusätzlich das im Panel vergebene Admin-Recht, bleibt sie Admin.

## Admins

- Nur **Owner** vergeben und entziehen das Admin-Recht: *Team → Nutzer → Administrator → Zum Admin
  machen / Entziehen*. Admins sehen den Schalter, aber ausgegraut.
- Jede Vergabe und jeder Entzug landet im Protokoll (*Einstellungen → Protokoll*).
- Entziehst du jemandem ohne Team-Rolle das Admin-Recht, enden seine Sitzungen sofort.
- Admins brauchen die Team-Rolle für ihre API-Tokens; Owner nicht.
- Im Spiel (Staff-Menü von `te_staff`) zählen Owner und Admins ebenfalls als Teammitglieder, nach
  derselben Regel wie beim Login: Sie brauchen eine IC-Berechtigungsgruppe (oder eigene IC-Rechte), aber
  keine Team-Rolle. Ein gesperrter Admin bekommt kein Staff-Menü, ein Owner immer.

## Teammitglieder und ihre Rechte

Die Team-Rolle in Discord (*Einstellungen → Discord → Rollen*) entscheidet nur, **ob** jemand ins Panel
kommt. **Was** er darf, vergibst du je Mitglied:

- **Tool-Gruppe** (höchstens eine je Mitglied) für die Panel-Rechte, dazu **Einzelrechte**:
  *Team → Mitglied → Berechtigungen*. Die Gruppen selbst pflegst du unter *Administration → Tool-Gruppen*.
- **IC-Gruppe** und IC-Einzelrechte für das Staff-Menü im Spiel, global oder je Charakter:
  *Team → Mitglied → IC-Menü Rechte*; Gruppen unter *Administration → IC-Menü-Gruppen*.
- **FiveM-Gruppen** und ACEs: *Team → Mitglied → FiveM-Rechte*; Gruppen unter *Administration → FiveM-Gruppen*.
- Das **Admin-Recht** gibt alle Panel-Rechte und vergibt nur ein Owner (siehe oben).

Mit mehreren Servern (Live und Test) hat jede Tool-, IC- und FiveM-Gruppe **Gilt auf**: allen Servern
(Standard), nur Live-, nur Testservern oder ausgewählten Servern. Außerhalb zählt die Gruppe im Spiel nicht;
die Panel-Rechte im Browser bleiben, wie sie sind ([Server](servers.de.md#mehrere-server)).

Ein neues Teammitglied hat also erst einmal **keine** Rechte. Discord-Rollen geben keine Tool-Gruppe; das
Panel ordnet Rollen nie Gruppen zu. Automatisch kommt eine Tool-Gruppe nur über einen weiteren
Login-Anbieter mit **Gruppen-Zuordnung** (*Einstellungen → Anmeldung → Anbieter*, nur Owner): Bei jedem
Login über den Anbieter setzt die erste passende Gruppe die Tool-Gruppe
([Login-Anbieter](login-providers.de.md#team-und-tool-gruppen-vom-anbieter)).

Jede Änderung an Rechten steht im Protokoll (*Einstellungen → Protokoll*, Art *Rechte und Gruppen*): Tool-,
IC- und FiveM-Gruppen anlegen, umbenennen und löschen, ihre Rechte, Vererbung und ACEs; Tool-Gruppe,
Einzelrechte, IC-Gruppe, IC-Rechte, FiveM-Gruppen und ACEs eines Mitglieds, auch je Charakter; die
Tool-Gruppe, die ein Login-Anbieter setzt (Bearbeiter `login provider <id>`). Bei Rechten stehen unter
*Vorher* die geänderten Rechte, die vergeben waren, unter *Nachher* die jetzt vergebenen; unveränderte
Rechte erscheinen nicht. Das Protokoll nennt Mitglied und Gruppe beim Namen und jedes Recht mit seiner
Beschriftung; gespeichert sind Discord-ID, Gruppen-Nummer und Rechte-Schlüssel, ein gelöschtes Mitglied oder eine
gelöschte Gruppe behält dort also ihre ID. Das Admin-Recht hat seine eigene Art *Admin-Recht*. Sperren,
Entsperren (auch die automatische Sperre, wenn jemand die Team-Rolle in Discord verliert) und der Team-Beitritt
sind keine Rechte und haben die Art *Teammitglieder*.

## Erster Start: Einrichtung mit Einmal-Code

Beim ersten Start gibt es noch keinen Login: Zuerst muss die Discord-Application deines Servers
eingetragen werden. Bis dahin läuft das Panel im **Einrichtungsmodus**:

1. Jede Seite führt zu `/setup`. Das Panel schreibt einen **Einrichtungs-Code** ins Log und in die
   Datei `<panel.data-dir>/setup-code` (nur für den Nutzer des Panels lesbar):

   ```text
   ... WARN ... SetupService : First-run setup required. Open /setup and enter this code (valid for 24 hours, single use): ABCD-EFGH-IJKL-MNOP-QRST-UVWX-YZ It is also in /data/setup-code.
   ```

   Die Datenbank speichert nur einen Hash des Codes. Der Code gilt 24 Stunden und funktioniert einmal.
   Nach fünf Fehleingaben innerhalb einer Minute ist die Adresse eine Minute gesperrt, jede weitere
   Sperre verdoppelt sich (bis zu einer Stunde). Ohne gültigen Code startest du das Panel neu und
   bekommst einen neuen.
2. Öffne `/setup`. Der erste Schritt ist die **Systemsprache** des Panels (Englisch oder Deutsch, Englisch ist
   vorausgewählt): Klick eine an, und die Seite wechselt sofort. Gespeichert wird sie, sobald du den Code eingegeben
   hast (danach jede Änderung sofort), auch wenn du die Probe-Anmeldung in einem anderen Browser machst; sie gilt für alle, die im Profil keine Sprache gewählt haben, und für die Login-Seite
   ([Sprache](configuration.de.md#sprache)). Darunter wählst du die **Systemzeitzone**; das Feld schlägt die Zone
   deines Browsers vor ([Zeitzone](configuration.de.md#time-zone)). Dann gib den Code ein. Ohne Klick werden die
   angezeigte Sprache und die vorgeschlagene Zone mit dem Code gespeichert (außer sie sind schon gesetzt, etwa bei
   einer Wiederherstellung); eine spätere Wahl ersetzt sie. Du bekommst eine Einrichtungssitzung von
   30 Minuten, die nur den Login einrichten kann — sonst nichts.
3. Die Seite zeigt die **Redirect-URL** deines Panels, z. B.
   `https://panel.example.com/login/oauth2/code/discord`. Öffne im
   [Discord Developer Portal](https://discord.com/developers/applications) deine Application (die deines
   Bots geht auch), trag die URL unter *OAuth2 → Redirects* ein, kopier die *Client ID* und erzeuge ein
   *Client Secret*. Gib beides auf der Seite ein. Die URL wird aus `panel.base-url` gebaut; solange diese
   Property leer ist, kommt sie aus der Adresse, unter der du die Seite geöffnet hast, und die Seite
   weist darauf hin. Setz `PANEL_BASE_URL`, bevor du live gehst ([Sicherheit](security.de.md#login-weiterleitung)).
4. **Teste den Login** mit *Mit Discord anmelden*. Die Einrichtung ist erst abgeschlossen, wenn die
   Discord-ID, mit der du dich anmeldest, in `panel.owners` steht. Wer nur an den Code gekommen ist,
   kann sich so nicht selbst zum Owner machen. Meldest du dich in einem anderen Browser an (die
   Einrichtungssitzung bleibt im ersten), schließt die erste Anmeldung einer ID aus `panel.owners` die Einrichtung
   ebenso ab; die Übernahme bei leerer `panel.owners` geht nur im Browser, in dem du den Code eingegeben hast.
   - **`panel.owners` ist leer:** Die Seite bietet an, die ID, mit der du dich gerade angemeldet hast,
     **bis zum nächsten Neustart** als Owner zu übernehmen, und zeigt die Zeile, die du eintragen musst,
     z. B. `PANEL_OWNERS=123456789012345678`. Trag sie vor dem [Neustart](installation.de.md#restart) ein, sonst ist die ID danach
     kein Owner mehr.
   - **Deine ID steht nicht in der Liste:** Trag sie ein, starte neu und melde dich erneut an, oder melde
     dich mit einem Owner-Konto an.
   - **Der Login schlägt fehl:** Das Log nennt den Grund, z. B.
     `Discord login failed: [invalid_token_response] … [invalid_client] …` bei einem falschen Client-Secret.
     Meldet die Seite, die Probe-Anmeldung sei *abgelaufen oder in einem anderen Fenster begonnen*
     (`[authorization_request_not_found]`), stimmen deine Eingaben: Starte die Probe-Anmeldung einfach neu.
5. Danach ist der Code ungültig und `/setup` antwortet mit `404`. Alles Weitere (Bot-Token, Server,
   Module) richtest du als Owner unter **Einstellungen** ein.

> **Falsche Zugangsdaten gespeichert und die Einrichtungssitzung ist weg** (30 Minuten vorbei, Browser
> geschlossen oder Panel neu gestartet): Das Panel gilt als eingerichtet, sobald Client-ID und
> Client-Secret gespeichert sind. Ein Neustart allein gibt also keinen neuen Code aus, und `/setup`
> antwortet mit `404`. Fordere einen über eine [Wiederherstellung](#wiederherstellung) an.

**Einrichtung überspringen.** Sind Client-ID und Client-Secret vorbelegt, startet das Panel ohne
Einrichtungsmodus, und Owner melden sich direkt an:

```bash
PANEL_SETTING_LOGIN_DISCORD_CLIENT_ID=123456789012345678
PANEL_SETTING_LOGIN_DISCORD_CLIENT_SECRET=your-client-secret
```

Wie jede Vorbelegung werden sie nur übernommen, solange die Datenbank keinen Wert hat
([Konfiguration](configuration.de.md#einstellungen-aus-der-umgebung-vorbelegen)).

> Der Discord-Bot ist für die Einrichtung optional: Token und Server setzt du später unter
> Einstellungen → Discord ([Discord](discord.de.md)). Bis der Bot verbunden ist, können sich nur Owner
> und Admins anmelden.

## Login später ändern

Owner ändern Client-ID und Client-Secret unter *Einstellungen → Anmeldung*. Admins sehen den Reiter,
können ihn aber nicht ändern. Die neuen Werte gelten ab dem nächsten Login, ohne Neustart.

Im selben Reiter kommen weitere Login-Anbieter (OpenID Connect, OAuth2) neben Discord hinzu. Discord
bleibt Pflicht: Der erste Login über einen solchen Anbieter verknüpft einmalig das Discord-Konto, und
Owner und Admins bleiben Discord-IDs ([weitere Login-Anbieter](login-providers.de.md)).

## Wiederherstellung

Kann sich kein Owner mehr anmelden — zum Beispiel, weil das Client-Secret in Discord zurückgesetzt
wurde —, fordert jemand mit Zugriff auf den Server einen neuen Code an:

- die leere Datei `<panel.data-dir>/recover` anlegen, oder
- das Panel einmal mit `--panel.recover=true` (oder `PANEL_RECOVER=true`) starten.

Bei diesem Start gibt das Panel einen neuen Code aus (Log und Datei `setup-code`) und löscht die Datei
`recover`. Für alle anderen läuft das Panel normal weiter. `/setup` öffnet nur den Login-Teil: Du gibst
den Code ein, korrigierst Client-ID und Client-Secret (lass das Secret leer, um das gespeicherte zu
behalten) und testest den Login wie oben. Alle anderen Einstellungen bleiben, wie sie sind. Einrichtung
und Wiederherstellung landen im Protokoll.

## Datenordner

`panel.data-dir` (Umgebung `PANEL_DATA_DIR`) ist der Ordner für Dateien, die das Panel selbst schreibt,
hier den Einrichtungs-Code und die Anforderung einer Wiederherstellung (außerdem [hochgeladene Bilder](configuration.de.md#erscheinungsbild)). Standard ist `data` neben dem Arbeitsverzeichnis
der JAR; das Docker-Image nutzt `/data`.
