package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Field type in the ticket form (`TicketModalField.style`). The mapping to Discord components is in
 * `TicketModalForm`, the limits in its `validate`.
 *
 * The `uses…` flags say which panel inputs apply to the type: the template shows and hides them accordingly
 * (`ticket-config.js`), `TicketModalForm.normalize` clears the rest. Stored as VARCHAR (no CHECK), so new values
 * need no migration.
 *
 * Name and explanation on the page: `discord-admin.field-style.<value>` and `….hint`.
 */
enum class ModalFieldStyle(
    val usesPlaceholder: Boolean = false,
    /** Options (one per line, `Text` or `Text|Description`). */
    val usesOptions: Boolean = false,
    /** Minimum and maximum count of selections or files. */
    val usesRange: Boolean = false,
    val usesFileTypes: Boolean = false,
    /** `false` only for the info text, which has no answer. */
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

    /** Short explanation below the type selection. */
    val hintKey: String get() = "$labelKey.hint"

    /** Does the type produce an answer that is stored on the ticket? */
    val hasAnswer: Boolean get() = this != TEXT_DISPLAY

    /** Label of the description field in the panel; for the info text it is the content. */
    val descriptionLabelKey: String
        get() = if (this == TEXT_DISPLAY) "discord-admin.ticket.field.info-text" else "discord-admin.ticket.field.description"
}
