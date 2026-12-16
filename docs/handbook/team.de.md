# Team

Im Bereich **Team** stehen alle Personen mit Zugang zum Panel oder zum IC-Menü. Hier verwaltest du ihre Rechte,
trägst deine Abwesenheiten ein und siehst die Support-Aktivität und die Bewertungen des Teams.

## Teamliste { #team-list data-rights="canViewWebUser" }

1. Klicke in der Seitenleiste auf **Team**.
2. Der Reiter **Aktiv** zeigt alle aktiven Teammitglieder mit Name, Discord-ID, Rollen und Status, auch
   Owner und Admins ohne Team-Rolle; **Blockiert & Inaktiv** zeigt gesperrte und ausgeschiedene.
3. Das Suchfeld filtert nach Name und Discord-ID.
4. Klicke auf ein Teammitglied, um sein **Teamprofil** zu öffnen.

### IC-only-Konten { #ic-only data-rights="canManageIcRights&canManageFivemRights" }

Ein IC-only-Konto hat nur Rechte im IC-Menü, keinen Zugang zum Panel. Klicke auf **+ IC-User erstellen**, gib die
**Discord ID** ein und klicke auf **Erstellen**. Einen Namen gibst du nicht ein: Das Panel übernimmt den Namen aus
Discord.

Vorher müssen zwei Dinge stimmen, sonst lehnt das Panel ab und nennt den Grund:

1. Der Spieler ist dem Discord-Server beigetreten.
2. Er hat einen **Whitelist-Eintrag**. Den gibst du in seiner Spielerakte (siehe [Spieler](players.md)); die Akte
   gibt es, sobald das Panel den Spieler kennt, etwa nach seinem ersten Besuch auf dem Server.

Danach vergibst du im Teamprofil seine IC-Menü- und FiveM-Rechte.

## Das Teamprofil { #member-profile data-rights="canViewWebUser" }

Im Kopf stehen Name, Discord-Tag und Abzeichen: **IC-Only**, **Owner**, **Admin**, **Blockiert** oder **Aktiv**
sowie die Team-Rollen aus Discord. Darunter:

| Feld | Bedeutung |
|---|---|
| **Discord ID** | die Discord-Kennung |
| **Web-Zugang** | ob das Konto das Panel nutzen darf: **Aktiviert** (Team-Rolle vorhanden), **Deaktiviert** (keine Team-Rolle) oder **Gesperrt** (blockiert, gilt auch mit Team-Rolle) |
| **Team Beitritt** | seit wann die Person im Team ist |
| **Datenbank ID** | interne Nummer |
| **Administrator** | Owner, Admin oder nein |

**Benutzerprofil** öffnet die Spielerakte derselben Person (siehe [Spieler](players.md)). Je nach Einrichtung
führt **IC-Aktionen** zu einer Grafana-Auswertung ihrer Aktionen im Spiel.

Darunter liegen Reiter, die du nur mit dem passenden Recht siehst: **Berechtigungen**, **IC-Menü Rechte**,
**FiveM-Rechte**, **Support Aktivitäten**, **Bewertungen** und **Grafana**. **IC-Menü Rechte**, **FiveM-Rechte** und
**+ IC-User erstellen** gibt es nur, solange das Modul **IC-Menü & FiveM-Rechte** an ist, auch für Owner. Rechts listet **Durchgeführte
Aktionen** alle Verwarnungen, Banns und Notizen, die dieses Teammitglied ausgesprochen bzw. geschrieben hat.

### Grafana-Zugang { #grafana data-rights="canManageGrafana admin" }

Ist Grafana angebunden, legst du im Reiter **Grafana** einen Zugang an (**Zugang anlegen**, Anmeldung über
Discord, ohne Passwort), ordnest Organisationen mit Rolle zu (**Zuordnen**), sperrst den Zugang oder löschst ihn
(**Zugang löschen**). Jede Änderung steht im **Protokoll** darunter. Grafana-Server-Admins verwaltet das Panel
nicht.

## Team-Beitritt und Admin-Recht { #join-date-admin data-rights="canEditWebUserProfile admin" }

- **Team Beitritt:** Klicke auf den Stift neben dem Feld, wähle das **Beitrittsdatum** und klicke auf
  **Speichern**. Leer lassen entfernt das Datum. Dafür brauchst du **Teamprofil bearbeiten**
  (`canEditWebUserProfile`).
- **Admin-Recht:** Neben **Administrator** steht **Zum Admin machen** bzw. **Entziehen**; beides fragt vorher nach.
  Den Knopf nutzen nur Owner; Admins sehen ihn ausgegraut. Owner selbst lassen sich im Panel weder ändern noch sperren (siehe
  [Owner und Rechte](../owner-and-permissions.md)).

Discord-Name und -Avatar übernimmt das Panel automatisch aus Discord.

## Teammitglied blockieren { #block data-rights="canBlockWebUser" }

Ein blockiertes Teammitglied kann sich zwar noch anmelden, sieht aber nur die Seite „Kein Zugriff“. Die Sperre
lässt sich jederzeit aufheben. Anlässe sind etwa eine längere Inaktivität, eine laufende Untersuchung oder das
Ausscheiden aus dem Team.

1. Öffne das Teamprofil.
2. Klicke auf **Blockieren** und bestätige die Rückfrage. Der Zugang endet sofort; persönliche API-Tokens werden
   endgültig widerrufen und der Grafana-Zugang gesperrt.
3. Zum Aufheben öffne das Profil erneut und klicke auf **Entsperren**.

Dich selbst, Owner und – ohne Admin-Recht – Admins kannst du nicht blockieren. Sprich Sperren vorher ab, wie es
eure Regeln vorsehen.

Verliert jemand die Team-Rolle in Discord, sperrt das Panel das Konto selbst. Sperren, Entsperren und Änderungen
am Team-Beitritt stehen im Protokoll (**Einstellungen → Protokoll**, Art **Teammitglieder**; nur Admins), die
automatische Sperre mit „Panel (Team-Rolle in Discord entfernt)“ als Auslöser.

## Panel-Berechtigungen { #panel-permissions data-rights="canChangePermission admin" }

Panel-Berechtigungen (auch Tool-Rechte) steuern, welche Seiten und Funktionen jemand im Panel nutzen darf. Sie
sind getrennt von den IC-Rechten. Welches Recht welche Seite freischaltet, steht in der
[Rechte-Referenz](permissions.md).

**Über eine Tool-Gruppe (empfohlen):**

1. Öffne den Reiter **Berechtigungen** im Teamprofil.
2. Wähle unter **Tool-Gruppe** eine Gruppe und klicke auf **Gruppe setzen**.

Rechte aus der Gruppe tragen ein **G** und lassen sich hier nicht abwählen. Tool-Gruppen selbst verwaltest du
unter [Gruppen](groups.md).

**Einzelne Rechte:**

1. Die Rechte sind nach den Seiten des Panels gegliedert. Suche ein Recht über das Suchfeld oder zeige mit
   **Nur gesetzte** bzw. **Geändert** nur einen Teil.
2. Setze oder entferne die Häkchen.
3. Klicke unten auf **Berechtigungen speichern** (**Verwerfen** setzt alles zurück).

Die neuen Rechte gelten ab der nächsten Seite, die das Mitglied öffnet. Effektiv hat jemand die Rechte seiner
Tool-Gruppe **und** seine Einzelrechte. Owner und Admins haben jedes Recht, egal welche Häkchen gesetzt sind; der
Zähler über der Liste zeigt dann **Alle … Rechte (Owner)** bzw. **(Admin)**.

Unter **Embed-Builder – Erlaubte Kanäle** legst du fest, in welche Discord-Kanäle das Mitglied über den Embed
Builder senden darf (**Kanäle speichern**).

!!! warning "Grenzen"
    Ohne Admin-Recht kannst du nur Rechte vergeben, die du selbst hast, und weder deine eigenen Rechte oder deine
    eigene Tool-Gruppe ändern noch die eines Admins. Rechte, die als „nur Admin vergibt“ markiert sind, vergibt
    nur ein Admin – auch nicht auf dem Umweg über eine Tool-Gruppe.

## IC-Menü-Rechte { #ic-rights data-rights="canManageIcRights admin" }

IC-Rechte steuern, was ein Teammitglied im IC-Menü `te_staff` im Spiel darf, etwa heilen, teleportieren oder
Server-Werkzeuge nutzen (siehe [IC-Menü](ic-menu.md)). Sie gelten global oder nur für einen bestimmten Charakter.

1. Öffne den Reiter **IC-Menü Rechte**. Oben wählst du **Global** oder einen Charakter.
2. Wähle unter **Berechtigungsgruppe** eine IC-Gruppe und klicke auf **Gruppe setzen**. Eine Gruppe mit
   **Duty-Pflicht** verlangt, dass das Mitglied im Duty-Modus ist, bevor die Rechte greifen.
3. Setze bei Bedarf zusätzliche Einzelrechte. Rechte aus der Gruppe sind ausgegraut; Einzelrechte gelten
   zusätzlich.
4. Klicke auf **IC Rechte speichern** bzw. **Char IC Rechte speichern**.

Ist global schon eine Gruppe gesetzt, lässt sich für einen Charakter keine weitere Gruppe wählen. Entzogene Rechte
wirken sofort, auch im laufenden Spiel. Eigene IC-Rechte ändert nur ein Admin. IC-Gruppen verwaltest du unter
[Gruppen](groups.md).

## FiveM-Rechte { #fivem-rights data-rights="canManageFivemRights admin" }

Im Reiter **FiveM-Rechte** weist du dem Mitglied FiveM-Gruppen (**+ Gruppe**) und einzelne ACEs (**+ ACE**) zu,
global oder je Charakter. Dieselbe Ansicht gibt es im Reiter **Rechte** der Spielerakte. Eigene FiveM-Rechte
ändert nur ein Admin.

- **+ Gruppe** bietet nur Gruppen an, die es schon gibt: Lege sie zuerst unter **Administration → FiveM-Gruppen**
  an (siehe [Gruppen](groups.md#fivem-groups)). Ist die Liste leer, fehlen sie noch.
- Wer keine Gruppe hat, erbt die ACEs der **Standard-Gruppe**; eine zugewiesene Gruppe erbt sie ebenfalls.
- Die Auswahl eines Charakters gibt es nur, wenn das Panel Charaktere des Mitglieds in der Spiel-Datenbank findet
  (siehe [Spieler](players.md#fivem-account)). Ohne Charaktere vergibst du nur global.

## Meine Abwesenheit { #absence }

Deine Abwesenheiten trägst du in einem Kalender ein, als Zeitraum mit Uhrzeit oder ganztägig. Im selben Kalender
siehst du die Abwesenheiten des restlichen Teams.

1. Klicke unten in der Seitenleiste auf deinen Namen und dann auf **Abwesenheit**.
2. Klicke auf **+ Abwesenheit eintragen** oder direkt auf einen Tag im Kalender.
3. Wähle **Start** und **Ende**. Für ganze Tage setze **Ganztägig**, dann entfallen die Uhrzeiten.
4. Gib einen **Grund** ein, etwa „Urlaub“, und klicke auf **Speichern**.

Klickst du auf einen eigenen Eintrag, kannst du ihn ändern oder **Löschen**; ein versehentlich gelöschter Eintrag
lässt sich in der Meldung danach wiederherstellen. Einträge anderer kannst du nur ansehen.

!!! tip
    Trage Abwesenheiten früh ein und gib einen kurzen Grund an. Er erscheint in der Support-Übersicht als
    Tooltip.

## Support-Aktivität { #support-activity data-rights="canViewSupportActivity admin" }

Die Support-Aktivität zeigt je Teammitglied, wie aktiv es im Support war. Alle Werte erfasst das Panel
automatisch.

1. Klicke in der Seitenleiste auf **Aktivitäten → Support**.
2. Wähle oben **Woche** oder **Monat** und dann den Zeitraum.
3. Sortiere über die Spaltenköpfe; über **Filter anpassen** blendest du einzelne Mitglieder aus.

### Was gezählt wird { #metrics }

| Spalte | Was | Woher |
|---|---|---|
| **Team Beitritt** | seit wann im Team | Teamprofil |
| **IC-Stunden** | Spielzeit auf dem Server | Verbinden und Trennen im Spiel |
| **Voice Support** | Voice-Support-Gespräche | Support-Sprachkanäle in Discord |
| **Ø Sterne** | Durchschnitt der Bewertungen, in Klammern die Anzahl | nur mit Recht für Bewertungen |
| **Ticket Msgs** | Nachrichten in Ticket-Kanälen | Discord |
| **Einreise-Dienst** / **Dienst (Anz.)** | Zeit und Anzahl im Einreise-Dienst | Einreise-Skript |
| **Eingereiste Spieler** | wie viele Spieler das Mitglied eingereist hat | Einreise-Skript |
| **Duty-Modus** / **Duty (Anz.)** | Zeit und Anzahl im Duty-Modus | Duty-Schalter im IC-Menü |
| **Letzte Verbindung** | letzter Besuch auf dem Server | Spielserver |

Einreise-Dienst und Duty-Modus sind getrennte Zeiten; der Duty-Modus zählt nicht als Einreise-Dienst. Steht bei
den Ticket-Nachrichten ein `~`, ist der Wert für einen älteren Zeitraum aus Wochenwerten genähert.

Ist das Panel kurz nicht erreichbar (Update, Neustart), merkt sich der Spielserver Duty an/aus, den
Einreise-Dienst und jede Einreise und liefert alles mit der echten Uhrzeit nach.

### Abwesenheit in der Übersicht { #absence-dots }

In der Wochenansicht hat jeder Tag einen Punkt. Ein **roter Punkt** zeigt eine eingetragene Abwesenheit; fahre
mit der Maus darüber, um den Grund zu sehen. In der Monatsansicht zählt eine Spalte die Abwesenheitstage.

!!! note "Wochenwechsel"
    Eine Woche beginnt montags um 00:00 Uhr (Systemzeitzone des Panels). Offene Zeiten im Einreise-Dienst und im
    Duty-Modus werden dabei geschlossen; wer im Dienst bleibt, bekommt wenige Minuten später automatisch eine
    neue. Live siehst du beides auf dem Dashboard: **Teammitglieder im Duty-Modus** und **Einreisebeamte im Dienst**.

## Support-Tab und Bemerkungen { #support-remarks data-rights="canEditSupportActivity admin" }

Im Teamprofil zeigt der Reiter **Support Aktivitäten** die Werte einer Woche als Kacheln, dazu die Verfügbarkeit
je Tag. Wähle oben die Woche.

Unter **Bemerkungen** hältst du eine Notiz zu dieser Woche fest und klickst auf **Speichern**. Die gezählten Werte
selbst lassen sich nicht ändern, sie kommen immer aus den Rohdaten.

## Support-Bewertungen { #ratings data-rights="canViewSupportRatings" }

Nach einem Voice-Support oder einem geschlossenen Ticket können Spieler den Support mit 1 bis 5 Sternen
bewerten und eine kurze Rezension schreiben. Die Bewertungen erscheinen nur im Panel.

### So läuft es für den Spieler { #rating-flow }

1. Verlässt der Spieler den Support-Kanal, legt der Bot einen privaten Thread an, den nur er sieht.
   Voraussetzung: Es war mindestens ein Teammitglied im Kanal.
2. Der Spieler vergibt 1 bis 5 Sterne; die zählen sofort. Danach öffnet sich ein kurzes Formular: Sterne,
   **Problem gelöst?** (Ja/Teilweise/Nein), Stichworte wie „Freundlich“ oder „Lange Wartezeit“ und eine optionale
   Rezension. Wer das Formular wegklickt, kann es über **Details & Rezension** wieder öffnen oder mit **Fertig**
   nur mit Sternen abschließen. **Nicht bewerten** löscht den Thread sofort.
3. Der Thread bleibt 3 Tage offen (Einstellung `support-ratings.deadline-hours`). Wer noch nicht bewertet hat, wird
   nach 1 Tag, nach 2 Tagen und 12 Stunden vor Ablauf erinnert (ein Drittel, zwei Drittel, fünf Sechstel der Zeit). Danach wird der Thread gelöscht.

### Bewertungen für Tickets { #ticket-ratings }

Ob eine Ticket-Kategorie Bewertungen auslöst, legt die Ticket-Konfiguration je Kategorie fest:

- **Persönlich:** Die Bewertung zählt für das Teammitglied, dem das Ticket zugewiesen ist. Claimen ist nicht
  nötig: Wer als Erstes aus dem Team in ein freies Ticket schreibt, bekommt es zugewiesen. Übergaben laufen wie
  bisher über Claim oder Transfer.
- **Team:** für Kategorien, in denen mehrere zusammenarbeiten. Die Bewertung zählt für die Kategorie, nicht für
  einen persönlichen Durchschnitt.
- **Aus:** keine Bewertung.

Bewerten können der Ersteller des Tickets und hinzugefügte Spieler, aber keine Teammitglieder. Automatisch
geschlossene Tickets und Tickets ohne Antwort aus dem Team lösen keine Bewertung aus.

### Wo du die Bewertungen findest { #rating-views }

| Ort | Was du siehst |
|---|---|
| **Aktivitäten → Bewertungen** | alle Bewertungen mit Filter nach Teammitglied, Art (Voice/Ticket), Sternen, Zeitraum und Rezension, dazu Durchschnitt, Antwortquote, Anteil „Problem gelöst“ und die häufigsten Stichworte |
| **Team → Mitglied → Bewertungen** | Durchschnitt, Anzahl und Verteilung des Mitglieds sowie die 20 jüngsten Bewertungen |
| **Aktivitäten → Support** | Spalte **Ø Sterne** für die gewählte Woche bzw. den Monat |

Waren mehrere Teammitglieder im Support-Kanal, zählt die Bewertung für alle. Sie zählt in die Woche, in der der
Support stattfand, nicht in die der Abgabe.

### Bewertungen löschen { #delete-ratings data-rights="canDeleteSupportRatings" }

**Löschen** entfernt eine Bewertung aus allen Listen und Durchschnitten. Das lässt sich im Panel nicht
rückgängig machen; wer gelöscht hat, wird festgehalten.
