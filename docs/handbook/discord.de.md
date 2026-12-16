# Discord

Das Panel bringt einen eigenen Discord-Bot mit: Tickets, Voice-Support, Discord-Sanktionen, Begrüßung und
Rollenvergabe sowie ein Protokoll des Servers. Diese Seite beschreibt, wie das Team damit arbeitet. Wie der Bot
eingerichtet wird (Token, Rollen, Kanäle), steht für Betreiber unter [Discord einrichten](../discord.md).

!!! note "Nur aktive Module, nur die sendende Instanz"
    Befehle und Knöpfe gibt es nur für eingeschaltete Module. Laufen zwei Panels mit demselben Bot, antwortet nur
    das, bei dem unter **Einstellungen → Discord** „Diese Instanz sendet an Discord“ an ist. Befehle und
    Kontextmenüs folgen der Sprache des Discord-Clients (deutsch im deutschen Client, sonst englisch, z. B.
    `/mod ban` statt `/mod bann`); Knöpfe, Formulare und Antworten kommen in der Systemsprache des Panels. Einige
    Meldungen (Voice-Support, Bewertungen, Logs) sind noch deutsch.

## Ticket-System { #tickets }

Spieler öffnen Tickets über einen Knopf in der Ticket-Nachricht. Der Bot legt dafür einen eigenen Kanal an. Alle
`/ticket`-Befehle haben **keine Optionen**: Sie gelten immer für das Ticket, in dessen Kanal du sie benutzt.
Außerhalb eines Ticket-Kanals kommt nur ein Hinweis. Wo eine Eingabe nötig ist, öffnet sich ein Formular; Befehle
ohne Formular wirken sofort.

Benutzen darf die Befehle, wer eine der Rollen der Ticket-Kategorie hat. Schließen darf zusätzlich der Ersteller.
Hat eine Kategorie **keine** Rolle, sind das nur Discord-Admins und der Server-Owner: Dann sieht auch kein
Teammitglied die Tickets dieser Kategorie. Ein Ticket eröffnen darf jeder, der den Knopf sieht.

### Ticket verwalten { #ticket-manage }

| Befehl | Formular | Was passiert |
|---|---|---|
| `/ticket claim` | Nutzer (optional), Grund (optional) | Beansprucht das Ticket für dich oder den gewählten Nutzer. Der Kanalname bekommt den Namen dazu, der Grund steht in der Claim-Nachricht. |
| `/ticket unclaim` | — | Gibt das Ticket frei, der Kanalname geht zurück. |
| `/ticket close` | Abschlussgrund (Pflicht), Ergänzung | Schließt das Ticket und verschiebt den Kanal in die Kategorie für geschlossene Tickets. Gründe: Gelöst, Keine Rückmeldung, Duplikat, Falsche Kategorie, Sonstiges (dann ist die Ergänzung Pflicht); bei einer Plane-Übergabe zusätzlich „An Entwicklung übergeben“. |
| `/ticket reopen` | Grund (optional) | Öffnet ein geschlossenes Ticket wieder. |
| `/ticket delete` | Bestätigungs-Haken (Pflicht), Grund | Löscht den Kanal endgültig. Vorher wird ein Transkript gespeichert. |

### Mitglieder verwalten { #ticket-members }

| Befehl | Formular | Was passiert |
|---|---|---|
| `/ticket add` | Nutzer und/oder Rollen (je bis 25, mindestens eine Auswahl) | Gibt ihnen Lese- und Schreibzugriff auf den Kanal. `@everyone` sowie Bot- und Integrationsrollen werden abgelehnt. |
| `/ticket remove` | Auswahl aus den eingetragenen Nutzern und Rollen | Entfernt sie wieder. Die Liste zeigt höchstens 25 Einträge. |

### Schließanfrage und Autoclose { #ticket-close-request }

| Befehl | Formular | Was passiert |
|---|---|---|
| `/ticket closerequest` | Grund (Pflicht) | Fragt den Ersteller, ob das Ticket zu darf. Er bestätigt (Ticket wird geschlossen) oder lehnt ab und schreibt, was noch offen ist; das Ticket bleibt dann offen. |
| `/ticket cancelcloserequest` | — | Bricht die Schließanfrage ab. |
| `/ticket autoclose` | Vorgabe (30 Minuten, 6 Stunden, 1 Tag, 2 Tage) oder „Eigenes Datum“ | Schließt das Ticket zum gewählten Zeitpunkt. Eigene Angabe nur mit „Eigenes Datum“: `2d`, `6h`, `30m` oder ein Datum wie `23.06.2026` (dann 23:59 Uhr). Eine neue Nachricht im Kanal bricht den Autoclose ab. |
| `/ticket cancelautoclose` | — | Bricht den Autoclose ab. |

### Weitere Ticket-Befehle { #ticket-other }

| Befehl | Formular | Was passiert |
|---|---|---|
| `/ticket rename` | Neuer Name (vorausgefüllt) | Benennt den Kanal um. Discord erlaubt höchstens zwei Umbenennungen in zehn Minuten; darüber hinaus wartet der Bot kurz. |
| `/ticket transfer` | Ziel-Kategorie | Verschiebt das Ticket in eine andere Ticket-Kategorie, die Rechte folgen der neuen Kategorie. |
| `/ticket intern` | — | Legt den privaten Thread „🔒 Intern“ für Absprachen im Team an. Je Ticket gibt es nur einen: Existiert er schon, wirst du hinzugefügt und bekommst den Link; ein archivierter Thread geht wieder auf, ein gelöschter wird neu angelegt. |
| `/ticket plane` | siehe [An Plane übergeben](#plane-handover) | Übergibt das Ticket an die Entwicklung. Nur mit eingeschaltetem Plane-Modul. |

Zum internen Thread: Alle Rollen der Ticket-Kategorie sehen ihn, ohne angepingt zu werden (über das Thread-Symbol
oben im Kanal). Der Ersteller und per `/ticket add` Hinzugefügte sehen ihn nicht, der Ersteller kann den Befehl
auch nicht benutzen. Beim Löschen kommt der Thread mit ins Transkript.

!!! tip
    `/help` zeigt dir in Discord eine kurze Übersicht aller Befehle, nur für dich sichtbar.

### Ticket-Formular { #ticket-form }

Beim Öffnen füllt der Spieler ein Formular aus, das je Kategorie eingerichtet ist (höchstens fünf Felder). Seine
Antworten stehen in der ersten Nachricht des Tickets; lange Antworten folgen vollständig in einer eigenen Nachricht.

| Feldart | Was der Spieler sieht |
|---|---|
| Kurzer / langer Text | Freie Eingabe, optional mit Platzhalter |
| Auswahlliste | Bis zu 25 Optionen, eine oder mehrere wählbar |
| Einfachauswahl | 2 bis 10 Optionen, genau eine |
| Mehrfachauswahl | 1 bis 10 Checkboxen |
| Einzelne Checkbox | Ja/Nein; als Pflichtfeld muss sie angehakt werden |
| Discord-Nutzer | Mitglieder des Servers auswählen (im Ticket genannt, nicht angepingt) |
| Datei-Upload | Bis zu 10 Dateien, optional auf Bilder, Videos oder Endungen beschränkt; der Bot lädt sie ins Ticket hoch |
| Infotext | Nur ein Hinweis im Formular, ohne Antwort |

### Knöpfe im Ticket { #ticket-buttons }

| Knopf | Wo | Entspricht |
|---|---|---|
| **🔒 Schließen** | erste Nachricht | `/ticket close` (auch für den Ersteller) |
| **📋 Übernehmen** | erste Nachricht | `/ticket claim` für dich |
| **🛠️ An Plane übergeben** | erste Nachricht, nur in Kategorien mit Plane-Projekt | `/ticket plane` |
| **🔓 Wieder öffnen** | Nachricht nach dem Schließen | `/ticket reopen` |
| **🗑️ Löschen** | Nachricht nach dem Schließen | `/ticket delete` |
| **✅ Bestätigen**, **✋ Ablehnen** | Schließanfrage, nur für den Ersteller | Ticket schließen bzw. Ablehnung mit Begründung |
| **❌ Abbrechen** | Schließanfrage | `/ticket cancelcloserequest` |

### An Plane übergeben { #plane-handover }

Ist ein Ticket Arbeit für die Entwicklung (Fehler, Absturz, Mapping …), übergibst du es mit **🛠️ An Plane
übergeben** oder `/ticket plane` an die Aufgabenverwaltung Plane. Das geht nur, wenn das Plane-Modul an und
angebunden ist; den Knopf gibt es in Kategorien, denen ein Plane-Projekt zugeordnet ist. Übergeben darf jeder mit
Zugriff auf die Kategorie.

| Schritt | Was passiert |
|---|---|
| Formular | Projekt (aus der Kategorie vorbelegt), Titel und Zusammenfassung (aus den Antworten des Spielers vorbelegt; bitte ohne Namen und Discord-IDs), mögliche Doppelte zum Anhängen, Haken „Screenshots übernehmen“. |
| In Plane | Neues Element im Backlog mit dem Ticket-Label, du bist Ersteller. Hängst du an ein vorhandenes Element an, bekommt es nur einen Kommentar. Mehrere Tickets können am selben Element hängen. |
| Im Ticket | Der Spieler liest, dass sein Anliegen bei der Entwicklung ist. Der Link nach Plane steht nur im internen Thread, der bei Bedarf angelegt wird. |
| Rückmeldung | Statuswechsel, Zuweisungen und Kommentare aus Plane erscheinen als Zeile im internen Thread. Der Spieler bekommt davon nichts mit. |
| Antwortvorschlag | Erreicht das Element den Status für „ausgerollt“ oder „live“ oder wird es abgelehnt, legt der Bot einen fertigen Text in den internen Thread: **Senden**, **Senden + Schließanfrage**, **Bearbeiten** oder **Verwerfen**. Eine Ablehnung geht nur über **Bearbeiten** mit Begründung raus. |
| Ticket geschlossen | Ist das Ticket zu, geht **Senden** als private Nachricht an den Spieler. Ist der Kanal schon gelöscht, bekommt der Spieler nur die Live-Meldung automatisch. |
| Nachtrag | Rechtsklick auf eine Nachricht im Ticket → **Apps → An Plane anhängen** hängt Text und Bilder als Kommentar an das Element. |
| Im Panel | Die Ticket-Seite (`/tickets/<Nummer>`) zeigt Formular, Bearbeiter und den Plane-Stand. Sie braucht das Recht `canViewTickets` und eine Rolle der Ticket-Kategorie. In Plane steht der Link dorthin statt Spielerdaten. |

### Einspruch gegen eine Sanktion { #appeal }

Ist in der Ticket-Konfiguration eine **Einspruchs-Kategorie** gewählt, hat die Sanktions-Info an den Spieler einen
Knopf **Einspruch**. Der Spieler schreibt eine Begründung (20 bis 2000 Zeichen) und kann bis zu fünf Beweis-Dateien
anhängen. Daraus entsteht ein Ticket in dieser Kategorie mit der Sanktion, der Begründung und den Dateien. Je
Spieler ist nur ein offener Einspruch möglich. Ohne gewählte Kategorie gibt es keinen Knopf.

### Bewertung nach dem Ticket { #ticket-rating }

Je Kategorie lässt sich einstellen, ob der Spieler das Ticket nach dem Schließen mit Sternen bewerten soll
(**Aus**, **Persönlich** oder **Team**). Bei **Persönlich** weist die erste Antwort eines Teammitglieds das
Ticket automatisch zu, und die Bewertung zählt für diese Person. Autoclose und Tickets ohne Team-Antwort lösen keine
Bewertung aus. Die Auswertung steht unter **Aktivitäten → Bewertungen**, siehe [Team](team.md).

### Ticket-Konfiguration { #ticket-config data-rights="canManageTicketConfig admin" }

Unter **Administration → Ticket-Konfiguration** stellst du ein:

- **System-Konfiguration:** Kanal der Ticket-Nachricht, Discord-Kategorie für geschlossene Tickets,
  Einspruchs-Kategorie, Titel, Text, Bilder und Fußzeile der Ticket-Nachricht. Kanal, Titel und Text dürfen leer
  bleiben; ohne Kanal gibt es keine Ticket-Nachricht.
- **Ticket-Nachricht in Discord:** **Speichern sendet nie etwas.** Steht schon eine Nachricht im Kanal, bekommt sie
  beim Speichern (auch beim Ändern einer Kategorie) den neuen Stand. Eine neue Nachricht postet erst
  **📨 Nachricht senden** nach einer Rückfrage, die den Kanal nennt. Steht schon eine, heißt der Knopf
  **🔄 Nachricht aktualisieren**; wurde sie in Discord gelöscht, sendet er eine neue. Nach einem Kanalwechsel bleibt
  die alte Nachricht im alten Kanal stehen, lösche sie dort von Hand.
- **Reports aus dem Spiel und interner Thread:** Report-Kategorie, Umkreis, Höchstzahl der Spieler, Abklingzeit,
  Stundengrenze, Aufbewahrung der Bilder, die Screenshot-Schalter und **Erfasste Spieler benachrichtigen** (siehe
  [Reports](#reports)).
- **Kategorien:** Knopftext und Emoji, Discord-Kategorie, Eröffnungsnachricht (`{user}` = Erwähnung des Spielers),
  **Team-Rollen** (sehen und bearbeiten die Tickets, leer = nur Discord-Admins), Ping-Rolle, Bilder, Bewertung,
  Plane-Projekt und **Versteckte Kategorie** (kein Knopf in der Ticket-Nachricht, nur über `/ticket transfer`
  erreichbar). **Felder** öffnet darunter die Formularfelder der Kategorie (siehe [Ticket-Formular](#ticket-form)).
- **Protokoll:** Jede Änderung (System, Reports, Kategorien, Rollen, Formularfelder, gesendete Nachricht) steht unter
  **Einstellungen → Protokoll**, Art „Ticket-Konfiguration“, mit Person, Zeit und den geänderten Feldern.

## Reports aus dem Spiel { #reports }

Spieler tippen im Spiel `/report <Thema>` (mit der Sprache `de` auch `/melden <Thema>`). Erfasst werden der Melder und alle Spieler im eingestellten Umkreis
(gleiche Dimension), von jedem ein Screenshot. Daraus entsteht ein Ticket in der Report-Kategorie. Für die
Screenshots braucht der Spielserver die Resource `screenshot-basic`; ohne sie kommt der Report ohne Bilder an.

### Was im Ticket steht { #report-ticket }

- **Im Ticket** sieht der Melder nur Thema, Zeitpunkt und den Satz, dass alle Spieler in der Nähe mit gemeldet
  wurden. Namen und Anzahl sieht er nicht.
- **Im internen Thread** stehen je Spieler Server-ID, Charakter, FiveM- und Discord-Name, Job, Entfernung, Zustand,
  Fahrzeug (Typ und Kennzeichen), Waffe und Knöpfe zu Akte und Charakter, darunter die Screenshots. Die Bilder kommen
  nach etwa 20 Sekunden, Nachzügler bis 60 Sekunden; wer kein Bild geliefert hat, steht mit Grund in der letzten
  Bildnachricht.
- Die erfassten Spieler bekommen **keinen** Hinweis, außer ein Admin hat in der Ticket-Konfiguration **Erfasste
  Spieler benachrichtigen** eingeschaltet: dann bekommt jeder Erfasste außer dem Melder im Spiel eine kurze Meldung,
  die niemanden nennt. Ein Spieler darf mehrere offene Reports haben, jeder bekommt ein eigenes Ticket.

!!! warning "Erfasste Spieler nie im internen Thread erwähnen"
    Eine `@`-Erwähnung in einem privaten Thread fügt die Person dem Thread hinzu; sie sähe dann alles. Nenne
    erfasste Spieler nur beim Namen.

### Missbrauch und Report-Verbot { #report-ban }

Gegen Missbrauch gibt es eine Abklingzeit je Melder, eine Höchstzahl je Stunde für alle zusammen und das
**Report-Verbot**. Wer ein Verbot hat, bekommt bei `/report` nur den Hinweis, ein Ticket in Discord zu öffnen.
Setzen und aufheben lässt es sich in der Akte (Reiter **Reports**) und auf der Seite Reports, mit dem Recht
`canBlockReports`.

### Seite Reports { #report-page data-rights="canViewIngameReports canBlockReports" }

Unter **Aktivitäten → Reports** stehen alle Reports, auch abgelehnte (Abklingzeit, Grenze, Verbot) mit Grund.
Filter: Status (**Ticket eröffnet**, **Gespeichert**, **Ticket gescheitert**, **Abgelehnt**) und Melder. Ein Report
zeigt alle erfassten Spieler mit ihren Bildern (Recht `canViewIngameReports`). Darunter die Liste der
**Report-Verbote** mit **Verbot setzen** und **Aufheben** (Recht `canBlockReports`).

Ein Panel, das nicht an Discord sendet, öffnet keine Tickets; dort gibt es Reports nur auf dieser Seite (Status
**Gespeichert**). Die Bilder werden eine einstellbare Zeit nach dem Schließen des Tickets gelöscht.

## Voice-Support { #voice-support }

Betritt ein Spieler den Warteraum für Support oder Analyse, legt der Bot einen temporären Sprachkanal für ihn an und
meldet das im Hinweis-Kanal des Teams.

### Ablauf { #voice-flow }

1. Der Spieler betritt den **Warteraum**. Der Bot legt den Kanal „Support | Name“ (bzw. „Analyse | Name“) an und
   pingt die eingestellte Rolle mit einer Nachricht.
2. An der Nachricht: **Join Channel** bringt dich in den neuen Kanal, **User moven** holt den wartenden Spieler aus
   dem Warteraum dazu, **User im Panel** öffnet seine Akte.
3. Sitzt der Spieler nach fünf Minuten (Einstellung `voice-support.wait-reminder-minutes`) noch im Warteraum, pingt
   der Bot ein zweites Mal.
4. Optional: `/voice close` sperrt den Kanal für weitere Teammitglieder, solange das Gespräch läuft.
5. Nach dem Gespräch klickst du **Doku** an der Nachricht. Im Formular wählst du Anliegen und Ergebnis, beschreibst
   die Details und prüfst die beteiligten Spieler (vorausgewählt: der wartende Spieler und die erkannten Spieler im
   Kanal). Jeder gewählte Spieler bekommt die Doku als Notiz in seiner Akte. Dokumentieren dürfen nur
   Teammitglieder.
6. Ist der Kanal leer, löscht der Bot ihn. Ein Support-Gespräch zählt für die Support-Aktivität der beteiligten
   Teammitglieder, und der Spieler bekommt eine Bitte um Bewertung.

### Befehle { #voice-commands }

| Befehl | Was passiert |
|---|---|
| `/voice close` | Sperrt den Kanal für weitere Teammitglieder. Wer gerade drin ist und die Rollen mit „Voice-Support: immer Zugang“ behalten den Zutritt. |
| `/voice open` | Öffnet den Kanal wieder; die Rechte gleichen sich an die Kategorie an. |

Die Befehle wirken nur in einem temporären Support-Kanal und nur für Mitglieder mit Team-Rolle.

## Discord-Sanktionen { #discord-sanctions }

Timeouts und Banns auf dem Discord-Server vergibst und hebst du per Befehl, über das Rechtsklick-Menü oder in der
Akte auf (siehe [Sanktionen](sanctions.md)). Jede Aktion steht in der Akte (Reiter „Discord“) und im Sanktions-Kanal.
Das betrifft nur Discord, nicht den Spielserver.

### Befehle { #mod-commands }

| Befehl | Was passiert | Recht |
|---|---|---|
| `/mod timeout <user>` | Timeout von 10 Minuten bis 28 Tage (vorgewählt 7 Tage). Der Nutzer kann so lange weder schreiben noch sprechen. | `canDiscordTimeout` |
| `/mod timeout-aufheben <user>` | Beendet einen laufenden Timeout sofort. | `canRevokeDiscordTimeout` |
| `/mod bann <user>` | Bannt vom Discord-Server, nach dem Pflicht-Haken „Ja, bannen“. Optional löscht der Bot die Nachrichten der letzten Stunde, 24 Stunden oder 7 Tage. Geht auch bei Nutzern, die den Server schon verlassen haben (Discord-ID eingeben). | `canDiscordBan` |
| `/mod entbannen <user>` | Hebt einen Discord-Bann auf (Discord-ID eingeben). | `canRevokeDiscordBan` |

Im Befehl gibst du nur den Nutzer an, danach öffnet sich ein Formular: **Grund** aus einer Liste (bei „Sonstiges“
sind die Details Pflicht), optional **Details**, beim Timeout die **Dauer**, beim Bann „Nachrichten löschen“ und die
Bestätigung, dazu bis zu zehn **Beweise** (Bilder, Videos). Die Beweise lädt der Bot in den Sanktions-Kanal hoch,
die Links stehen in der Akte. Aufheben fragt nur nach dem Grund.

### Rechtsklick-Menü { #context-menu }

| Eintrag | Was passiert | Recht |
|---|---|---|
| Nutzer → **Apps → Discord-Sanktion** | Formular wie bei `/mod`; Timeout-Dauer oder Bann wählst du in einer Liste. Beim Bann muss „Ja, bannen“ angehakt sein. | `canDiscordTimeout` / `canDiscordBan` |
| Nutzer → **Apps → Notiz anlegen** | Notiz in der Akte, optional mit Bildern oder Videos. Analyse-Notizen nur mit dem Recht dafür. | `canCreateUserNotes` (Analyse: `canViewAndCreateAnalyzeNotes`) |
| Nachricht → **Apps → Sanktionieren** | Sanktioniert den Verfasser. Die Nachricht steht oben im Formular und wird samt Anhängen als Beweis in den Sanktions-Kanal kopiert, auch wenn sie inzwischen gelöscht wurde. | `canDiscordTimeout` / `canDiscordBan` |

!!! warning "Es zählen die Panel-Rechte"
    Entscheidend sind die Rechte im Panel, nicht die Discord-Rollen. Wer im Panel nicht aktiv ist oder dem das Recht
    fehlt, bekommt eine Absage. Mitglieder mit einer Rolle gleich oder über der Bot-Rolle kann der Bot nicht
    sanktionieren. Je Person gehen höchstens fünf Sanktionen pro Minute.

### Automatisch erfasst { #auto-recorded }

- **Direkt in Discord vergeben:** Timeouts und Banns, die jemand über das Discord-Menü vergibt oder aufhebt, trägt
  der Bot samt Urheber und Grund in die Akte ein.
- **Nachgetragen:** Was in Discord aktiv ist, aber im Panel fehlt, trägt das Panel beim Öffnen der Akte, beim Start
  und jede Nacht nach. Solche Einträge sind als nachgetragen markiert und lassen sich normal aufheben.
- **Spam-Falle:** Wer in den Kanal der Spam-Falle schreibt, bekommt automatisch 7 Tage Timeout, und seine
  Nachrichten der letzten 24 Stunden werden gelöscht. Das gilt **auch für Teammitglieder**, denn gekaperte
  Team-Konten verschicken ebenfalls Werbung. Schreib deshalb nie selbst in diesen Kanal.

## Begrüßung, Verifizierung und Rollenvergabe { #community }

Der Bot begrüßt neue Mitglieder, vergibt Rollen automatisch und stellt Knöpfe für Verifizierung und Rollenwahl
bereit.

### So erleben es Spieler { #community-players }

| Baustein | Was passiert |
|---|---|
| Begrüßung | Beim Beitritt (oder erst nach Bestätigung der Server-Regeln von Discord) erscheint im Willkommens-Kanal eine Nachricht mit Erwähnung und einer Box mit Titel, Text, Bild und Banner. Optional zusätzlich eine private Nachricht. |
| Abschied | Optional eine kurze Zeile, wenn jemand den Server verlässt. |
| Auto-Rollen | Rollen, die jedes neue Mitglied bekommt, sofort oder nach Bestätigung der Server-Regeln. |
| Verifizierung | Eine Nachricht mit einem Knopf; ein Klick vergibt oder entfernt die eingestellten Rollen, optional erst ab einem Mindestalter des Discord-Kontos. Mit **Regel-Fenster** öffnet der Klick zuerst ein Fenster mit Regel-Kurzfassung, Pflicht-Haken und auf Wunsch einer Kontrollfrage; erst nach dem Absenden gibt es die Rollen. Für ältere Discord-Apps gibt es optional den Knopf „Formular lädt nicht?“, dann kommen die Regeln als private Nachricht. |
| Rollenvergabe | Panels mit bis zu 20 Rollen. Modi: **Umschalten**, **Nur eine**, **Nur hinzufügen**, **Nur entfernen** (je Rolle ein Knopf) oder **Auswahl-Dialog** (ein Knopf „Rollen anpassen“ öffnet ein Fenster mit allen Rollen, eigene schon angehakt), auch als „nur eine“. Optional nur für Mitglieder mit bestimmten Rollen. |

Ist ein Konto zu jung und greift der automatische Bann, bekommt es weder Begrüßung noch Auto-Rollen.

### Einrichten im Panel { #community-setup data-rights="canManageDiscordCommunity admin" }

Unter **Administration → Discord-Community**, Reiter **Begrüßung & Auto-Rollen**, **Verifizierung** und
**Rollenvergabe**:

- Neben jedem Formular zeigt eine **Vorschau**, wie die Nachricht in Discord aussieht. Platzhalter wie `{user}`,
  `{user_name}`, `{server}` oder `{member_count}` ersetzt der Bot beim Senden; die vollständige Liste steht auf der
  Seite.
- Verifizierung und Rollenvergabe postest du mit **Senden**. Spätere Änderungen aktualisieren die bestehende
  Nachricht, **Neu senden** postet sie neu.
- Wurde eine Nachricht in Discord gelöscht, zeigt die Seite sie wieder als **Nicht gesendet** (oder **Fehlt**).
  Neu gepostet wird sie nur über **Senden**, nie automatisch.
- Die letzten Bestätigungen des Regel-Fensters stehen unten auf der Verifizierungs-Seite unter
  **Regeln akzeptiert**.
- Rollen über der Bot-Rolle, Team-Rollen, Rollen mit Moderationsrechten und von Integrationen verwaltete Rollen
  lassen sich nicht vergeben; die Seite markiert sie.

!!! warning
    Klicks auf einen Knopf gehen immer an den Bot der Instanz, die die Nachricht gesendet hat. Auf einer Instanz,
    die nicht an Discord sendet, lassen sich die Einstellungen ändern, aber gesendet, begrüßt und vergeben wird
    nichts.

## Discord-Logs { #discord-logs }

Der Bot schreibt ein Protokoll des Discord-Servers in Log-Kanäle.

| Bereich | Beispiele |
|---|---|
| Mitglieder | Beitritt (mit Kontoalter und genutzter Einladung), Verlassen (mit Rollen), Rollen-, Nickname- und Namensänderungen, Boosts |
| Nachrichten | bearbeitet (alter und neuer Text), gelöscht (mit Inhalt), Massenlöschungen |
| Moderation | Bann, Entbannen, Kick, Timeout, AutoMod, jeweils mit Auslöser und Grund |
| Sprachkanäle | betreten, verlassen, wechseln |
| Kanäle, Rollen, Server | anlegen, ändern, löschen, Berechtigungen, Emojis, Sticker, Webhooks, Integrationen |
| Einladungen | neue Einladungen |
| Verifizierung und Rollenvergabe | Verifizierungen und Fehler der Community-Funktionen |

Auslöser von Banns, Kicks, Rollen- und Kanaländerungen kommen aus dem Audit-Log von Discord. Wer eine Nachricht
gelöscht oder jemanden im Sprachkanal verschoben hat, ist oft nicht feststellbar; dann steht dort „unbekannt“.

!!! warning "Datenschutz"
    Damit bearbeitete und gelöschte Nachrichten ihren Text zeigen, speichert das Panel Nachrichteninhalte eine
    einstellbare Zeit (1 bis 30 Tage, Standard 7). Sie erscheinen nur in den Log-Kanälen, nie im Panel.
    Ticket- und Team-Kategorien sollten ausgenommen sein, und die Log-Kanäle sollten nur wenige sehen.

### Einrichten { #discord-logs-setup data-rights="canManageDiscordLogs admin" }

Unter **Administration → Discord-Logs** schaltest du jedes Ereignis einzeln an oder aus, wählst einen eigenen Kanal
oder den Standard-Kanal und legst fest, ob Aktionen des Panel-Bots mitgeloggt werden. Geloggt wird nur, wenn die
Instanz an Discord sendet.

## Weitere Befehle { #more-commands }

| Befehl | Was passiert |
|---|---|
| `/help` | Kurze Übersicht aller Befehle, nur für dich sichtbar. |
| Nutzer → **Apps → Im Panel öffnen** | Link zur Akte dieses Nutzers im Panel. Wer den Eintrag sieht, legt der Discord-Server fest (Servereinstellungen → Integrationen); öffnen kann den Link nur, wer im Panel Akten sehen darf. |
| `/plane todo` | Legt eine Aufgabe in Plane an: Projekt, Titel, Beschreibung, Priorität und bis zu fünf Screenshots. Nur mit Team-Rolle und eingeschaltetem Plane-Modul. |
| `/template-post` | Sendet eine Vorlage aus dem Embed-Builder in einen Kanal, siehe [Embed-Builder](embed-builder.md). |
