package de.topicelite.admin_panel.discord.listeners

import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.label.LabelChildComponent
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.interactions.modals.ModalInteraction

/** Gemeinsame Teile der Plane-Modals (`/plane todo`, „An Plane übergeben“). */
internal object PlaneModalParts {

    /** Discord-Nachrichten sind auf 2000 Zeichen begrenzt; etwas Luft für Markdown. */
    private const val MESSAGE_CHUNK = 1900

    /** Wie lange ein Anhang aus Discord höchstens laden darf. */
    const val DOWNLOAD_TIMEOUT_SECONDS = 30L

    /**
     * Projektauswahl: Radio bei 2–10 Projekten, sonst Auswahlliste (Radio braucht mindestens zwei
     * Optionen und erlaubt höchstens zehn).
     */
    fun projectChoice(fieldId: String, projects: Map<String, String>, preselected: String?, placeholder: String? = null): LabelChildComponent =
        if (projects.size in 2..RadioGroup.OPTIONS_MAX_AMOUNT) {
            RadioGroup.create(fieldId)
                .addOptions(projects.map { (key, label) -> RadioGroupOption.of(label.take(RadioGroupOption.LABEL_MAX_LENGTH), key) })
                .also { if (preselected != null) it.setSelectedValue(preselected) }
                .setRequired(true)
                .build()
        } else {
            StringSelectMenu.create(fieldId)
                .addOptions(projects.entries.take(SelectMenu.OPTIONS_MAX_AMOUNT).map { (key, label) ->
                    SelectOption.of(label.take(SelectOption.LABEL_MAX_LENGTH), key)
                })
                .also { if (placeholder != null) it.setPlaceholder(placeholder) }
                .setRequiredRange(1, 1)
                .setRequired(true)
                .also { if (preselected != null) it.setDefaultValues(preselected) }
                .build()
        }

    /**
     * Gewählter Wert einer Radio-Gruppe oder Auswahlliste — gelesen nach dem **tatsächlichen**
     * Komponententyp, damit eine Umstellung Radio ↔ Auswahl (Projektzahl geändert) bei einem offenen
     * Modal nicht am Getter scheitert.
     */
    fun readChoice(event: ModalInteraction, id: String): String? {
        val mapping = event.getValue(id) ?: return null
        return when (mapping.type) {
            Component.Type.RADIO_GROUP -> mapping.asOptionalString
            Component.Type.STRING_SELECT -> mapping.asStringList.firstOrNull()
            else -> null
        }
    }

    fun readCheckbox(event: ModalInteraction, id: String): Boolean {
        val mapping = event.getValue(id) ?: return false
        return when (mapping.type) {
            Component.Type.CHECKBOX -> mapping.asBoolean
            Component.Type.CHECKBOX_GROUP -> mapping.asStringList.isNotEmpty()
            else -> false
        }
    }

    /** Ephemere Folgenachricht(en) — eine Beschreibung allein darf schon 3000 Zeichen haben. */
    fun sendChunked(hook: InteractionHook, text: String) {
        text.chunked(MESSAGE_CHUNK).forEach { hook.sendMessage(it).setEphemeral(true).queue() }
    }
}
