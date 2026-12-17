package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.ModalTopLevelComponent
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroupOption
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.label.LabelChildComponent
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.EntitySelectMenu
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.interactions.FileType
import net.dv8tion.jda.api.interactions.IFilterableFileTypes
import net.dv8tion.jda.api.interactions.modals.ModalInteraction
import net.dv8tion.jda.api.interactions.modals.ModalMapping
import net.dv8tion.jda.api.modals.Modal
import org.slf4j.LoggerFactory

/** Panel input for a form field; first [TicketModalForm.normalize], then [TicketModalForm.validate]. */
data class TicketModalFieldInput(
    val label: String,
    val placeholder: String,
    val required: Boolean,
    val style: ModalFieldStyle,
    val sortOrder: Int,
    val description: String = "",
    val options: String = "",
    val minValues: Int = 1,
    val maxValues: Int = 1,
    val fileTypes: String = "",
)

/** An option of [TicketModalField.options]. The text is also the value Discord sends back. */
data class TicketModalOption(val label: String, val description: String?)

/**
 * Answer to a form field. [value] is the stored text (`TicketModalResponse.value`), [attachments] the
 * uploaded files (only `FILE_UPLOAD`). User mentions (`USER_SELECT`) do not ping in the opening message;
 * only the creator is pinged there.
 */
data class TicketFormAnswer(
    val field: TicketModalField,
    val value: String,
    val attachments: List<Message.Attachment> = emptyList(),
)

/**
 * Answers as the opening message shows them: [texts] one `TextDisplay` content each, [shortened] the
 * answers that were shortened for it (their full text follows as a separate message).
 */
data class TicketAnswerLayout(val texts: List<String>, val shortened: List<TicketFormAnswer>)

/**
 * Ticket form <-> Discord modal: validates fields, builds the modal, reads answers. Pure logic; the
 * limits come from the JDA constants.
 */
object TicketModalForm {

    private val logger = LoggerFactory.getLogger(TicketModalForm::class.java)

    val LABEL_MAX: Int = Label.LABEL_MAX_LENGTH
    val LABEL_DESCRIPTION_MAX: Int = Label.DESCRIPTION_MAX_LENGTH
    /** Also applies to selects. */
    val PLACEHOLDER_MAX: Int = TextInput.MAX_PLACEHOLDER_LENGTH
    /** Also applies to radio and checkboxes. */
    val OPTION_TEXT_MAX: Int = SelectOption.LABEL_MAX_LENGTH
    val OPTION_DESCRIPTION_MAX: Int = SelectOption.DESCRIPTION_MAX_LENGTH
    const val TEXT_DISPLAY_TITLE_MAX = 200
    const val TEXT_DISPLAY_CONTENT_MAX = 1000
    val MAX_FILE_TYPES: Int = IFilterableFileTypes.MAX_FILE_TYPES

    private const val CHECKBOX_YES_VALUE = "ja"
    /** How much of an overlong option the error message shows. */
    private const val OPTION_ECHO_MAX = 30
    private val FILE_EXTENSION = Regex("[\\w\\-.]+")
    private val GENERIC_FILE_TYPES = mapOf("image" to FileType.IMAGE, "video" to FileType.VIDEO, "audio" to FileType.AUDIO)

    /** One option per line, `Text` or `Text|Description`; blank lines are dropped. */
    fun parseOptions(raw: String): List<TicketModalOption> =
        raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val label = line.substringBefore('|').trim()
            val description = if ('|' in line) line.substringAfter('|').trim().ifBlank { null } else null
            TicketModalOption(label, description)
        }

    /** File types separated by comma, space or newline; a leading dot is dropped. */
    fun parseFileTypes(raw: String): List<String> =
        raw.split(',', ';', ' ', '\n', '\r', '\t')
            .map { it.trim().removePrefix(".").lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** Largest allowed maximum count for the type (for selects capped by the number of options). */
    fun maxRange(style: ModalFieldStyle, optionCount: Int): Int = when (style) {
        ModalFieldStyle.SELECT -> minOf(SelectMenu.OPTIONS_MAX_AMOUNT, optionCount)
        ModalFieldStyle.CHECKBOX_GROUP -> minOf(CheckboxGroup.OPTIONS_MAX_AMOUNT, optionCount)
        ModalFieldStyle.USER_SELECT -> SelectMenu.OPTIONS_MAX_AMOUNT
        ModalFieldStyle.FILE_UPLOAD -> AttachmentUpload.MAX_UPLOADS
        else -> 1
    }

    /** Trims everything and clears what does not apply to the type, so no leftovers remain after a type change. */
    fun normalize(input: TicketModalFieldInput): TicketModalFieldInput {
        val style = input.style
        return TicketModalFieldInput(
            label = input.label.trim(),
            placeholder = if (style.usesPlaceholder) input.placeholder.trim() else "",
            required = style.usesRequired && input.required,
            style = style,
            sortOrder = input.sortOrder.coerceAtLeast(0),
            description = input.description.trim(),
            options = if (style.usesOptions) {
                parseOptions(input.options).joinToString("\n") { o -> o.description?.let { "${o.label}|$it" } ?: o.label }
            } else "",
            minValues = if (style.usesRange) input.minValues else 1,
            maxValues = if (style.usesRange) input.maxValues else 1,
            fileTypes = if (style.usesFileTypes) parseFileTypes(input.fileTypes).joinToString(", ") else "",
        )
    }

    /** Checks a [normalize]d field against Discord's limits. `null` = fine, otherwise the error message for the panel. */
    fun validate(input: TicketModalFieldInput): UiMessage? {
        val style = input.style
        if (input.label.isBlank()) return UiMessage("discord-admin.ticket.field.error.label-missing")
        if (style == ModalFieldStyle.TEXT_DISPLAY) return validateInfoText(input)
        val options = if (style.usesOptions) parseOptions(input.options) else emptyList()
        return validateLengths(input)
            ?: (if (style.usesOptions) validateOptions(style, options) else null)
            ?: (if (style.usesRange) validateRange(input, options.size) else null)
            ?: (if (style.usesFileTypes) validateFileTypes(input.fileTypes) else null)
    }

    private fun validateInfoText(input: TicketModalFieldInput): UiMessage? = when {
        input.label.length > TEXT_DISPLAY_TITLE_MAX ->
            UiMessage("discord-admin.ticket.field.error.heading-too-long", TEXT_DISPLAY_TITLE_MAX)
        input.description.length > TEXT_DISPLAY_CONTENT_MAX ->
            UiMessage("discord-admin.ticket.field.error.info-too-long", TEXT_DISPLAY_CONTENT_MAX)
        else -> null
    }

    private fun validateLengths(input: TicketModalFieldInput): UiMessage? = when {
        input.label.length > LABEL_MAX ->
            UiMessage("discord-admin.ticket.field.error.label-too-long", LABEL_MAX)
        input.description.length > LABEL_DESCRIPTION_MAX ->
            UiMessage("discord-admin.ticket.field.error.description-too-long", LABEL_DESCRIPTION_MAX)
        input.placeholder.length > PLACEHOLDER_MAX ->
            UiMessage("discord-admin.ticket.field.error.placeholder-too-long", PLACEHOLDER_MAX)
        else -> null
    }

    private fun validateOptions(style: ModalFieldStyle, options: List<TicketModalOption>): UiMessage? {
        val (min, max) = when (style) {
            ModalFieldStyle.SELECT -> 1 to SelectMenu.OPTIONS_MAX_AMOUNT
            ModalFieldStyle.RADIO -> 2 to RadioGroup.OPTIONS_MAX_AMOUNT
            else -> 1 to CheckboxGroup.OPTIONS_MAX_AMOUNT
        }
        if (options.size < min || options.size > max)
            return UiMessage("discord-admin.ticket.field.error.option-count", UiMessage(style.labelKey), min, max, options.size)
        options.firstOrNull { it.label.isEmpty() }?.let { return UiMessage("discord-admin.ticket.field.error.option-text") }
        options.firstOrNull { it.label.length > OPTION_TEXT_MAX }?.let {
            return UiMessage("discord-admin.ticket.field.error.option-too-long", it.label.take(OPTION_ECHO_MAX), OPTION_TEXT_MAX)
        }
        options.firstOrNull { (it.description?.length ?: 0) > OPTION_DESCRIPTION_MAX }?.let {
            return UiMessage("discord-admin.ticket.field.error.option-description-too-long", it.label, OPTION_DESCRIPTION_MAX)
        }
        return options.groupBy { it.label }.entries.firstOrNull { it.value.size > 1 }?.let {
            UiMessage("discord-admin.ticket.field.error.option-duplicate", it.key)
        }
    }

    private fun validateRange(input: TicketModalFieldInput, optionCount: Int): UiMessage? {
        val limit = maxRange(input.style, optionCount)
        return when {
            input.minValues < 1 -> UiMessage("discord-admin.ticket.field.error.min-below-one")
            input.maxValues < input.minValues -> UiMessage("discord-admin.ticket.field.error.max-below-min")
            input.maxValues <= limit -> null
            input.style.usesOptions -> UiMessage("discord-admin.ticket.field.error.max-options", limit)
            else -> UiMessage("discord-admin.ticket.field.error.max-discord", limit)
        }
    }

    private fun validateFileTypes(raw: String): UiMessage? {
        val types = parseFileTypes(raw)
        if (types.size > MAX_FILE_TYPES) return UiMessage("discord-admin.ticket.field.error.file-types-count", MAX_FILE_TYPES)
        return types.firstOrNull { it !in GENERIC_FILE_TYPES && !FILE_EXTENSION.matches(it) }?.let {
            UiMessage("discord-admin.ticket.field.error.file-type", it)
        }
    }

    /**
     * Builds the modal from the fields (sorted, at most [Modal.MAX_COMPONENTS]). The custom ID of each
     * component is the field ID. Throws on a configuration Discord would reject; the caller catches it and
     * replies ephemerally.
     */
    fun buildModal(modalId: String, title: String, fields: List<TicketModalField>): Modal {
        val builder = Modal.create(modalId, title.take(Modal.MAX_TITLE_LENGTH))
        fields.sortedBy { it.sortOrder }.take(Modal.MAX_COMPONENTS).forEach { builder.addComponents(component(it)) }
        return builder.build()
    }

    private fun component(field: TicketModalField): ModalTopLevelComponent {
        if (field.style == ModalFieldStyle.TEXT_DISPLAY) return infoText(field)
        val description = field.description.trim().take(LABEL_DESCRIPTION_MAX).ifBlank { null }
        return Label.of(field.label.trim().take(LABEL_MAX), description, child(field))
    }

    private fun infoText(field: TicketModalField): TextDisplay {
        val content = listOf(field.label.trim().takeIf { it.isNotEmpty() }?.let { "**$it**" }, field.description.trim())
            .filter { !it.isNullOrEmpty() }
            .joinToString("\n")
        return TextDisplay.of(content.ifBlank { "—" })
    }

    private fun child(field: TicketModalField): LabelChildComponent {
        val id = field.id.toString()
        val placeholder = field.placeholder.trim().take(PLACEHOLDER_MAX).ifBlank { null }
        val min = field.minValues.coerceAtLeast(1)
        val max = field.maxValues.coerceAtLeast(min)
        // JDA rejects required with a minimum of 0 (SelectMenu.Builder.build)
        val requiredMin = if (field.required) min else 0
        return when (field.style) {
            ModalFieldStyle.SHORT, ModalFieldStyle.PARAGRAPH -> TextInput
                .create(id, if (field.style == ModalFieldStyle.PARAGRAPH) TextInputStyle.PARAGRAPH else TextInputStyle.SHORT)
                .also { if (placeholder != null) it.setPlaceholder(placeholder) }
                .setRequired(field.required)
                .build()

            ModalFieldStyle.SELECT -> StringSelectMenu.create(id)
                .addOptions(parseOptions(field.options).map { SelectOption.of(it.label, it.label).withDescription(it.description) })
                .setPlaceholder(placeholder)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.RADIO -> RadioGroup.create(id)
                .addOptions(parseOptions(field.options).map { RadioGroupOption.of(it.label, it.label, it.description) })
                .setRequired(field.required)
                .build()

            ModalFieldStyle.CHECKBOX_GROUP -> CheckboxGroup.create(id)
                .addOptions(parseOptions(field.options).map { CheckboxGroupOption.of(it.label, it.label, it.description) })
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.CHECKBOX ->
                if (field.required) {
                    CheckboxGroup.create(id)
                        .addOption("Ja", CHECKBOX_YES_VALUE)
                        .setRequiredRange(1, 1)
                        .setRequired(true)
                        .build()
                } else {
                    Checkbox.of(id)
                }

            ModalFieldStyle.USER_SELECT -> EntitySelectMenu.create(id, EntitySelectMenu.SelectTarget.USER)
                .setPlaceholder(placeholder)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.FILE_UPLOAD -> AttachmentUpload.create(id)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .also { builder -> fileTypes(field).takeIf { it.isNotEmpty() }?.let { builder.setFileTypes(it) } }
                .build()

            ModalFieldStyle.TEXT_DISPLAY -> error("TEXT_DISPLAY has no label child")
        }
    }

    private fun fileTypes(field: TicketModalField): List<FileType> =
        parseFileTypes(field.fileTypes)
            .mapNotNull { GENERIC_FILE_TYPES[it] ?: runCatching { FileType.ofExtension(it) }.getOrNull() }
            .take(MAX_FILE_TYPES)

    /** Maximum length of an answer in the opening message (heading + quote). */
    const val ANSWER_DISPLAY_MAX = 1000
    /** Maximum length of one part when a shortened answer is sent in full afterwards (message ≤ 2000). */
    const val FULL_ANSWER_CHUNK = 1900

    /**
     * Distributes [budget] of the 4000 characters of a Components V2 message over the answers: each answer
     * gets at most [ANSWER_DISPLAY_MAX] and its equal share of the rest.
     */
    fun layoutAnswers(bot: BotTexts, answers: List<TicketFormAnswer>, budget: Int): TicketAnswerLayout {
        val shortenedMark = "\n" + bot.get("bot.tickets.answer.shortened")
        val texts = mutableListOf<String>()
        val shortened = mutableListOf<TicketFormAnswer>()
        var remaining = budget.coerceAtLeast(0)
        answers.forEachIndexed { index, answer ->
            val share = minOf(ANSWER_DISPLAY_MAX, remaining / (answers.size - index))
            val shown = if (answer.attachments.isNotEmpty()) bot.get("bot.tickets.answer.attached-below", answer.value) else answer.value
            val header = "**${answer.field.label}**\n"
            val quoted = shown.lines().joinToString("\n") { "> $it" }
            val full = header + quoted
            val text = if (full.length <= share) full else {
                shortened += answer
                val room = share - header.length - shortenedMark.length
                if (room > 0) header + shorten(quoted, room, "").trimEnd() + shortenedMark
                else shorten(header + "> …", share, "")
            }
            if (text.isNotBlank()) {
                texts += text
                remaining -= text.length
            }
        }
        return TicketAnswerLayout(texts, shortened)
    }

    /** Cuts to at most [max] characters including [suffix] without splitting a surrogate pair (emoji). */
    fun shorten(text: String, max: Int, suffix: String = "…"): String {
        if (text.length <= max) return text
        var end = (max - suffix.length).coerceAtLeast(0)
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
        return text.substring(0, end) + suffix
    }

    /** Splits [text] into parts ≤ [size] characters without splitting a surrogate pair. */
    fun splitText(text: String, size: Int): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + size, text.length)
            if (end < text.length && end > start + 1 && Character.isHighSurrogate(text[end - 1])) end--
            parts += text.substring(start, end)
            start = end
        }
        return parts
    }

    /**
     * Reads by the **actual** component type of the answer, not the stored field type, and the same fields
     * as [buildModal].
     */
    fun readAnswers(event: ModalInteraction, fields: List<TicketModalField>): List<TicketFormAnswer> =
        fields.sortedBy { it.sortOrder }
            .take(Modal.MAX_COMPONENTS)
            .filter { it.style.hasAnswer }
            .map { field ->
                val mapping = event.getValue(field.id.toString())
                try {
                    answer(field, mapping)
                } catch (e: Exception) {
                    logger.warn("Ticket form: answer to field {} not readable: {}", field.id, e.message)
                    TicketFormAnswer(field, "")
                }
            }

    private fun answer(field: TicketModalField, mapping: ModalMapping?): TicketFormAnswer {
        if (mapping == null) {
            return TicketFormAnswer(field, if (field.style == ModalFieldStyle.CHECKBOX) "Nein" else "")
        }
        return when (mapping.type) {
            Component.Type.TEXT_INPUT -> TicketFormAnswer(field, mapping.asString)
            Component.Type.RADIO_GROUP -> TicketFormAnswer(field, mapping.asOptionalString.orEmpty())
            Component.Type.CHECKBOX -> TicketFormAnswer(field, if (mapping.asBoolean) "Ja" else "Nein")
            Component.Type.STRING_SELECT, Component.Type.CHECKBOX_GROUP -> {
                val values = mapping.asStringList
                if (field.style == ModalFieldStyle.CHECKBOX) TicketFormAnswer(field, if (values.isNotEmpty()) "Ja" else "Nein")
                else TicketFormAnswer(field, values.joinToString(", "))
            }
            Component.Type.FILE_UPLOAD -> {
                val files = mapping.asAttachmentList
                TicketFormAnswer(field, files.joinToString(", ") { it.fileName }, attachments = files)
            }
            else -> if (mapping.type.isEntitySelectMenu) {
                val users = mapping.asMentions.users
                val text = if (users.isNotEmpty()) users.joinToString(", ") { "${it.asMention} (${it.name})" }
                else mapping.asLongList.joinToString(", ") { "<@$it>" }
                TicketFormAnswer(field, text)
            } else {
                TicketFormAnswer(field, "")
            }
        }
    }
}
