package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Feldtyp im Ticket-Formular (`TicketModalField.style`). Die Umsetzung in Discord-Komponenten steht
 * in `TicketModalForm`, die Grenzen dort in `validate`.
 *
 * Die `uses…`-Schalter sagen, welche Eingaben im Panel für den Typ gelten — das Template blendet
 * danach ein und aus (`ticket-config.js`), `TicketModalForm.normalize` leert den Rest.
 * Gespeichert als VARCHAR (kein CHECK), neue Werte brauchen also keine Migration.
 *
 * Name und Erklärung auf der Seite: `discord-admin.field-style.<wert>` und `….hint`.
 */
enum class ModalFieldStyle(
    val usesPlaceholder: Boolean = false,
    /** Antwortmöglichkeiten (eine je Zeile, `Text` oder `Text|Beschreibung`). */
    val usesOptions: Boolean = false,
    /** Mindest-/Höchstanzahl der Auswahl bzw. Dateien. */
    val usesRange: Boolean = false,
    val usesFileTypes: Boolean = false,
    /** `false` nur beim Infotext — der hat keine Antwort. */
    val usesRequired: Boolean = true,
) : Translatable {
    SHORT(usesPlaceholder = true),
    PARAGRAPH(usesPlaceholder = true),
    SELECT(usesPlaceholder = true, usesOptions = true, usesRange = true),
    RADIO(usesOptions = true),
    CHECKBOX_GROUP(usesOptions = true, usesRange = true),
    CHECKBOX,
    USER_SELECT(usesPlaceholder = true, usesRange = true),
    FILE_UPLOAD(usesRange = true, usesFileTypes = true),
    TEXT_DISPLAY(usesRequired = false);

    override val labelKey: String get() = "discord-admin.field-style.${name.lowercase().replace('_', '-')}"

    /** Kurze Erklärung unter der Typ-Auswahl. */
    val hintKey: String get() = "$labelKey.hint"

    /** Erzeugt der Typ eine Antwort, die am Ticket gespeichert wird? */
    val hasAnswer: Boolean get() = this != TEXT_DISPLAY

    /** Beschriftung des Beschreibungsfelds im Panel — beim Infotext ist es der Inhalt. */
    val descriptionLabelKey: String
        get() = if (this == TEXT_DISPLAY) "discord-admin.ticket.field.info-text" else "discord-admin.ticket.field.description"
}
