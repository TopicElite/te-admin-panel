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

/** Shared parts of the Plane modals (`/plane todo`, "Hand over to Plane"). */
internal object PlaneModalParts {

    /** Discord messages are limited to 2000 characters; leaves some room for Markdown. */
    private const val MESSAGE_CHUNK = 1900

    /** Maximum time to load an attachment from Discord. */
    const val DOWNLOAD_TIMEOUT_SECONDS = 30L

    /**
     * Project choice: radio for 2–10 projects, otherwise a select menu (radio needs at least two
     * options and allows at most ten).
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
     * Selected value of a radio group or select menu, read by the **actual** component type so that
     * a switch radio ↔ select (project count changed) does not break the getter of an open modal.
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

    /** Ephemeral follow-up message(s); a description alone may have 3000 characters. */
    fun sendChunked(hook: InteractionHook, text: String) {
        text.chunked(MESSAGE_CHUNK).forEach { hook.sendMessage(it).setEphemeral(true).queue() }
    }
}
