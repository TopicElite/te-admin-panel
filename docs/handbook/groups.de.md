# Gruppen und Vorlagen

Rechte vergibst du am besten über Gruppen statt einzeln: Eine Änderung an der Gruppe gilt sofort für alle
Mitglieder. Es gibt drei Arten von Gruppen, die sich nicht gegenseitig ersetzen.

| Art | Wo sie wirkt | Was sie steuert | Menü | Recht |
|---|---|---|---|---|
| **Tool-Gruppe** | Panel (Website) | Seiten und Funktionen im Browser | **Administration → Tool-Gruppen** | `canChangePermission` |
| **IC-Menü-Gruppe** | Im Spiel, IC-Menü `te_staff` | Aktionen im Staff-Menü (heilen, teleportieren, bannen …) | **Administration → IC-Menü-Gruppen** | `canManageICMenuRights` |
| **FiveM-Gruppe** | FiveM selbst (ACE) | Befehle und Resources, die nach ACE-Rechten fragen; die Primärgruppe des Frameworks | **Administration → FiveM-Gruppen** | `canManageFivemRights` |

!!! tip "Faustregel"
    Ändere die Gruppe, nicht die Rechte einzelner Personen, außer für begründete Ausnahmen. Einzelne Rechte kommen
    immer **zusätzlich** zur Gruppe dazu; sie nehmen nichts weg.

## Tool-Gruppen { #tool-groups data-rights="canChangePermission" }

Eine Tool-Gruppe bündelt Panel-Rechte. Jedes Teammitglied hat **höchstens eine** Tool-Gruppe; Einzelrechte am
Teammitglied kommen dazu.

### Gruppe anlegen und bearbeiten { #tool-group-edit }

1. Öffne **Administration → Tool-Gruppen**. Links stehen alle Gruppen, **+ Neu** legt eine an (Name und Farbe).
2. Wähle eine Gruppe. Unter **Grundeinstellungen** änderst du Name und Farbe.
3. Setze oder entferne die Rechte per Haken.
4. Speichere im Fuß der Seite mit **Speichern**. Die Leiste bleibt beim Scrollen sichtbar und zeigt,
   wie viele Änderungen noch offen sind, Name und Farbe eingeschlossen; **Verwerfen** nimmt sie zurück. Die Rechte gelten sofort für alle
   Mitglieder.

- Die **eigene** Tool-Gruppe ändert nur ein Admin.
- Rechte mit dem Zusatz „nur Admin vergibt“ setzt nur ein Admin; speichert jemand anderes, bleiben sie unverändert.
- Rechte abgeschalteter Module erscheinen nicht, bleiben aber gespeichert.
- **Löschen** fragt nach dem Gruppennamen und nennt, wie viele Teammitglieder die Gruppe haben. Sie verlieren die
  Rechte der Gruppe sofort; Einzelrechte, die ihnen direkt vergeben wurden, bleiben.

### Ein Recht schnell finden { #find-permission }

Die Rechte sind nach den Seiten des Panels gegliedert. Dieselbe Ansicht gibt es bei den Rechten eines einzelnen
Teammitglieds.

- **Suche:** Ein Begriff wie „bann“ oder „garage“ lässt nur die passenden Rechte stehen. Die Taste `/` springt ins
  Suchfeld.
- **Alle**, **Nur gesetzte**, **Geändert:** zeigt alles, nur was die Gruppe darf oder nur, was du seit dem Öffnen
  angefasst hast.
- **Leiste links:** je Bereich die Zahl der gesetzten Rechte (z. B. 3/18); ein Klick springt dorthin.
- **Einklappen:** Ein Klick auf eine Überschrift klappt den Bereich zu oder auf; **Alle einklappen** gilt für alle.
  Bereiche ohne gesetztes Recht sind anfangs zu.
- **Alle an** / **Alle aus:** setzt oder entfernt alle Rechte eines Bereichs.

Was jedes Recht freischaltet, steht in der [Rechte-Referenz](permissions.md).

### Gruppe zuweisen { #tool-group-assign }

Die Tool-Gruppe eines Teammitglieds setzt du auf seiner Seite unter **Team** im Reiter **Berechtigungen** (siehe
[Team](team.md)). Wer sich über einen weiteren Login-Anbieter anmeldet, kann die Tool-Gruppe auch aus den Gruppen des
Anbieters bekommen ([Login-Anbieter](../login-providers.md)). Ohne Admin-Recht kannst du dir selbst keine Gruppe
geben und keine Gruppe mit Admin-Rechten vergeben oder entziehen.

!!! note "Discord-Rollen geben keine Tool-Gruppe"
    Die Team-Rolle in Discord entscheidet nur, **ob** jemand ins Panel kommt, nicht **was** er darf. Ein neues
    Teammitglied hat erst einmal keine Rechte, bis du ihm eine Tool-Gruppe oder Einzelrechte gibst. Automatisch
    kommt eine Tool-Gruppe nur über einen Login-Anbieter mit Gruppen-Zuordnung (Owner richten sie unter
    **Einstellungen → Anmeldung** ein).

Jede Änderung an Gruppen und an den Rechten eines Mitglieds steht im Protokoll (**Einstellungen → Protokoll**, Art
**Rechte und Gruppen**; nur Admins): wer, wann, welche Rechte vorher und nachher, mit dem Namen des Mitglieds und der
Gruppe und der Beschriftung jedes Rechts. Das Admin-Recht steht unter der eigenen Art **Admin-Recht**; Sperren und der
Team-Beitritt sind kein Recht und stehen unter **Teammitglieder**.

## IC-Menü-Gruppen { #ic-groups data-rights="canManageICMenuRights" }

Eine IC-Menü-Gruppe bündelt die Rechte im Staff-Menü `te_staff` im Spiel. Auch hier hat jedes Teammitglied höchstens
eine Gruppe, und Einzelrechte kommen dazu. Eine Gruppe lässt sich auch nur für einen bestimmten Charakter vergeben.

1. Öffne **Administration → IC-Menü-Gruppen**, wähle eine Gruppe oder lege mit **+ Neu** eine an.
2. Unter **Grundeinstellungen**: Name, Farbe und **Duty-Pflicht (Mitglieder müssen on-duty sein)**. Mit
   Duty-Pflicht wirken die meisten Rechte erst, wenn das Mitglied im Spiel in den Dienst geht.
3. Setze die Rechte; Suche, Filter und Leiste funktionieren wie bei den Tool-Gruppen.
4. **Speichern** im Fuß der Seite. Die Mitglieder, die gerade online sind, bekommen die neuen Rechte sofort im Spiel.

- Ohne das Recht **Duty** kann die Gruppe nicht in den Dienst gehen. Alle Rechte, die der Duty-Pflicht unterliegen,
  sind dann gesperrt und werden beim Speichern entfernt. Team-Chat und Privatnachrichten bleiben nutzbar.
- **Löschen** fragt nach dem Gruppennamen; die Mitglieder verlieren die IC-Rechte sofort.
- Zugewiesen wird beim Teammitglied im Reiter **IC-Menü Rechte**, dort auch die Ausnahme von der Duty-Pflicht für
  einzelne Personen ([Team](team.md)). Was jedes IC-Recht bewirkt, steht unter [IC-Menü](ic-menu.md).

## FiveM-ACE-Gruppen { #fivem-groups data-rights="canManageFivemRights" }

ACE (Access Control Entries) ist das Rechtesystem von FiveM selbst. Es entscheidet, wer bestimmte Server-Befehle und
Resources nutzen darf, unabhängig von Panel und IC-Menü. Das Panel verwaltet die Gruppen und schickt jede Änderung
sofort an den Spielserver; von Hand in Konfigurationsdateien eintragen musst du nichts.

### Gruppen verwalten { #fivem-groups-manage }

Unter **Administration → FiveM-Gruppen**:

- **+ Neu:** **Technischer Name** (z. B. `admin`, später nicht änderbar, weil ACEs daran hängen), **Anzeigename** und
  optional **Erbt von**. Eine Gruppe übernimmt alle ACEs der Gruppe, von der sie erbt, auch über mehrere Stufen; ohne
  Angabe erbt sie von der Standard-Gruppe. Ein Kreis (A erbt von B erbt von A) wird abgelehnt.
- **Bearbeiten:** Anzeigename, Vererbung, **Priorität** und **Standard-Gruppe**. Hat ein Spieler mehrere Gruppen,
  wird die mit der niedrigsten Priorität seine Primärgruppe im Framework (z. B. admin 10, support 20, user 99).
- **Standard-Gruppe:** gilt für Spieler ohne Zuweisung, alle anderen Gruppen erben ihre ACEs. Es gibt immer genau
  eine; Standard-Gruppen lassen sich nicht löschen.
- **+ ACE hinzufügen:** ein ACE mit dem Wert **allow** oder **deny**, optional aus einer
  [ACE-Vorlage](#ace-templates).
- **Löschen** fragt nach dem technischen Namen. Zugewiesene Spieler verlieren die Rechte sofort, Kind-Gruppen hängen
  auf die Standard-Gruppe um.

### Gruppen und ACEs vergeben { #fivem-groups-assign }

FiveM-Gruppen und einzelne ACEs vergibst du in der Akte eines Spielers bzw. beim Teammitglied im Reiter
**FiveM-Rechte**, global oder für einen bestimmten Charakter. Zur Auswahl stehen nur Gruppen, die du vorher hier
angelegt hast, und Charaktere nur, wenn das Panel welche in der Spiel-Datenbank findet. Deine eigenen FiveM-Rechte ändert nur ein Admin.
Die Übersicht aller Vergaben steht unter **Administration → FiveM-Rechte** mit den Reitern **Gruppen** und
**Individuelle ACEs** (Suche und Filter, nur lesbar).

### Panel-, IC- und ACE-Rechte im Vergleich { #comparison }

| System | Wo wirkt es? | Was steuert es? |
|---|---|---|
| Panel-Rechte (Tool-Gruppen) | Panel im Browser | Seiten und Funktionen des Panels |
| IC-Rechte (IC-Menü-Gruppen) | Im Spiel, IC-Menü | Aktionen im Staff-Menü |
| ACE-Rechte (FiveM-Gruppen) | FiveM-Server | Befehle, Resources und alles, was FiveM per ACE prüft |

## Mehrere Server { #server-scope data-rights="canChangePermission canManageICMenuRights canManageFivemRights" }

Führt das Panel einen Live- und einen Testserver, hat jede Tool-, IC-Menü- und FiveM-Gruppe eine Karte
**Gilt auf**: *Allen Servern* (Standard), *Nur Live-Servern*, *Nur Testservern* oder *Ausgewählten Servern*.
Für die letzte Wahl hakst du die Server an; ein später angelegter Server zählt erst, wenn du ihn anhakst.
*Ausgewählten Servern* ohne Haken speichert das Panel nicht, sondern zeigt eine Meldung am Formular.

Auf einem Server außerhalb zählt die Gruppe im Spiel nicht:

- **Tool-Gruppe**: Das Mitglied ist dort ein normaler Spieler, ohne Staff-Menü und ohne Bann oder Verwarnung
  aus dem Spiel. Die Panel-Rechte im Browser bleiben.
- **IC-Menü-Gruppe**: Dort keine IC-Rechte und keine Duty-Pflicht; IC-Rechte, die das Mitglied oder ein
  Charakter direkt hat, gelten weiter.
- **FiveM-Gruppe**: Dort bekommt niemand die Gruppe und ihre ACEs. Die Standardgruppe gilt immer auf jedem Server.

Admins und Owner zählen überall. Jede Änderung steht im Protokoll.

## ACE-Vorlagen { #ace-templates data-rights="canManageFivemRights" }

Unter **Vorlagen → ACE-Vorlagen** legst du häufig gebrauchte ACEs einmal an: **Name**, **ACE**, **Wert**
(allow/deny) und optional eine **Beschreibung**. Beim Hinzufügen eines ACE (zu einer FiveM-Gruppe oder einem Spieler)
wählst du die Vorlage unter **Vorlage (optional)**, statt den ACE abzutippen.

## Sanktionsvorlagen verwalten { #sanction-templates data-rights="canCreateAndEditTemplates" }

Sanktionsvorlagen sind vorgefertigte Begründungen für Verwarnungen, Banns und Notizen. Gut gepflegte Vorlagen sorgen
für einheitliche Texte im ganzen Team. Wie man sie beim Sanktionieren benutzt, steht unter
[Sanktionen](sanctions.md).

### Vorlage anlegen { #sanction-template-create }

1. Öffne **Vorlagen → Sanktions-Vorlagen** und klicke **+ Neue Vorlage**.
2. **Titel:** wofür die Vorlage gedacht ist (z. B. „RDM – erster Verstoß“).
3. **Beschreibung** (optional): kurzer Hinweis für das Team.
4. **Typ:** wo die Vorlage zur Auswahl steht: **Überall**, **User Warn**, **User Temp. Ban**, **User Ban** oder
   **User Notes**. Beim Temp-Bann kannst du eine **Dauer** (Tage, Stunden, Minuten) vorbelegen; leer oder 0 heißt
   keine automatische Dauer.
5. **Nachricht:** der Text, der als Grund eingesetzt wird.
6. **Reihenfolge** (kleinere Zahlen zuerst) und **Aktiv** (nur aktive Vorlagen stehen zur Auswahl).
7. **Vorlage erstellen**. Die Vorlage steht sofort allen zur Verfügung.

### Bearbeiten und löschen { #sanction-template-edit }

Die Liste lässt sich nach Titel, Beschreibung und Typ durchsuchen. **Bearbeiten** öffnet die Vorlage. Löschen braucht
zusätzlich das Recht `canDeleteTemplates` und fragt nach dem Titel der Vorlage. Statt zu löschen kannst du eine
Vorlage auch auf inaktiv setzen.

### Was eine gute Vorlage ausmacht { #sanction-template-tips }

- Den Regelverstoß klar benennen, ohne die Person zu bewerten.
- Neutrale, sachliche Sprache.
- Auf den Abschnitt eurer Regeln verweisen.
- Stellen für individuelle Angaben markieren, z. B. „[Datum des Vorfalls]“.
