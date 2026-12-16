# Embed-Builder

Mit dem **Embed-Builder** baust du gestaltete Discord-Nachrichten zusammen, etwa Ankündigungen, Regelwerke
oder Bewerbungsaufrufe, und schickst sie über den Panel-Bot in einen Kanal. Rechts siehst du beim Bauen die
Vorschau. Gesendete Nachrichten lassen sich später unter **Gesendete Embeds** korrigieren.

Senden und Bearbeiten gehen nur auf der Panel-Instanz, die an Discord sendet
([Zwei Instanzen, ein Bot](../discord.md#zwei-instanzen-ein-bot)). Vorlagen, Freigaben und das Aufnehmen alter
Nachrichten funktionieren auch auf einer zweiten Instanz.

## Eine Nachricht bauen und senden { #send data-rights="admin canUseEmbedBuilder canManageEmbedPermissions" }

**Embeds → Embed-Builder** in der Seitenleiste.

1. Oben den **Kanal** wählen. Zur Auswahl stehen nur Kanäle, die dir freigegeben sind; Admins sehen alle.
2. Optional unter **Vorlage laden** eine Vorlage als Ausgangspunkt laden. Angeboten werden die Vorlagen
   dieses Kanals und die globalen.
3. Optional **Titel in „Gesendete Embeds“** setzen. Leer bleibt dort die erste Textzeile stehen.
4. Die **Accent-Farbe** einstellen, also den farbigen Balken links an der Nachricht.
5. **Komponenten** hinzufügen: **+ Text** (Markdown), **─ Trenner** (Linie oder Abstand), **🖼️ Bild**,
   **📋 Section** (Text mit kleinem Bild daneben) oder **🔗 Buttons** (Links).
6. Die **Vorschau** rechts prüfen; sie zeigt die Nachricht so, wie sie im Discord ankommt.
7. **Senden →**. Die Nachricht erscheint sofort im Kanal. Die Meldung danach verlinkt sie im Discord und
   bietet **Bearbeiten** an.

!!! note "Der Kanal steht nach dem Senden fest"
    Text, Farbe, Bilder und Buttons lassen sich unter **Gesendete Embeds** korrigieren, der Kanal nicht.
    Löschen kann das Panel eine Nachricht in Discord nicht. Prüfe also vor allem den Kanal.

!!! tip "Kanal-Liste leer?"
    Dann ist dir noch kein Kanal freigegeben. Freigaben gelten je Person und Kanal; ohne mindestens eine
    öffnet sich der Builder, du kannst aber nichts senden.

## Embed-Templates { #templates data-rights="admin canManageEmbedTemplates" }

Nachrichten, die immer wieder gebraucht werden, sicherst du als **Vorlage**.

1. Die Nachricht bauen und **💾 Als Vorlage speichern** klicken.
2. Unter **Name der Vorlage** einen Namen angeben. Über die **Kanal-Bindung** legst du fest, ob die Vorlage nur bei einem
   Kanal angeboten wird; leer heißt global.
3. Optional **Im `/template-post` Command verfügbar** anhaken (nur mit Kanal-Bindung), siehe unten.
4. Hast du eine Vorlage geladen und angepasst, sicherst du die Änderung mit **✏️ Vorlage aktualisieren**,
   statt eine zweite Kopie anzulegen.

Alle Vorlagen stehen unter **Vorlagen → Embed-Vorlagen**. Von dort öffnest du sie im Builder oder löschst
sie.

## /template-post im Discord { #template-post }

Vorlagen, die für den Command freigegeben sind, lassen sich direkt im Discord senden: `/template-post`
eingeben und die Vorlage auswählen. Im Formular wählst du den **Zielkanal**; angeboten werden nur Kanäle, in
denen du und der Bot schreiben dürfen. Mit **Im Panel bearbeitbar machen** landet die Nachricht zusätzlich
unter **Gesendete Embeds** und lässt sich dort später ändern.

## Kanal-Freigaben vergeben { #channel-permissions data-rights="admin canManageEmbedPermissions canChangePermission" }

Wer in welchen Kanal senden darf, wird einzeln vergeben. Es gibt keine pauschale Freigabe für alle
Kanäle. Senden darf nur, wer zusätzlich Zugang zum Embed-Builder hat; eine Freigabe allein reicht nicht.

- **Beim Teammitglied:** **Team** → Mitglied → Reiter **Berechtigungen**, Abschnitt **Embed-Builder –
  Erlaubte Kanäle**: Kanäle anhaken, **Kanäle speichern**. Dafür braucht es das Recht, Rechte zu
  ändern ([Team](team.md)).
- **Auf der Seite Embeds → Kanal-Freigaben** (`/admin/embed`, mit **Embed Kanal-Berechtigungen verwalten**):
  **+ Berechtigung vergeben**, Benutzer und Kanal wählen, **Vergeben**. Eine Freigabe lässt sich in der
  Liste wieder entfernen.

Dir selbst Freigaben geben kann nur ein Admin.

!!! warning "Eine Freigabe ist das Recht, im Namen des Servers zu sprechen"
    Wer sie für einen Ankündigungs-Kanal hat, kann dort jederzeit eine Nachricht absetzen, die aussieht,
    als käme sie von der Serverleitung. Das Panel kann sie in Discord nicht löschen. Vergib Freigaben nur für
    Kanäle, in denen die Person ohnehin schreiben soll.

## Gesendete Embeds bearbeiten { #sent data-rights="admin canUseEmbedBuilder canManageEmbedPermissions canManageDeployRequests" }

Unter **Embeds → Gesendete Embeds** stehen alle Nachrichten, die über den Embed-Builder, als Changelog aus der
Deploy-Liste oder über `/template-post` (mit „Im Panel bearbeitbar machen“) gesendet oder nachträglich
aufgenommen wurden. Du siehst nur Einträge aus Kanälen, in denen du bearbeiten darfst. Oben filterst du nach
**Kanal** und **Quelle** (Embed-Builder, Changelog, Importiert, /template-post).

### Wer was bearbeiten darf { #sent-rights }

- **Nachrichten in einem Kanal:** wer dorthin senden darf, darf dort auch bearbeiten. Ein eigenes Recht gibt
  es nicht.
- **Changelogs:** wer Deploy-Anfragen verwalten darf.
- **Admins** dürfen alles.

### Eine Nachricht korrigieren { #sent-edit }

1. In der Liste bei der Nachricht **Bearbeiten** klicken. Der Builder öffnet sich mit dem aktuellen Inhalt
   aus Discord; der Kanal ist gesperrt.
2. Text, Farbe, Bilder oder Buttons ändern und die Vorschau prüfen.
3. **Nachricht aktualisieren**. Dieselbe Nachricht wird in Discord geändert, es entsteht keine neue.

Willst du bewusst eine **zusätzliche** Nachricht posten, nimm **Als neue Nachricht senden**. Die alte bleibt
unverändert stehen.

!!! note "Beim Bearbeiten pingt niemand"
    Discord verschickt bei einer geänderten Nachricht keine neuen Erwähnungen, auch wenn du eine Rolle neu
    einfügst. Soll eine Rolle wirklich benachrichtigt werden, braucht es eine neue Nachricht.

!!! note "Discord konnte nicht gelesen werden?"
    Dann zeigt der Builder den zuletzt im Panel gespeicherten Stand. Wurde die Nachricht inzwischen außerhalb
    des Panels geändert, überschreibt „Nachricht aktualisieren“ diese Änderung.

!!! warning "In Discord gelöscht?"
    Eine gelöschte Nachricht lässt sich nicht mehr ändern. Der Eintrag bekommt die Marke **in Discord
    gelöscht**, und beim Aktualisieren fragt der Builder, ob er neu senden soll. Neu senden postet die
    Nachricht unten im Kanal und pingt dabei erneut. Ohne Rückfrage wird nie neu gepostet.

**Entfernen** nimmt einen Eintrag nur aus der Liste. Die Nachricht in Discord bleibt stehen, lässt sich aber
erst wieder bearbeiten, wenn du sie neu aufnimmst.

## Alte Nachrichten aufnehmen { #import data-rights="admin canUseEmbedBuilder canManageEmbedPermissions canManageDeployRequests" }

Nachrichten, die nicht über das Panel in die Liste gekommen sind, holst du über **Bestehende Nachricht
aufnehmen** nach. Danach lassen sie sich genauso bearbeiten.

### Per Link { #import-link }

Für einzelne Posts wie Regelwerk oder Ankündigungen: In Discord per Rechtsklick auf die Nachricht
**Nachrichtenlink kopieren**, den Link einfügen, **Vorschau laden** und mit **Übernehmen** bestätigen.

### Kanal durchsuchen { #import-scan }

Kanal wählen, festlegen, wie viele der **Letzten Nachrichten** gelesen werden (200, 500 oder 1000), und
**Durchsuchen**. Die Liste zeigt nur Nachrichten, die sich übernehmen lassen; bereits aufgenommene sind
ausgeblendet. Nichts ist vorausgewählt: hake an, was du willst, oder nimm **Alle auswählen**, und klicke
**Ausgewählte übernehmen**.

!!! warning "Nur Nachrichten des Panel-Bots"
    Discord erlaubt nur dem Absender, eine Nachricht zu ändern. Posts von Menschen, anderen Bots oder
    Webhooks tauchen deshalb gar nicht erst auf. Ausgeschlossen sind außerdem Kanäle, die das Panel für eigene
    Meldungen nutzt (außer dem Changelog-Kanal), Ticket-Kanäle und das Ticket-Panel. Aufnehmen kannst du nur
    in Kanälen, in denen du auch bearbeiten darfst.
